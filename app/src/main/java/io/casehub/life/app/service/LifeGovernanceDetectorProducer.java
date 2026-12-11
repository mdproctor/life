package io.casehub.life.app.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.casehub.platform.api.nlp.CaseFoldingTextNormaliser;
import io.casehub.platform.api.nlp.NormalisationChain;
import io.casehub.platform.api.nlp.TextNormaliser;
import io.casehub.qhorus.api.governance.BuiltInGovernanceActs;
import io.casehub.qhorus.runtime.governance.DefaultGovernanceActCatalogue;
import io.casehub.qhorus.api.message.Commitment;
import io.casehub.qhorus.api.message.CommitmentState;
import io.casehub.qhorus.api.store.CommitmentReader;
import io.casehub.qhorus.runtime.governance.GovernanceActDetector;
import io.casehub.qhorus.runtime.governance.GovernanceActMatchingService;
import io.casehub.qhorus.runtime.governance.WhitespaceTextNormaliser;
import io.casehub.template.registry.CorpusLoader;
import io.casehub.template.registry.InMemoryTemplateRegistry;
import io.casehub.template.registry.TemplateNamespace;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Produces;
import org.jboss.logging.Logger;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@ApplicationScoped
public class LifeGovernanceDetectorProducer {

    private static final Logger LOG = Logger.getLogger(LifeGovernanceDetectorProducer.class);

    private static final UUID AVATAR_CHANNEL_ID =
            UUID.nameUUIDFromBytes("life:avatar".getBytes(StandardCharsets.UTF_8));

    private static final List<String> CORPUS_FILES = List.of(
            "corpus/governance/task.corpus.yaml",
            "corpus/governance/review.corpus.yaml",
            "corpus/governance/escalation.corpus.yaml",
            "corpus/governance/negotiation.corpus.yaml",
            "corpus/governance/implicit.corpus.yaml");

    @Produces
    @ApplicationScoped
    GovernanceActDetector governanceDetector() {
        var registry = new InMemoryTemplateRegistry();
        TextNormaliser normaliser = new NormalisationChain(
                new WhitespaceTextNormaliser(),
                new CaseFoldingTextNormaliser());
        loadCorpus(registry, normaliser);

        var catalogue = new DefaultGovernanceActCatalogue(BuiltInGovernanceActs.ALL);
        var matchingService = new GovernanceActMatchingService(registry, catalogue, normaliser);

        return new GovernanceActDetector(matchingService,
                new NoOpCommitmentReader(), new ObjectMapper());
    }

    public static UUID avatarChannelId() {
        return AVATAR_CHANNEL_ID;
    }

    private static void loadCorpus(InMemoryTemplateRegistry registry, TextNormaliser normaliser) {
        for (String path : CORPUS_FILES) {
            try (InputStream is = Thread.currentThread().getContextClassLoader()
                    .getResourceAsStream(path)) {
                if (is == null) {
                    LOG.warnf("Corpus file not found: %s", path);
                    continue;
                }
                TemplateNamespace ns = CorpusLoader.loadNamespace(is);
                if (normaliser != null) {
                    ns = GovernanceActMatchingService.normalisePatterns(ns, normaliser);
                }
                registry.register(ns);
            } catch (Exception e) {
                LOG.warnf("Failed to load corpus '%s': %s", path, e.getMessage());
            }
        }
    }

    private static class NoOpCommitmentReader implements CommitmentReader {
        @Override public Optional<Commitment> findById(UUID id) { return Optional.empty(); }
        @Override public Optional<Commitment> findByCorrelationId(String id) { return Optional.empty(); }
        @Override public List<Commitment> findAllByCorrelationId(String id) { return List.of(); }
        @Override public List<Commitment> findByIds(Collection<UUID> ids) { return List.of(); }
        @Override public List<Commitment> findOpenByObligor(String obligor, UUID channelId) { return List.of(); }
        @Override public List<Commitment> findOpenByRequester(String requester, UUID channelId) { return List.of(); }
        @Override public List<Commitment> findByState(CommitmentState state, UUID channelId) { return List.of(); }
        @Override public List<Commitment> findByChannel(UUID channelId) { return List.of(); }
        @Override public List<Commitment> findOpenByChannelId(UUID channelId) { return List.of(); }
        @Override public List<Commitment> findExpiredBefore(Instant cutoff) { return List.of(); }
        @Override public List<Commitment> findAllOpen() { return List.of(); }
        @Override public List<Commitment> findByObligorInTenancy(String obligor, String tenancyId) { return List.of(); }
    }
}
