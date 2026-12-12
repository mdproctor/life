package io.casehub.life.app.service;

import io.casehub.platform.api.nlp.AtomicIntent;
import io.casehub.platform.api.nlp.ConfidenceScore;
import io.casehub.platform.api.nlp.ConfidenceScore.ConfidenceBand;
import io.casehub.platform.api.nlp.IntentNormaliser;
import io.casehub.platform.api.nlp.IntentRegistry;
import io.casehub.platform.api.nlp.IntentResolution;
import io.casehub.platform.api.nlp.ToolMapping;
import io.casehub.platform.nlp.intent.InMemoryToolMappingRegistry;
import io.casehub.platform.nlp.intent.ReflexEvaluator;
import io.casehub.qhorus.api.message.MessageType;
import io.casehub.qhorus.api.spi.DispatchAdvisory;
import io.casehub.qhorus.api.spi.Severity;
import io.casehub.qhorus.runtime.governance.GovernanceActDetector;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

class ReflexDispatcherTest {

    private InMemoryToolMappingRegistry  toolMappings;
    private IntentRegistry intentRegistry;
    private List<String>                 namespaces;

    @BeforeEach
    void setUp() {
        toolMappings = new InMemoryToolMappingRegistry();
        toolMappings.register(new ToolMapping("check-balance", "household:finance",
                                              "get_balance", Map.of()));
        toolMappings.register(new ToolMapping("pay-bill", "household:finance",
                                              "make_payment", Map.of("billType", "type")));
        intentRegistry = new NoOpIntentRegistry();
        namespaces     = List.of("household:finance", "household:maintenance");
    }

    private ReflexEvaluator evaluator(IntentNormaliser normaliser) {
        return new ReflexEvaluator(normaliser, toolMappings, intentRegistry);
    }

    @Test
    void governanceDetectionReturnsGovernanceResult() {
        var advisories = List.of(
                new DispatchAdvisory("governance:detect", Severity.WARNING,
                                     "Governance act detected", Map.of("template_name", "approval"), null));

        GovernanceActDetector detector   = stubDetector(advisories);
        IntentNormaliser      normaliser = (text, ns) -> new IntentResolution.Unresolved(text);

        var          dispatcher = new ReflexDispatcher(evaluator(normaliser), detector, namespaces);
        ReflexResult result     = dispatcher.dispatch("I approve this review", "user1");

        assertInstanceOf(ReflexResult.Governance.class, result);
        var governance = (ReflexResult.Governance) result;
        assertEquals(1, governance.advisories().size());
        assertEquals("approval", governance.advisories().getFirst().evidence().get("template_name"));
    }

    @Test
    void autoExecuteHouseholdIntentReturnsExecuted() {
        GovernanceActDetector detector = stubDetector(List.of());
        IntentNormaliser normaliser = (text, ns) -> {
            if ("household:finance".equals(ns) && text.contains("balance")) {
                return new IntentResolution.Resolved(
                        new AtomicIntent("check-balance", ns, Set.of()),
                        ConfidenceScore.of(0.98),
                        Map.of());
            }
            return new IntentResolution.Unresolved(text);
        };

        var          dispatcher = new ReflexDispatcher(evaluator(normaliser), detector, namespaces);
        ReflexResult result     = dispatcher.dispatch("check my balance", "user1");

        assertInstanceOf(ReflexResult.Executed.class, result);
    }

    @Test
    void confirmBandIntentReturnsConfirmation() {
        GovernanceActDetector detector = stubDetector(List.of());
        IntentNormaliser normaliser = (text, ns) -> {
            if ("household:finance".equals(ns)) {
                return new IntentResolution.Resolved(
                        new AtomicIntent("pay-bill", ns, Set.of("billType", "amount")),
                        new ConfidenceScore(0.88, ConfidenceBand.CONFIRM),
                        Map.of("billType", "electricity", "amount", "250"));
            }
            return new IntentResolution.Unresolved(text);
        };

        var          dispatcher = new ReflexDispatcher(evaluator(normaliser), detector, namespaces);
        ReflexResult result     = dispatcher.dispatch("pay the electricity bill", "user1");

        assertInstanceOf(ReflexResult.Confirmation.class, result);
        var confirmation = (ReflexResult.Confirmation) result;
        assertEquals("pay-bill", confirmation.resolved().intent().name());
    }

    @Test
    void escalateBandFallsThrough() {
        GovernanceActDetector detector = stubDetector(List.of());
        IntentNormaliser normaliser = (text, ns) -> {
            if ("household:finance".equals(ns)) {
                return new IntentResolution.Resolved(
                        new AtomicIntent("transfer-funds", ns, Set.of()),
                        new ConfidenceScore(0.60, ConfidenceBand.ESCALATE),
                        Map.of());
            }
            return new IntentResolution.Unresolved(text);
        };

        var          dispatcher = new ReflexDispatcher(evaluator(normaliser), detector, namespaces);
        ReflexResult result     = dispatcher.dispatch("transfer money somewhere", "user1");

        assertInstanceOf(ReflexResult.Fallthrough.class, result);
    }

    @Test
    void unresolvedIntentFallsThrough() {
        GovernanceActDetector detector   = stubDetector(List.of());
        IntentNormaliser      normaliser = (text, ns) -> new IntentResolution.Unresolved(text);

        var          dispatcher = new ReflexDispatcher(evaluator(normaliser), detector, namespaces);
        ReflexResult result     = dispatcher.dispatch("tell me about the weather", "user1");

        assertInstanceOf(ReflexResult.Fallthrough.class, result);
    }

    @Test
    void ambiguousIntentReturnsAmbiguous() {
        GovernanceActDetector detector = stubDetector(List.of());
        var candidate1 = new IntentResolution.Resolved(
                new AtomicIntent("check-balance", "household:finance", Set.of()),
                ConfidenceScore.of(0.92), Map.of());
        var candidate2 = new IntentResolution.Resolved(
                new AtomicIntent("pay-bill", "household:finance", Set.of()),
                ConfidenceScore.of(0.90), Map.of());

        IntentNormaliser normaliser = (text, ns) -> {
            if ("household:finance".equals(ns)) {
                return new IntentResolution.Ambiguous(List.of(candidate1, candidate2));
            }
            return new IntentResolution.Unresolved(text);
        };

        var          dispatcher = new ReflexDispatcher(evaluator(normaliser), detector, namespaces);
        ReflexResult result     = dispatcher.dispatch("do something with money", "user1");

        assertInstanceOf(ReflexResult.Ambiguous.class, result);
        var ambiguous = (ReflexResult.Ambiguous) result;
        assertEquals(2, ambiguous.candidates().size());
    }

    @Test
    void autoExecuteWithNoToolMappingFallsThrough() {
        GovernanceActDetector detector = stubDetector(List.of());
        IntentNormaliser normaliser = (text, ns) -> {
            if ("household:finance".equals(ns)) {
                return new IntentResolution.Resolved(
                        new AtomicIntent("unknown-intent", ns, Set.of()),
                        ConfidenceScore.of(0.98),
                        Map.of());
            }
            return new IntentResolution.Unresolved(text);
        };

        var          dispatcher = new ReflexDispatcher(evaluator(normaliser), detector, namespaces);
        ReflexResult result     = dispatcher.dispatch("do something unknown", "user1");

        assertInstanceOf(ReflexResult.Fallthrough.class, result);
    }

    @Test
    void governanceTakesPriorityOverHouseholdIntent() {
        var advisories = List.of(
                new DispatchAdvisory("governance:detect", Severity.WARNING,
                                     "Act detected", Map.of("template_name", "approval"), null));
        GovernanceActDetector detector = stubDetector(advisories);
        IntentNormaliser normaliser = (text, ns) ->
                                              new IntentResolution.Resolved(
                                                      new AtomicIntent("check-balance", ns, Set.of()),
                                                      ConfidenceScore.of(0.98), Map.of());

        var          dispatcher = new ReflexDispatcher(evaluator(normaliser), detector, namespaces);
        ReflexResult result     = dispatcher.dispatch("I approve checking my balance", "user1");

        assertInstanceOf(ReflexResult.Governance.class, result);
    }

    @Test
    void outOfScopeFallsThrough() {
        GovernanceActDetector detector = stubDetector(List.of());
        IntentNormaliser normaliser = (text, ns) ->
                                              new IntentResolution.OutOfScope(text, "not in domain");

        var          dispatcher = new ReflexDispatcher(evaluator(normaliser), detector, namespaces);
        ReflexResult result     = dispatcher.dispatch("random nonsense", "user1");

        assertInstanceOf(ReflexResult.Fallthrough.class, result);
    }

    @Test
    void secondNamespaceResolvesWhenFirstDoesNot() {
        GovernanceActDetector detector = stubDetector(List.of());
        toolMappings.register(new ToolMapping("schedule-repair", "household:maintenance",
                                              "create_repair_task", Map.of()));

        IntentNormaliser normaliser = (text, ns) -> {
            if ("household:maintenance".equals(ns)) {
                return new IntentResolution.Resolved(
                        new AtomicIntent("schedule-repair", ns, Set.of()),
                        ConfidenceScore.of(0.97),
                        Map.of());
            }
            return new IntentResolution.Unresolved(text);
        };

        var          dispatcher = new ReflexDispatcher(evaluator(normaliser), detector, namespaces);
        ReflexResult result     = dispatcher.dispatch("schedule a boiler repair", "user1");

        assertInstanceOf(ReflexResult.Executed.class, result);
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

    static class NoOpIntentRegistry implements IntentRegistry {
        @Override
        public void register(AtomicIntent intent)                                      {}

        @Override
        public java.util.Optional<AtomicIntent> resolve(String name, String namespace) {return java.util.Optional.empty();}

        @Override
        public Set<AtomicIntent> allIntents(String namespace)                          {return Set.of();}
    }
}
