package vn.tsolve.tracker.service.impl;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.tsolve.tracker.dto.ActorType;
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
    private static final int MAX_TEXT_LENGTH = 500;
    private static final int MAX_REASON_LENGTH = 40;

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
        String countdownState = result.getCountdownState();

        Instant commentedAt = null;
        boolean duplicateConfirmed = false;
        boolean duplicateDismissed = false;
        int insertedCount = 0;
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
                insertedCount++;
                log.info("Recorded issue assist event: issueKey={}, type={}", issueKey, event.type());
                if (event.type() == TimelineEventType.COMMENTED && commentedAt == null) {
                    commentedAt = event.at();
                }
                if (event.type() == TimelineEventType.DUPLICATE_LINKED) {
                    duplicateConfirmed = true;
                }
                if (event.type() == TimelineEventType.DUPLICATE_DISMISSED) {
                    duplicateDismissed = true;
                }
            } else {
                log.debug("Skipped duplicate issue assist event: issueKey={}, type={}", issueKey, event.type());
            }
        }

        if (!toRecord.isEmpty() && insertedCount == 0) {
            return;
        }

        if (outcome != null) {
            suggestionResultRepository.updateOutcome(suggestionId, outcome);
            log.info("Updated issue assist outcome: issueKey={}, outcome={}", issueKey, outcome);
        }
        if (resolverId != null) {
            suggestionResultRepository.updateResolver(suggestionId, resolverId);
            log.info("Updated issue assist resolver: issueKey={}, resolverId={}", issueKey, resolverId);
        }
        if (commentedAt != null && countdownState == null) {
            // AC-016.3 allows one Automatic comment per Issue; never restart a STOPPED or FINISHED countdown.
            suggestionResultRepository.markCountdownPending(suggestionId, commentedAt);
        }
        if (outcome != null && outcome != IssueOutcome.WAITING_FOR_REPORTER) {
            suggestionResultRepository.stopRunningCountdown(suggestionId);
        }
        if (duplicateConfirmed) {
            suggestionResultRepository.markDuplicateConfirmed(suggestionId);
            log.info("Updated issue assist duplicate decision: issueKey={}, decision=CONFIRMED", issueKey);
        } else if (duplicateDismissed) {
            suggestionResultRepository.markDuplicateDismissed(suggestionId);
            log.info("Updated issue assist duplicate decision: issueKey={}, decision=DISMISSED", issueKey);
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
            if (event.actorType() == ActorType.ACCOUNT && event.actorAccountId() == null) {
                throw new IllegalArgumentException("Actor account id is required for ACCOUNT actor");
            }
            if (event.reason() != null && event.reason().length() > MAX_REASON_LENGTH) {
                throw new IllegalArgumentException("Event reason exceeds " + MAX_REASON_LENGTH + " characters");
            }
            // AC-021.7: text is stored only for the Reporter's one-line answer comment; never echo it in the error.
            if (event.text() != null && event.type() != TimelineEventType.ANSWERED) {
                throw new IllegalArgumentException("Event text is allowed only for ANSWERED");
            }
            if (event.text() != null && event.text().length() > MAX_TEXT_LENGTH) {
                throw new IllegalArgumentException("Event text exceeds " + MAX_TEXT_LENGTH + " characters");
            }
        }
    }
}
