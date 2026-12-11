package io.casehub.life.app.service;

import io.casehub.life.api.avatar.AvatarEvent;
import io.casehub.life.app.engine.agent.LifeAvatarDescriptorProvider;
import io.casehub.platform.agent.AgentProvider;
import io.casehub.platform.agent.AgentSession;
import io.casehub.platform.agent.AgentSessionInit;
import io.smallrye.mutiny.Multi;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

@ApplicationScoped
public class LifeCognitiveAgentService {

    private final AgentProvider agentProvider;
    private final LifeAvatarDescriptorProvider descriptorProvider;
    private final LifeDomainContextProvider contextProvider;
    private final ReflexDispatcher reflexDispatcher;
    private final ConcurrentHashMap<String, AgentSession> sessions = new ConcurrentHashMap<>();

    @Inject
    public LifeCognitiveAgentService(
            AgentProvider agentProvider,
            LifeAvatarDescriptorProvider descriptorProvider,
            LifeDomainContextProvider contextProvider,
            ReflexDispatcher reflexDispatcher) {
        this.agentProvider = agentProvider;
        this.descriptorProvider = descriptorProvider;
        this.contextProvider = contextProvider;
        this.reflexDispatcher = reflexDispatcher;
    }

    public Multi<AvatarEvent> sendMessage(String principalId, String userMessage) {
        ReflexResult result = reflexDispatcher.dispatch(userMessage, principalId);

        return switch (result) {
            case ReflexResult.Executed e -> e.events();
            case ReflexResult.Confirmation c -> presentConfirmation(c.resolved());
            case ReflexResult.Ambiguous a -> presentAmbiguity(a.candidates());
            case ReflexResult.Governance g -> handleGovernance(g.advisories(), principalId, userMessage);
            case ReflexResult.Fallthrough f -> {
                var session = sessions.computeIfAbsent(principalId, this::createSession);
                yield session.query(userMessage)
                        .map(AvatarEventMapper::map)
                        .filter(Objects::nonNull);
            }
        };
    }

    private Multi<AvatarEvent> presentConfirmation(
            io.casehub.platform.api.nlp.IntentResolution.Resolved resolved) {
        var event = new AvatarEvent.ConfirmationRequired(
                resolved.intent().name(),
                "Confirm: " + resolved.intent().name() + " with " + resolved.extractedFields(),
                "This action will be executed if confirmed.");
        return Multi.createFrom().item(event);
    }

    private Multi<AvatarEvent> presentAmbiguity(
            java.util.List<io.casehub.platform.api.nlp.IntentResolution.Resolved> candidates) {
        var description = candidates.stream()
                .map(c -> c.intent().name())
                .collect(java.util.stream.Collectors.joining(", "));
        var event = new AvatarEvent.TextDelta(
                "I found multiple matches: " + description + ". Which did you mean?");
        return Multi.createFrom().item(event);
    }

    private Multi<AvatarEvent> handleGovernance(
            java.util.List<io.casehub.qhorus.api.spi.DispatchAdvisory> advisories,
            String principalId, String userMessage) {
        var session = sessions.computeIfAbsent(principalId, this::createSession);
        return session.query(userMessage)
                .map(AvatarEventMapper::map)
                .filter(Objects::nonNull);
    }

    public void closeSession(String principalId) {
        var session = sessions.remove(principalId);
        if (session != null) {
            session.close(Duration.ofSeconds(5));
        }
    }

    private AgentSession createSession(String principalId) {
        var descriptor = descriptorProvider.getDescriptor();
        var context = contextProvider.buildContextSummary();
        var systemPrompt = descriptor.briefing() + "\n\n" + context;
        var init = AgentSessionInit.of(systemPrompt);
        return agentProvider.openSession(init);
    }
}
