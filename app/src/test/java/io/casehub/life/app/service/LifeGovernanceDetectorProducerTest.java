package io.casehub.life.app.service;

import io.casehub.qhorus.api.message.MessageType;
import io.casehub.qhorus.api.spi.DispatchAdvisory;
import io.casehub.qhorus.runtime.governance.GovernanceActDetector;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class LifeGovernanceDetectorProducerTest {

    @Test
    void producedDetectorDetectsGovernanceActs() {
        var producer = new LifeGovernanceDetectorProducer();
        GovernanceActDetector detector = producer.governanceDetector();

        List<DispatchAdvisory> advisories = detector.detect(
                "I approve this review", MessageType.RESPONSE,
                "alice", UUID.randomUUID());

        assertThat(advisories).isNotEmpty();
        assertThat(advisories.stream()
                .anyMatch(a -> a.evidence().containsKey("template_name")))
                .isTrue();
    }

    @Test
    void producedDetectorHandlesUnmatchedContent() {
        var producer = new LifeGovernanceDetectorProducer();
        GovernanceActDetector detector = producer.governanceDetector();

        List<DispatchAdvisory> advisories = detector.detect(
                "hello world", MessageType.STATUS,
                "bob", UUID.randomUUID());

        assertThat(advisories).isNotEmpty();
    }
}
