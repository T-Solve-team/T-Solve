package vn.tsolve.knowledgegap.service.impl;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.tsolve.identity.dto.DirectoryAccount;
import vn.tsolve.identity.service.AccountDirectory;
import vn.tsolve.knowledgegap.config.KnowledgeGapProperties;
import vn.tsolve.knowledgegap.entity.GapStatus;
import vn.tsolve.knowledgegap.entity.KnowledgeGapSignal;
import vn.tsolve.knowledgegap.entity.KnowledgeGapTopic;
import vn.tsolve.knowledgegap.event.KnowledgeGapReopenedEvent;
import vn.tsolve.knowledgegap.repository.GapGroupingRepository;
import vn.tsolve.knowledgegap.repository.KnowledgeGapSignalRepository;
import vn.tsolve.knowledgegap.repository.KnowledgeGapTopicRepository;
import vn.tsolve.knowledgegap.service.GapGroupingService;

@Service
public class GapGroupingServiceImpl implements GapGroupingService {

    /** Per-Workspace transaction advisory lock key ("KG_GROUP" in ASCII). */
    static final long GROUPING_LOCK_KEY = 0x4B475F47524F5550L;

    private final KnowledgeGapSignalRepository signals;
    private final KnowledgeGapTopicRepository topics;
    private final GapGroupingRepository grouping;
    private final KnowledgeGapProperties properties;
    private final ObjectProvider<AccountDirectory> accountDirectory;
    private final ObjectProvider<GapPorts> gapPorts;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public GapGroupingServiceImpl(
            KnowledgeGapSignalRepository signals,
            KnowledgeGapTopicRepository topics,
            GapGroupingRepository grouping,
            KnowledgeGapProperties properties,
            ObjectProvider<AccountDirectory> accountDirectory,
            ObjectProvider<GapPorts> gapPorts,
            ApplicationEventPublisher events,
            ObjectProvider<Clock> clock) {
        this.signals = signals;
        this.topics = topics;
        this.grouping = grouping;
        this.properties = properties;
        this.accountDirectory = accountDirectory;
        this.gapPorts = gapPorts;
        this.events = events;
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
            reopenIfNeeded(topicId);
            return;
        }

        String title = GapTitle.of(signal.getText());
        UUID topicId = grouping.createTopicFromSignal(signalId, title, Instant.now(clock));
        if (topicId == null) {
            throw new IllegalStateException("Topic was not created during grouping");
        }
        assignSignal(signalId, topicId);
    }

    private void reopenIfNeeded(UUID topicId) {
        KnowledgeGapTopic topic = topics.findByIdForUpdate(topicId)
                .orElseThrow(() -> new IllegalStateException("Topic disappeared during grouping"));
        if (topic.getStatus() != GapStatus.CLOSED || topic.getClosedAt() == null) {
            return;
        }

        int requiredSignals = properties.reopenSignals();
        Instant closedAt = topic.getClosedAt();
        List<Instant> recentAfterClose =
                grouping.findRecentSignalTimesAfterClose(topicId, closedAt, PageRequest.of(0, requiredSignals));
        if (recentAfterClose.size() < requiredSignals) {
            return;
        }

        Instant newest = recentAfterClose.getFirst();
        Instant oldest = recentAfterClose.get(requiredSignals - 1);
        Duration maxSpan = Duration.ofDays(properties.reopenDays());
        if (Duration.between(oldest, newest).compareTo(maxSpan) > 0) {
            return;
        }

        UUID assigneeId = topic.getAssigneeId();
        boolean keepAssignee = isActiveAssignee(assigneeId);
        Instant reopenedAt = Instant.now(clock);
        topic.reopen(reopenedAt, keepAssignee);
        topics.save(topic);

        if (keepAssignee) {
            int newSignals = Math.toIntExact(grouping.countSignalsAfterClose(topicId, closedAt));
            String departmentName = resolveDepartmentName(topic.getDepartmentId());
            events.publishEvent(new KnowledgeGapReopenedEvent(
                    topic.getId(), assigneeId, topic.getTitle(), departmentName, newSignals, reopenedAt));
        }
    }

    private boolean isActiveAssignee(UUID assigneeId) {
        if (assigneeId == null) {
            return false;
        }
        AccountDirectory directory = accountDirectory.getIfAvailable();
        if (directory == null) {
            return false;
        }
        return directory.findById(assigneeId).map(DirectoryAccount::active).orElse(false);
    }

    private String resolveDepartmentName(UUID departmentId) {
        if (departmentId == null) {
            return null;
        }
        GapPorts ports = gapPorts.getIfAvailable();
        if (ports == null) {
            return null;
        }
        String name = ports.departmentNames(Set.of(departmentId)).get(departmentId);
        return name == null || name.isBlank() ? null : name;
    }

    private void assignSignal(UUID signalId, UUID topicId) {
        if (grouping.assignSignalToTopic(signalId, topicId) != 1) {
            throw new IllegalStateException("Signal was not assigned to topic during grouping");
        }
    }
}
