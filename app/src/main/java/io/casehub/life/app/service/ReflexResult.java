package io.casehub.life.app.service;

import io.casehub.life.api.avatar.AvatarEvent;
import io.casehub.platform.api.nlp.IntentResolution;
import io.casehub.qhorus.api.spi.DispatchAdvisory;
import io.smallrye.mutiny.Multi;

import java.util.List;
import java.util.Objects;

public sealed interface ReflexResult {

    record Executed(Multi<AvatarEvent> events) implements ReflexResult {
        public Executed {
            Objects.requireNonNull(events, "events");
        }
    }

    record Governance(List<DispatchAdvisory> advisories) implements ReflexResult {
        public Governance {
            Objects.requireNonNull(advisories, "advisories");
            advisories = List.copyOf(advisories);
        }
    }

    record Confirmation(IntentResolution.Resolved resolved) implements ReflexResult {
        public Confirmation {
            Objects.requireNonNull(resolved, "resolved");
        }
    }

    record Ambiguous(List<IntentResolution.Resolved> candidates) implements ReflexResult {
        public Ambiguous {
            Objects.requireNonNull(candidates, "candidates");
            candidates = List.copyOf(candidates);
        }
    }

    record Fallthrough() implements ReflexResult {}
}
