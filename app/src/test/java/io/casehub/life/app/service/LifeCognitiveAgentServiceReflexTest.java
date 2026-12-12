package io.casehub.life.app.service;

import io.casehub.life.api.avatar.AvatarEvent;
import io.casehub.platform.api.nlp.AtomicIntent;
import io.casehub.platform.api.nlp.ConfidenceScore;
import io.casehub.platform.api.nlp.IntentNormaliser;
import io.casehub.platform.api.nlp.IntentResolution;
import io.casehub.platform.api.nlp.ToolMapping;
import io.casehub.platform.nlp.intent.InMemoryToolMappingRegistry;
import io.casehub.platform.nlp.intent.ReflexEvaluator;
import io.casehub.qhorus.api.message.MessageType;
import io.casehub.qhorus.api.spi.DispatchAdvisory;
import io.casehub.qhorus.api.spi.Severity;
import io.casehub.qhorus.runtime.governance.GovernanceActDetector;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

class LifeCognitiveAgentServiceReflexTest {

    private ReflexEvaluator evaluator(IntentNormaliser normaliser, InMemoryToolMappingRegistry toolMappings) {
        return new ReflexEvaluator(normaliser, toolMappings, new ReflexDispatcherTest.NoOpIntentRegistry());
    }

    @Test
    void reflexExecutedReturnsActionCard() {
        var toolMappings = new InMemoryToolMappingRegistry();
        toolMappings.register(new ToolMapping("check-balance", "household:finance",
                                              "get_balance", Map.of()));

        IntentNormaliser normaliser = (text, ns) -> {
            if ("household:finance".equals(ns) && text.contains("balance")) {
                return new IntentResolution.Resolved(
                        new AtomicIntent("check-balance", ns, Set.of()),
                        ConfidenceScore.of(0.98), Map.of());
            }
            return new IntentResolution.Unresolved(text);
        };

        GovernanceActDetector detector = stubDetector(List.of());
        var dispatcher = new ReflexDispatcher(evaluator(normaliser, toolMappings), detector,
                                              List.of("household:finance"));

        ReflexResult result = dispatcher.dispatch("check my balance", "user1");
        assertInstanceOf(ReflexResult.Executed.class, result);

        var               executed = (ReflexResult.Executed) result;
        List<AvatarEvent> events   = executed.events().collect().asList().await().indefinitely();
        assertFalse(events.isEmpty());
        assertInstanceOf(AvatarEvent.ActionCard.class, events.getFirst());
    }

    @Test
    void confirmationResultProducesConfirmationRequired() {
        IntentNormaliser normaliser = (text, ns) ->
                                              new IntentResolution.Resolved(
                                                      new AtomicIntent("pay-bill", ns, Set.of("amount")),
                                                      new ConfidenceScore(0.88, ConfidenceScore.ConfidenceBand.CONFIRM),
                                                      Map.of("amount", "500"));

        GovernanceActDetector detector     = stubDetector(List.of());
        var                   toolMappings = new InMemoryToolMappingRegistry();
        var dispatcher = new ReflexDispatcher(evaluator(normaliser, toolMappings), detector,
                                              List.of("household:finance"));

        ReflexResult result = dispatcher.dispatch("pay the bill", "user1");
        assertInstanceOf(ReflexResult.Confirmation.class, result);

        var confirmation = (ReflexResult.Confirmation) result;
        assertEquals("pay-bill", confirmation.resolved().intent().name());
        assertEquals("500", confirmation.resolved().extractedFields().get("amount"));
    }

    @Test
    void fallthroughResultReachesLlmPath() {
        IntentNormaliser      normaliser   = (text, ns) -> new IntentResolution.Unresolved(text);
        GovernanceActDetector detector     = stubDetector(List.of());
        var                   toolMappings = new InMemoryToolMappingRegistry();
        var dispatcher = new ReflexDispatcher(evaluator(normaliser, toolMappings), detector,
                                              List.of("household:finance"));

        ReflexResult result = dispatcher.dispatch("what is the weather like?", "user1");
        assertInstanceOf(ReflexResult.Fallthrough.class, result);
    }

    @Test
    void governanceDetectionReturnsGovernanceResult() {
        var advisories = List.of(
                new DispatchAdvisory("governance:detect", Severity.WARNING,
                                     "Governance act detected",
                                     Map.of("template_name", "approval"), null));

        IntentNormaliser      normaliser   = (text, ns) -> new IntentResolution.Unresolved(text);
        GovernanceActDetector detector     = stubDetector(advisories);
        var                   toolMappings = new InMemoryToolMappingRegistry();
        var dispatcher = new ReflexDispatcher(evaluator(normaliser, toolMappings), detector,
                                              List.of("household:finance"));

        ReflexResult result = dispatcher.dispatch("I approve this", "user1");
        assertInstanceOf(ReflexResult.Governance.class, result);
    }

    private GovernanceActDetector stubDetector(List<DispatchAdvisory> advisories) {
        return new GovernanceActDetector(null, null, null) {
            @Override
            public List<DispatchAdvisory> detect(String content, MessageType type,
                                                 String sender, UUID channelId) {
                return advisories;
            }
        };
    }
}
