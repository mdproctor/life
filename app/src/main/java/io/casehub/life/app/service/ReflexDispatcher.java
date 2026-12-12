package io.casehub.life.app.service;

import io.casehub.life.api.HouseholdActionType;
import io.casehub.life.api.avatar.AvatarEvent;
import io.casehub.platform.api.nlp.IntentResolution;
import io.casehub.platform.api.nlp.ToolMapping;
import io.casehub.platform.nlp.intent.ReflexDecision;
import io.casehub.platform.nlp.intent.ReflexEvaluator;
import io.casehub.qhorus.api.message.MessageType;
import io.casehub.qhorus.api.spi.DispatchAdvisory;
import io.casehub.qhorus.runtime.governance.GovernanceActDetector;
import io.smallrye.mutiny.Multi;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

public class ReflexDispatcher {

    private static final UUID   AVATAR_CHANNEL_ID        =
            UUID.nameUUIDFromBytes("life:avatar".getBytes(StandardCharsets.UTF_8));
    private static final double DEFAULT_AMOUNT_THRESHOLD = 100.0;

    private final ReflexEvaluator                  evaluator;
    private final GovernanceActDetector            governanceDetector;
    private final List<String>                     householdNamespaces;
    private final Map<String, HouseholdActionType> riskMap;
    private final DirectInvoker                    directInvoker;

    public ReflexDispatcher(ReflexEvaluator evaluator,
                            GovernanceActDetector governanceDetector,
                            List<String> householdNamespaces) {
        this(evaluator, governanceDetector, householdNamespaces, Map.of(), null);
    }

    public ReflexDispatcher(ReflexEvaluator evaluator,
                            GovernanceActDetector governanceDetector,
                            List<String> householdNamespaces,
                            Map<String, HouseholdActionType> riskMap) {
        this(evaluator, governanceDetector, householdNamespaces, riskMap, null);
    }

    public ReflexDispatcher(ReflexEvaluator evaluator,
                            GovernanceActDetector governanceDetector,
                            List<String> householdNamespaces,
                            Map<String, HouseholdActionType> riskMap,
                            DirectInvoker directInvoker) {
        this.evaluator           = Objects.requireNonNull(evaluator, "evaluator");
        this.governanceDetector  = Objects.requireNonNull(governanceDetector, "governanceDetector");
        this.householdNamespaces = List.copyOf(householdNamespaces);
        this.riskMap             = Map.copyOf(riskMap);
        this.directInvoker       = directInvoker;
    }

    public ReflexResult dispatch(String text, String principalId) {
        List<DispatchAdvisory> advisories = governanceDetector.detect(
                text, MessageType.COMMAND, principalId, AVATAR_CHANNEL_ID);
        if (!advisories.isEmpty()) {
            return new ReflexResult.Governance(advisories);
        }

        ReflexDecision decision = evaluator.evaluate(text, householdNamespaces);
        return switch (decision) {
            case ReflexDecision.Execute e -> {
                if (isHighRisk(e.toolMapping().toolName(), e.resolved().extractedFields())) {
                    yield new ReflexResult.Confirmation(e.resolved());
                }
                yield executeReflex(e.resolved(), e.toolMapping(), text);
            }
            case ReflexDecision.Confirm c -> new ReflexResult.Confirmation(c.resolved());
            case ReflexDecision.Ambiguous a -> new ReflexResult.Ambiguous(a.candidates());
            case ReflexDecision.Fallthrough f -> new ReflexResult.Fallthrough();
        };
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
                if (amountStr == null) {yield false;}
                try {
                    yield Double.parseDouble(amountStr) >= DEFAULT_AMOUNT_THRESHOLD;
                } catch (NumberFormatException e) {
                    yield false;
                }
            }
            case NEVER -> false;
        };
    }

    private ReflexResult executeReflex(IntentResolution.Resolved r,
                                       ToolMapping mapping,
                                       String text) {
        var mappedParams = mapping.mapFields(r.extractedFields());
        if (directInvoker != null && directInvoker.hasInvoker(mapping.toolName())) {
            Object result = directInvoker.invoke(mapping.toolName(), mappedParams);
            String data   = result != null ? result.toString() : "";
            Multi<AvatarEvent> events = Multi.createFrom().items(
                    new AvatarEvent.ActionCard(mapping.toolName(), data));
            return new ReflexResult.Executed(events);
        }
        Multi<AvatarEvent> events = Multi.createFrom().items(
                new AvatarEvent.ActionCard(mapping.toolName(), mappedParams.toString()));
        return new ReflexResult.Executed(events);
    }
}
