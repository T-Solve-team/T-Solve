package vn.tsolve.tracker.service.impl;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.tsolve.tracker.dto.IssueOutcome;
import vn.tsolve.tracker.dto.TimelineEvent;
import vn.tsolve.tracker.dto.TimelineEventType;
import vn.tsolve.tracker.entity.SuggestionResult;
import vn.tsolve.tracker.repository.IssueAssistEventRepository;
import vn.tsolve.tracker.repository.SuggestionResultRepository;
import vn.tsolve.tracker.service.IssueAssistRecorder;

@Service
public class IssueAssistRecorderImpl implements IssueAssistRecorder {

    private static final Logger log = LoggerFactory.getLogger(IssueAssistRecorderImpl.class);

    private final SuggestionResultRepository suggestionResultRepository;
    private final IssueAssistEventRepository eventRepository;

    public IssueAssistRecorderImpl(
            SuggestionResultRepository suggestionResultRepository, IssueAssistEventRepository eventRepository) {
        this.suggestionResultRepository = suggestionResultRepository;
        this.eventRepository = eventRepository;
    }

    @Override
    @Transactional
    public void record(String issueKey, IssueOutcome outcome, UUID resolverId, List<TimelineEvent> events) {
        if (issueKey == null || issueKey.isBlank()) {
            throw new IllegalArgumentException("Issue key is required");
        }
        List<TimelineEvent> toRecord = events == null ? List.of() : events;
        validateEvents(toRecord);

        SuggestionResult result = suggestionResultRepository
                .findByJiraIssueKey(issueKey)
                .orElseThrow(() -> new IllegalArgumentException("Unknown issue key: " + issueKey));
        UUID suggestionId = result.getId();

        if (outcome != null) {
            suggestionResultRepository.updateOutcome(suggestionId, outcome);
            log.info("Updated issue assist outcome: issueKey={}, outcome={}", issueKey, outcome);
        }
        if (resolverId != null) {
            suggestionResultRepository.updateResolver(suggestionId, resolverId);
            log.info("Updated issue assist resolver: issueKey={}, resolverId={}", issueKey, resolverId);
        }

        Instant commentedAt = null;
        for (TimelineEvent event : toRecord) {
            int inserted = eventRepository.insertIfAbsent(
                    suggestionId,
                    event.type().name(),
                    event.at(),
                    event.actorType().name(),
                    event.actorAccountId(),
                    event.resolverId(),
                    event.previousResolverId(),
                    event.reason(),
                    event.text(),
                    event.dedupeKey());
            if (inserted > 0) {
                log.info("Recorded issue assist event: issueKey={}, type={}", issueKey, event.type());
                if (event.type() == TimelineEventType.COMMENTED && commentedAt == null) {
                    commentedAt = event.at();
                }
            } else {
                log.debug("Skipped duplicate issue assist event: issueKey={}, type={}", issueKey, event.type());
            }
        }

        if (commentedAt != null) {
            suggestionResultRepository.markCountdownPending(suggestionId, commentedAt);
        }
        if (outcome != null && outcome != IssueOutcome.WAITING_FOR_REPORTER) {
            suggestionResultRepository.stopRunningCountdown(suggestionId);
        }
    }

    private static void validateEvents(List<TimelineEvent> events) {
        for (TimelineEvent event : events) {
            if (event == null) {
                throw new IllegalArgumentException("Timeline event must not be null");
            }
            if (event.type() == null) {
                throw new IllegalArgumentException("Event type is required");
            }
            if (event.at() == null) {
                throw new IllegalArgumentException("Event time is required");
            }
            if (event.actorType() == null) {
                throw new IllegalArgumentException("Actor type is required");
            }
            // AC-021.7: text is stored only for the Reporter's one-line answer comment; never echo it in the error.
            if (event.text() != null && event.type() != TimelineEventType.ANSWERED) {
                throw new IllegalArgumentException("Event text is allowed only for ANSWERED");
            }
        }
    }
}
