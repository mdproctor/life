package io.casehub.life.app.service;

import io.casehub.template.registry.InMemoryTemplateRegistry;
import io.casehub.template.registry.UnifiedTemplateRegistry;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Produces;

@ApplicationScoped
public class LifeTemplateRegistryProducer {

    @Produces
    @ApplicationScoped
    UnifiedTemplateRegistry templateRegistry() {
        return new InMemoryTemplateRegistry();
    }
}
