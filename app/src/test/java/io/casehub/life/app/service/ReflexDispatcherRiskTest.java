package io.casehub.life.app.service;

import io.casehub.life.api.HouseholdActionType;
import io.casehub.platform.api.nlp.AtomicIntent;
import io.casehub.platform.api.nlp.ConfidenceScore;
import io.casehub.platform.api.nlp.IntentNormaliser;
import io.casehub.platform.api.nlp.IntentResolution;
import io.casehub.platform.api.nlp.ToolMapping;
import io.casehub.platform.nlp.intent.InMemoryToolMappingRegistry;
import io.casehub.platform.nlp.intent.ReflexEvaluator;
import io.casehub.qhorus.api.message.MessageType;
import io.casehub.qhorus.api.spi.DispatchAdvisory;
import io.casehub.qhorus.runtime.governance.GovernanceActDetector;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertInstanceOf;

class ReflexDispatcherRiskTest {

    private InMemoryToolMappingRegistry toolMappings;
    private ReflexDispatcher            dispatcher;

    @BeforeEach
    void setUp() {
        toolMappings = new InMemoryToolMappingRegistry();
        toolMappings.register(new ToolMapping("pay-bill", "household:finance",
                                              "make_payment", Map.of("billType", "type")));
        toolMappings.register(new ToolMapping("check-balance", "household:finance",
                                              "get_balance", Map.of()));
        toolMappings.register(new ToolMapping("book-specialist", "household:finance",
                                              "book_specialist_appt", Map.of()));
    }

    private ReflexEvaluator evaluator(IntentNormaliser normaliser) {
        return new ReflexEvaluator(normaliser, toolMappings, new ReflexDispatcherTest.NoOpIntentRegistry());
    }

    @Test
    void autoExecuteWithAlwaysGatePolicyPromotesToConfirmation() {
        var riskMap = Map.of("book_specialist_appt", HouseholdActionType.HEALTH_APPOINTMENT_SPECIALIST);

        IntentNormaliser normaliser = (text, ns) ->
                                              new IntentResolution.Resolved(
                                                      new AtomicIntent("book-specialist", ns, Set.of()),
                                                      ConfidenceScore.of(0.98), Map.of());

        dispatcher = new ReflexDispatcher(evaluator(normaliser), stubDetector(List.of()),
                                          List.of("household:finance"), riskMap);

        ReflexResult result = dispatcher.dispatch("book specialist appointment", "user1");
        assertInstanceOf(ReflexResult.Confirmation.class, result);
    }

    @Test
    void autoExecuteWithNeverGatePolicyExecutesNormally() {
        var riskMap = Map.<String, HouseholdActionType>of();

        IntentNormaliser normaliser = (text, ns) ->
                                              new IntentResolution.Resolved(
                                                      new AtomicIntent("check-balance", ns, Set.of()),
                                                      ConfidenceScore.of(0.98), Map.of());

        dispatcher = new ReflexDispatcher(evaluator(normaliser), stubDetector(List.of()),
                                          List.of("household:finance"), riskMap);

        ReflexResult result = dispatcher.dispatch("check balance", "user1");
        assertInstanceOf(ReflexResult.Executed.class, result);
    }

    @Test
    void autoExecuteWithAmountThresholdAboveThresholdPromotesToConfirmation() {
        var riskMap = Map.of("make_payment", HouseholdActionType.SPEND_PURCHASE);

        IntentNormaliser normaliser = (text, ns) ->
                                              new IntentResolution.Resolved(
                                                      new AtomicIntent("pay-bill", ns, Set.of("billType", "amount")),
                                                      ConfidenceScore.of(0.98),
                                                      Map.of("billType", "electricity", "amount", "5000"));

        dispatcher = new ReflexDispatcher(evaluator(normaliser), stubDetector(List.of()),
                                          List.of("household:finance"), riskMap);

        ReflexResult result = dispatcher.dispatch("pay electricity bill 5000", "user1");
        assertInstanceOf(ReflexResult.Confirmation.class, result);
    }

    @Test
    void autoExecuteWithAmountThresholdBelowThresholdExecutes() {
        var riskMap = Map.of("make_payment", HouseholdActionType.SPEND_PURCHASE);

        IntentNormaliser normaliser = (text, ns) ->
                                              new IntentResolution.Resolved(
                                                      new AtomicIntent("pay-bill", ns, Set.of("billType", "amount")),
                                                      ConfidenceScore.of(0.98),
                                                      Map.of("billType", "electricity", "amount", "10"));

        dispatcher = new ReflexDispatcher(evaluator(normaliser), stubDetector(List.of()),
                                          List.of("household:finance"), riskMap);

        ReflexResult result = dispatcher.dispatch("pay electricity bill 10", "user1");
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
}
