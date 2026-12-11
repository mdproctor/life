package io.casehub.life.app.service;

import io.casehub.platform.api.nlp.IntentNormaliser;
import io.casehub.platform.api.nlp.ToolMappingRegistry;
import io.casehub.qhorus.runtime.governance.GovernanceActDetector;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Produces;

import java.util.List;

@ApplicationScoped
public class ReflexDispatcherProducer {

    @Produces
    @ApplicationScoped
    ReflexDispatcher reflexDispatcher(IntentNormaliser normaliser,
                                      GovernanceActDetector governanceDetector,
                                      ToolMappingRegistry toolMappings) {
        List<String> namespaces = List.of(
                LifeHouseholdIntentBootstrap.NS_FINANCE,
                LifeHouseholdIntentBootstrap.NS_MAINTENANCE,
                LifeHouseholdIntentBootstrap.NS_CALENDAR);
        return new ReflexDispatcher(normaliser, governanceDetector, toolMappings, namespaces);
    }
}
