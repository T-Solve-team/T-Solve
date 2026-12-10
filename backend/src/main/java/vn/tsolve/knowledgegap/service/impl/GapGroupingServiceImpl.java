package vn.tsolve.knowledgegap.service.impl;

import java.time.Clock;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.tsolve.knowledgegap.config.KnowledgeGapProperties;
import vn.tsolve.knowledgegap.entity.KnowledgeGapSignal;
import vn.tsolve.knowledgegap.repository.GapGroupingRepository;
import vn.tsolve.knowledgegap.repository.KnowledgeGapSignalRepository;
import vn.tsolve.knowledgegap.service.GapGroupingService;

@Service
public class GapGroupingServiceImpl implements GapGroupingService {

    /** Per-Workspace transaction advisory lock key ("KG_GROUP" in ASCII). */
    static final long GROUPING_LOCK_KEY = 0x4B475F47524F5550L;

    private final KnowledgeGapSignalRepository signals;
    private final GapGroupingRepository grouping;
    private final KnowledgeGapProperties properties;
    private final Clock clock;

    public GapGroupingServiceImpl(
            KnowledgeGapSignalRepository signals,
            GapGroupingRepository grouping,
            KnowledgeGapProperties properties,
            ObjectProvider<Clock> clock) {
        this.signals = signals;
        this.grouping = grouping;
        this.properties = properties;
        this.clock = clock.getIfAvailable(Clock::systemUTC);
    }

    @Override
    @Transactional
    public void group(UUID signalId) {
        Objects.requireNonNull(signalId, "signalId");
        grouping.acquireGroupingLock(GROUPING_LOCK_KEY);

        Optional<KnowledgeGapSignal> loaded = signals.findById(signalId);
        if (loaded.isEmpty()) {
            return;
        }
        KnowledgeGapSignal signal = loaded.get();
        if (signal.getTopicId() != null) {
            return;
        }

        double threshold = properties.joinSimilarity() - SIMILARITY_EPSILON;
        Optional<GapGroupingRepository.NearestTopic> nearest = grouping.findNearestTopic(signalId);
        if (nearest.isPresent() && nearest.get().getSimilarity() >= threshold) {
            UUID topicId = nearest.get().getTopicId();
            assignSignal(signalId, topicId);
            if (grouping.updateTopicAfterJoin(topicId, signal.getOccurredAt()) != 1) {
                throw new IllegalStateException("Topic was not updated during grouping");
            }
            return;
        }

        String title = GapTitle.of(signal.getText());
        UUID topicId = grouping.createTopicFromSignal(signalId, title, Instant.now(clock));
        if (topicId == null) {
            throw new IllegalStateException("Topic was not created during grouping");
        }
        assignSignal(signalId, topicId);
    }

    private void assignSignal(UUID signalId, UUID topicId) {
        if (grouping.assignSignalToTopic(signalId, topicId) != 1) {
            throw new IllegalStateException("Signal was not assigned to topic during grouping");
        }
    }
}
