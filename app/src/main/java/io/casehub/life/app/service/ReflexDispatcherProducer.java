package io.casehub.life.app.service;

import io.casehub.life.api.HouseholdActionType;
import io.casehub.platform.api.nlp.IntentNormaliser;
import io.casehub.platform.api.nlp.IntentRegistry;
import io.casehub.platform.api.nlp.ToolMappingRegistry;
import io.casehub.platform.nlp.intent.ReflexEvaluator;
import io.casehub.qhorus.runtime.governance.GovernanceActDetector;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Produces;

import java.util.List;
import java.util.Map;

@ApplicationScoped
public class ReflexDispatcherProducer {


    @Produces
    @ApplicationScoped
    ReflexEvaluator reflexEvaluator(IntentNormaliser normaliser,
                                    ToolMappingRegistry toolMappings,
                                    IntentRegistry intentRegistry) {
        return new ReflexEvaluator(normaliser, toolMappings, intentRegistry);
    }

    @Produces
    @ApplicationScoped
    ReflexDispatcher reflexDispatcher(ReflexEvaluator evaluator,
                                      GovernanceActDetector governanceDetector,
                                      DirectInvoker directInvoker) {
        List<String> namespaces = List.of(
                LifeHouseholdIntentBootstrap.NS_FINANCE,
                LifeHouseholdIntentBootstrap.NS_MAINTENANCE,
                LifeHouseholdIntentBootstrap.NS_CALENDAR);
        Map<String, HouseholdActionType> riskMap = Map.of(
                "make_payment", HouseholdActionType.SPEND_PURCHASE,
                "transfer_money", HouseholdActionType.SPEND_PURCHASE,
                "book_specialist_appt", HouseholdActionType.HEALTH_APPOINTMENT_SPECIALIST,
                "create_repair_task", HouseholdActionType.CONTRACTOR_ENGAGE);
        return new ReflexDispatcher(evaluator, governanceDetector,
                                    namespaces, riskMap, directInvoker);
    }
}
