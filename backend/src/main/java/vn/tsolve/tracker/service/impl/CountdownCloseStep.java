package vn.tsolve.tracker.service.impl;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import vn.tsolve.tracker.client.TicketTrackerClient;
import vn.tsolve.tracker.dto.ActorType;
import vn.tsolve.tracker.dto.IssueNotice;
import vn.tsolve.tracker.dto.IssueOutcome;
import vn.tsolve.tracker.dto.JiraAccount;
import vn.tsolve.tracker.dto.TimelineEvent;
import vn.tsolve.tracker.dto.TimelineEventType;
import vn.tsolve.tracker.dto.TrackerIssueState;
import vn.tsolve.tracker.entity.SuggestionResult;
import vn.tsolve.tracker.event.IssueClosedEvent;
import vn.tsolve.tracker.exception.JiraRejectedException;
import vn.tsolve.tracker.exception.JiraUnavailableException;
import vn.tsolve.tracker.repository.SuggestionResultRepository;
import vn.tsolve.tracker.service.IssueAssistNotifier;
import vn.tsolve.tracker.service.IssueAssistRecorder;
import vn.tsolve.tracker.service.IssueHandover;

/**
 * Runs the CLOSE_DUE step (AC-018.2, AC-018.8): transitions the Issue to the Done status category, records
 * {@code CLOSED_NO_RESPONSE} and publishes {@link IssueClosedEvent} in one short transaction, or hands the Issue to a
 * Resolver and tells Project Managers when closing fails.
 *
 * <p>Not {@code @Transactional}: outbound Jira calls and hand-over run outside database transactions (backend AGENTS
 * §4); the conditional outcome update, timeline write and event publication run in one transaction via
 * {@link CountdownTransactions}.
 */
@Component
class CountdownCloseStep {

    static final int MAX_UNAVAILABLE_ATTEMPTS = 3;

    private static final Logger log = LoggerFactory.getLogger(CountdownCloseStep.class);

    private static final int HTTP_UNAUTHORIZED = 401;
    private static final String CAUSE_CLOSE_FAILED = "CLOSE_FAILED";
    private static final String REASON_NO_DONE_TRANSITION = "NO_DONE_TRANSITION";
    private static final String REASON_CLOSE_REFUSED = "CLOSE_REFUSED";
    private static final String REASON_CLOSE_UNAVAILABLE = "CLOSE_UNAVAILABLE";
    private static final String DEDUPE_CLOSED_NO_RESPONSE = "closed-no-response";
    private static final String DEDUPE_CLOSE_FAILED_PREFIX = "close-failed:";

    private final TicketTrackerClient jira;
    private final IssueHandover handover;
    private final IssueAssistRecorder recorder;
    private final IssueAssistNotifier notifier;
    private final IssueAssistPorts ports;
    private final SuggestionResultRepository suggestionResultRepository;
    private final CountdownTransactions transactions;
    private final ApplicationEventPublisher events;

    CountdownCloseStep(
            TicketTrackerClient jira,
            IssueHandover handover,
            IssueAssistRecorder recorder,
            IssueAssistNotifier notifier,
            IssueAssistPorts ports,
            SuggestionResultRepository suggestionResultRepository,
            CountdownTransactions transactions,
            ApplicationEventPublisher events) {
        this.jira = jira;
        this.handover = handover;
        this.recorder = recorder;
        this.notifier = notifier;
        this.ports = ports;
        this.suggestionResultRepository = suggestionResultRepository;
        this.transactions = transactions;
        this.events = events;
    }

    void run(SuggestionResult row, TrackerIssueState state, JiraAccount account, Instant now) {
        if (row == null) {
            throw new IllegalArgumentException("Suggestion result row is required");
        }
        if (row.getJiraIssueKey() == null || row.getJiraIssueKey().isBlank()) {
            throw new IllegalArgumentException("Issue key is required");
        }
        if (state == null) {
            throw new IllegalArgumentException("Issue state is required");
        }
        if (account == null) {
            throw new IllegalArgumentException("Jira account is required");
        }
        if (now == null) {
            throw new IllegalArgumentException("Close time is required");
        }

        String issueKey = row.getJiraIssueKey();
        Optional<String> transitionId;
        try {
            transitionId = jira.doneTransition(account, issueKey);
        } catch (JiraRejectedException e) {
            if (e.getStatus() == HTTP_UNAUTHORIZED) {
                throw e;
            }
            String reason = closeRefusedReason(e.getStatus());
            log.warn("Close failed for {}: {} (status {})", issueKey, reason, e.getStatus());
            handleCloseFailure(row, state, reason, now);
            return;
        } catch (JiraUnavailableException e) {
            handleUnavailable(row, state, e, now);
            return;
        }

        if (transitionId == null || transitionId.isEmpty()) {
            log.warn("Close failed for {}: {}", issueKey, REASON_NO_DONE_TRANSITION);
            handleCloseFailure(row, state, REASON_NO_DONE_TRANSITION, now);
            return;
        }

        try {
            jira.transition(account, issueKey, transitionId.get());
        } catch (JiraRejectedException e) {
            if (e.getStatus() == HTTP_UNAUTHORIZED) {
                throw e;
            }
            String reason = closeRefusedReason(e.getStatus());
            log.warn("Close failed for {}: {} (status {})", issueKey, reason, e.getStatus());
            handleCloseFailure(row, state, reason, now);
            return;
        } catch (JiraUnavailableException e) {
            handleUnavailable(row, state, e, now);
            return;
        }

        recordClosed(row, now);
    }

    private void recordClosed(SuggestionResult row, Instant now) {
        String issueKey = row.getJiraIssueKey();
        TimelineEvent closedEvent = new TimelineEvent(
                TimelineEventType.CLOSED_NO_RESPONSE,
                now,
                ActorType.SYSTEM,
                null,
                null,
                null,
                null,
                null,
                DEDUPE_CLOSED_NO_RESPONSE);
        transactions.run(() -> {
            if (suggestionResultRepository.markClosedNoResponse(row.getId(), now) == 0) {
                log.info("Skipped closing {}: outcome is no longer WAITING_FOR_REPORTER", issueKey);
                return;
            }
            recorder.record(issueKey, null, null, List.of(closedEvent));
            events.publishEvent(new IssueClosedEvent(issueKey, IssueOutcome.CLOSED_NO_RESPONSE, row.getBestTicketId()));
            log.info("Closed issue for no response: {}", issueKey);
        });
    }

    private void handleUnavailable(
            SuggestionResult row, TrackerIssueState state, JiraUnavailableException e, Instant now) {
        int attempt = row.getCountdownAttempts() + 1;
        if (attempt < MAX_UNAVAILABLE_ATTEMPTS) {
            throw e;
        }
        log.warn(
                "Close failed for {}: {} (attempt {}, status {})",
                row.getJiraIssueKey(),
                REASON_CLOSE_UNAVAILABLE,
                attempt,
                e.getStatus() == 0 ? "none" : e.getStatus());
        handleCloseFailure(row, state, REASON_CLOSE_UNAVAILABLE, now);
    }

    private void handleCloseFailure(SuggestionResult row, TrackerIssueState state, String reason, Instant now) {
        String issueKey = row.getJiraIssueKey();
        // Record ACTION_FAILED before handing over (BUG-456): handOver sets countdown_state = STOPPED, so recording
        // after it would lose the failure event if recording threw. The dedupe key keeps the event idempotent when the
        // next tick retries after handOver throws JiraUnavailableException (AC-018.8, edge row 105).
        TimelineEvent actionFailed = new TimelineEvent(
                TimelineEventType.ACTION_FAILED,
                now,
                ActorType.SYSTEM,
                null,
                null,
                null,
                reason,
                null,
                DEDUPE_CLOSE_FAILED_PREFIX + reason);
        recorder.record(issueKey, null, null, List.of(actionFailed));

        handover.handOver(issueKey, IssueOutcome.HANDED_TO_PERSON, CAUSE_CLOSE_FAILED);

        Set<UUID> managers = ports.projectManagers(row.getProjectId());
        notifier.actionFailed(
                notice(row, state), managers, IssueAssistReasons.text(reason), failedEventKey(row.getId(), reason));
    }

    private static String closeRefusedReason(int status) {
        return status > 0 ? REASON_CLOSE_REFUSED + "_" + status : REASON_CLOSE_REFUSED;
    }

    private static IssueNotice notice(SuggestionResult row, TrackerIssueState state) {
        String issueKey = row.getJiraIssueKey();
        String summary = row.getIssueSummary();
        String title = summary == null || summary.isBlank() ? issueKey : summary;
        return new IssueNotice(issueKey, title, projectKey(state, issueKey));
    }

    private static String projectKey(TrackerIssueState state, String issueKey) {
        // run() rejects a missing state before any failure is handled, so state is never null here.
        if (state.projectKey() != null && !state.projectKey().isBlank()) {
            return state.projectKey();
        }
        int dash = issueKey.indexOf('-');
        return dash > 0 ? issueKey.substring(0, dash) : null;
    }

    private static String failedEventKey(UUID suggestionId, String reason) {
        return "failed:" + suggestionId + ":" + reason + ":" + CAUSE_CLOSE_FAILED;
    }
}
