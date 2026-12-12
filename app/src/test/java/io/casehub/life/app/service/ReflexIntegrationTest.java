package io.casehub.life.app.service;

import io.casehub.life.api.HouseholdActionType;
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
import io.smallrye.mutiny.Multi;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

class ReflexIntegrationTest {

    private ReflexDispatcher dispatcher;

    @BeforeEach
    void setUp() {
        var toolMappings = new InMemoryToolMappingRegistry();
        toolMappings.register(new ToolMapping("check-balance", "household:finance",
                                              "get_balance", Map.of()));
        toolMappings.register(new ToolMapping("pay-bill", "household:finance",
                                              "make_payment", Map.of("billType", "type")));

        var riskMap = Map.of("make_payment", HouseholdActionType.SPEND_PURCHASE);

        IntentNormaliser normaliser = (text, ns) -> {
            if ("household:finance".equals(ns)) {
                if (text.contains("balance")) {
                    return new IntentResolution.Resolved(
                            new AtomicIntent("check-balance", ns, Set.of()),
                            ConfidenceScore.of(0.98), Map.of());
                }
                if (text.contains("pay") && text.contains("bill")) {
                    return new IntentResolution.Resolved(
                            new AtomicIntent("pay-bill", ns, Set.of("billType", "amount")),
                            ConfidenceScore.of(0.96),
                            Map.of("billType", "electricity", "amount", "250"));
                }
            }
            return new IntentResolution.Unresolved(text);
        };

        var governanceAdvisories = Map.of(
                "I approve this review",
                List.of(new DispatchAdvisory("governance:detect", Severity.WARNING,
                                             "Governance act: approval", Map.of("template_name", "approval"), null)));

        GovernanceActDetector detector = new GovernanceActDetector(null, null, null) {
            @Override
            public List<DispatchAdvisory> detect(String content, MessageType type,
                                                 String sender, UUID channelId) {
                return governanceAdvisories.getOrDefault(content, List.of());
            }
        };

        var evaluator = new ReflexEvaluator(normaliser, toolMappings,
                                            new ReflexDispatcherTest.NoOpIntentRegistry());
        dispatcher = new ReflexDispatcher(evaluator, detector,
                                          List.of("household:finance"), riskMap);
    }

    @Test
    void governanceDetectedAndReturnsAdvisories() {
        ReflexResult result = dispatcher.dispatch("I approve this review", "user1");
        assertInstanceOf(ReflexResult.Governance.class, result);
        var governance = (ReflexResult.Governance) result;
        assertEquals("approval", governance.advisories().getFirst().evidence().get("template_name"));
    }

    @Test
    void directReflexExecutionProducesActionCard() {
        ReflexResult result = dispatcher.dispatch("check my balance", "user1");
        assertInstanceOf(ReflexResult.Executed.class, result);
        var executed = (ReflexResult.Executed) result;
        List<AvatarEvent> events = executed.events().collect().asList()
                                           .await().atMost(Duration.ofSeconds(1));
        assertEquals(1, events.size());
        assertInstanceOf(AvatarEvent.ActionCard.class, events.getFirst());
        assertEquals("get_balance", ((AvatarEvent.ActionCard) events.getFirst()).type());
    }

    @Test
    void unknownTextFallsThrough() {
        ReflexResult result = dispatcher.dispatch("tell me about the weather", "user1");
        assertInstanceOf(ReflexResult.Fallthrough.class, result);
    }

    @Test
    void highRiskIntentPromotesToConfirmation() {
        ReflexResult result = dispatcher.dispatch("pay the electricity bill", "user1");
        assertInstanceOf(ReflexResult.Confirmation.class, result);
        var confirmation = (ReflexResult.Confirmation) result;
        assertEquals("pay-bill", confirmation.resolved().intent().name());
        assertEquals("250", confirmation.resolved().extractedFields().get("amount"));
    }

    @Test
    void endToEndFlowFromDispatcherThroughService() {
        var service = new StubLifeCognitiveAgentService(dispatcher);

        var balanceEvents = service.sendMessage("user1", "check my balance")
                                   .collect().asList().await().atMost(Duration.ofSeconds(1));
        assertEquals(1, balanceEvents.size());
        assertInstanceOf(AvatarEvent.ActionCard.class, balanceEvents.getFirst());

        var weatherEvents = service.sendMessage("user1", "tell me about the weather")
                                   .collect().asList().await().atMost(Duration.ofSeconds(1));
        assertEquals(1, weatherEvents.size());
        assertInstanceOf(AvatarEvent.TextDelta.class, weatherEvents.getFirst());
        assertEquals("LLM fallback response", ((AvatarEvent.TextDelta) weatherEvents.getFirst()).text());

        var confirmEvents = service.sendMessage("user1", "pay the electricity bill")
                                   .collect().asList().await().atMost(Duration.ofSeconds(1));
        assertEquals(1, confirmEvents.size());
        assertInstanceOf(AvatarEvent.ConfirmationRequired.class, confirmEvents.getFirst());
    }

    private static class StubLifeCognitiveAgentService {
        private final ReflexDispatcher dispatcher;

        StubLifeCognitiveAgentService(ReflexDispatcher dispatcher) {
            this.dispatcher = dispatcher;
        }

        Multi<AvatarEvent> sendMessage(String principalId, String userMessage) {
            ReflexResult result = dispatcher.dispatch(userMessage, principalId);
            return switch (result) {
                case ReflexResult.Executed e -> e.events();
                case ReflexResult.Confirmation c -> Multi.createFrom().item(new AvatarEvent.ConfirmationRequired(
                        c.resolved().intent().name(),
                        "Confirm: " + c.resolved().intent().name(),
                        "Will be executed if confirmed."));
                case ReflexResult.Ambiguous a -> Multi.createFrom().item(new AvatarEvent.TextDelta("Multiple matches"));
                case ReflexResult.Governance g -> Multi.createFrom().item(new AvatarEvent.TextDelta("Governance detected"));
                case ReflexResult.Fallthrough f -> Multi.createFrom().item(new AvatarEvent.TextDelta("LLM fallback response"));
            };
        }
    }
}
