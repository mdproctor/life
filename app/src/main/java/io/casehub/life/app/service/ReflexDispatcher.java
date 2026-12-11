package io.casehub.life.app.service;

import io.casehub.life.api.avatar.AvatarEvent;
import io.casehub.platform.api.nlp.ConfidenceScore.ConfidenceBand;
import io.casehub.platform.api.nlp.IntentNormaliser;
import io.casehub.platform.api.nlp.IntentResolution;
import io.casehub.platform.api.nlp.ToolMapping;
import io.casehub.platform.api.nlp.ToolMappingRegistry;
import io.casehub.qhorus.api.message.MessageType;
import io.casehub.qhorus.api.spi.DispatchAdvisory;
import io.casehub.qhorus.runtime.governance.GovernanceActDetector;
import io.smallrye.mutiny.Multi;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

public class ReflexDispatcher {

    private static final UUID AVATAR_CHANNEL_ID =
            UUID.nameUUIDFromBytes("life:avatar".getBytes(StandardCharsets.UTF_8));

    private final IntentNormaliser normaliser;
    private final GovernanceActDetector governanceDetector;
    private final ToolMappingRegistry toolMappings;
    private final List<String> householdNamespaces;

    public ReflexDispatcher(IntentNormaliser normaliser,
                            GovernanceActDetector governanceDetector,
                            ToolMappingRegistry toolMappings,
                            List<String> householdNamespaces) {
        this.normaliser = Objects.requireNonNull(normaliser, "normaliser");
        this.governanceDetector = Objects.requireNonNull(governanceDetector, "governanceDetector");
        this.toolMappings = Objects.requireNonNull(toolMappings, "toolMappings");
        this.householdNamespaces = List.copyOf(householdNamespaces);
    }

    public ReflexResult dispatch(String text, String principalId) {
        List<DispatchAdvisory> advisories = governanceDetector.detect(
                text, MessageType.COMMAND, principalId, AVATAR_CHANNEL_ID);
        if (!advisories.isEmpty()) {
            return new ReflexResult.Governance(advisories);
        }

        for (String ns : householdNamespaces) {
            IntentResolution resolution = normaliser.resolve(text, ns);
            switch (resolution) {
                case IntentResolution.Resolved r -> {
                    return handleResolved(r, ns, text);
                }
                case IntentResolution.Ambiguous a -> {
                    return new ReflexResult.Ambiguous(a.candidates());
                }
                default -> {}
            }
        }

        return new ReflexResult.Fallthrough();
    }

    private ReflexResult handleResolved(IntentResolution.Resolved r, String ns, String text) {
        ConfidenceBand band = r.confidence().band();

        if (band == ConfidenceBand.ESCALATE) {
            return new ReflexResult.Fallthrough();
        }

        if (band == ConfidenceBand.CONFIRM) {
            return new ReflexResult.Confirmation(r);
        }

        Optional<ToolMapping> mapping = toolMappings.resolve(r.intent().name(), ns);
        if (mapping.isEmpty()) {
            return new ReflexResult.Fallthrough();
        }

        return executeReflex(r, mapping.get(), text);
    }

    private ReflexResult executeReflex(IntentResolution.Resolved r, ToolMapping mapping, String text) {
        var mappedParams = mapping.mapFields(r.extractedFields());
        Multi<AvatarEvent> events = Multi.createFrom().items(
                new AvatarEvent.ActionCard(mapping.toolName(),
                        mappedParams.toString()));
        return new ReflexResult.Executed(events);
    }
}
