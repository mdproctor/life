package io.casehub.life.app.service;

import io.casehub.life.api.HouseholdActionType;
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
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

public class ReflexDispatcher {

    private static final UUID AVATAR_CHANNEL_ID =
            UUID.nameUUIDFromBytes("life:avatar".getBytes(StandardCharsets.UTF_8));
    private static final double DEFAULT_AMOUNT_THRESHOLD = 100.0;

    private final IntentNormaliser normaliser;
    private final GovernanceActDetector governanceDetector;
    private final ToolMappingRegistry toolMappings;
    private final List<String> householdNamespaces;
    private final Map<String, HouseholdActionType> riskMap;
    private final DirectInvoker directInvoker;

    public ReflexDispatcher(IntentNormaliser normaliser,
                            GovernanceActDetector governanceDetector,
                            ToolMappingRegistry toolMappings,
                            List<String> householdNamespaces) {
        this(normaliser, governanceDetector, toolMappings, householdNamespaces, Map.of(), null);
    }

    public ReflexDispatcher(IntentNormaliser normaliser,
                            GovernanceActDetector governanceDetector,
                            ToolMappingRegistry toolMappings,
                            List<String> householdNamespaces,
                            Map<String, HouseholdActionType> riskMap) {
        this(normaliser, governanceDetector, toolMappings, householdNamespaces, riskMap, null);
    }

    public ReflexDispatcher(IntentNormaliser normaliser,
                            GovernanceActDetector governanceDetector,
                            ToolMappingRegistry toolMappings,
                            List<String> householdNamespaces,
                            Map<String, HouseholdActionType> riskMap,
                            DirectInvoker directInvoker) {
        this.normaliser = Objects.requireNonNull(normaliser, "normaliser");
        this.governanceDetector = Objects.requireNonNull(governanceDetector, "governanceDetector");
        this.toolMappings = Objects.requireNonNull(toolMappings, "toolMappings");
        this.householdNamespaces = List.copyOf(householdNamespaces);
        this.riskMap = Map.copyOf(riskMap);
        this.directInvoker = directInvoker;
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

        if (isHighRisk(mapping.get().toolName(), r.extractedFields())) {
            return new ReflexResult.Confirmation(r);
        }

        if (!hasRequiredParameters(r)) {
            return new ReflexResult.Fallthrough();
        }

        return executeReflex(r, mapping.get(), text);
    }

    private boolean hasRequiredParameters(IntentResolution.Resolved r) {
        var required = r.intent().parameters();
        if (required.isEmpty()) return true;
        return r.extractedFields().keySet().containsAll(required);
    }

    private boolean isHighRisk(String toolName, Map<String, String> fields) {
        HouseholdActionType actionType = riskMap.get(toolName);
        if (actionType == null) {
            return false;
        }
        return switch (actionType.gatePolicy()) {
            case ALWAYS -> true;
            case AMOUNT_THRESHOLD -> {
                String amountStr = fields.get("amount");
                if (amountStr == null) yield false;
                try {
                    yield Double.parseDouble(amountStr) >= DEFAULT_AMOUNT_THRESHOLD;
                } catch (NumberFormatException e) {
                    yield false;
                }
            }
            case NEVER -> false;
        };
    }

    private ReflexResult executeReflex(IntentResolution.Resolved r, ToolMapping mapping, String text) {
        var mappedParams = mapping.mapFields(r.extractedFields());
        if (directInvoker != null && directInvoker.hasInvoker(mapping.toolName())) {
            Object result = directInvoker.invoke(mapping.toolName(), mappedParams);
            String data = result != null ? result.toString() : "";
            Multi<AvatarEvent> events = Multi.createFrom().items(
                    new AvatarEvent.ActionCard(mapping.toolName(), data));
            return new ReflexResult.Executed(events);
        }
        Multi<AvatarEvent> events = Multi.createFrom().items(
                new AvatarEvent.ActionCard(mapping.toolName(), mappedParams.toString()));
        return new ReflexResult.Executed(events);
    }
}
