package vn.tsolve.tracker.service.impl;

import java.time.Duration;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import vn.tsolve.tracker.client.TicketTrackerClient;
import vn.tsolve.tracker.dto.ActorType;
import vn.tsolve.tracker.dto.AnswerKind;
import vn.tsolve.tracker.dto.IssueOutcome;
import vn.tsolve.tracker.dto.JiraAccount;
import vn.tsolve.tracker.dto.TimelineEvent;
import vn.tsolve.tracker.dto.TimelineEventType;
import vn.tsolve.tracker.entity.SuggestionResult;
import vn.tsolve.tracker.event.IssueClosedEvent;
import vn.tsolve.tracker.event.IssueReopenedEvent;
import vn.tsolve.tracker.exception.JiraRejectedException;
import vn.tsolve.tracker.exception.JiraUnavailableException;
import vn.tsolve.tracker.repository.IssueAssistEventRepository;
import vn.tsolve.tracker.repository.SuggestionResultRepository;
import vn.tsolve.tracker.service.IssueAssistRecorder;
import vn.tsolve.tracker.service.IssueHandover;
import vn.tsolve.tracker.service.IssueStatusChanges;
import vn.tsolve.tracker.service.JiraServiceAccount;

/**
 * Reopen in Jira (TR6, STORY-019) and token expiry on Done (TR3). Reopening is Jira's business: T-Solve makes no
 * transition, it records the reopen, hands the Issue to a Resolver and publishes {@link IssueReopenedEvent}.
 */
@Service
public class IssueStatusChangesImpl implements IssueStatusChanges {

    static final String CAUSE_REOPENED = "REOPENED_IN_JIRA";
    private static final Set<IssueOutcome> CLOSED_BY_TSOLVE =
            EnumSet.of(IssueOutcome.SOLVED_AUTOMATICALLY, IssueOutcome.CLOSED_NO_RESPONSE);

    private static final Logger log = LoggerFactory.getLogger(IssueStatusChangesImpl.class);

    private final SuggestionResultRepository repository;
    private final AnswerTokens tokens;
    private final IssueHandover handover;
    private final IssueAssistRecorder recorder;
    private final CountdownTransactions transactions;
    private final ApplicationEventPublisher events;
    private final AnswerFollowUpQueue followUps;
    private final IssueAssistEventRepository eventRepository;
    private final JiraServiceAccount serviceAccount;
    private final TicketTrackerClient jira;
    private final Duration reopenWindow;

    IssueStatusChangesImpl(
            SuggestionResultRepository repository,
            AnswerTokens tokens,
            IssueHandover handover,
            IssueAssistRecorder recorder,
            CountdownTransactions transactions,
            ApplicationEventPublisher events,
            AnswerFollowUpQueue followUps,
            IssueAssistEventRepository eventRepository,
            JiraServiceAccount serviceAccount,
            TicketTrackerClient jira,
            @Value("${tsolve.tracker.reopen-days:7}") int reopenDays) {
        if (reopenDays < 0) {
            throw new IllegalStateException("TRACKER_REOPEN_DAYS must be 0 or more");
        }
        this.repository = repository;
        this.tokens = tokens;
        this.handover = handover;
        this.recorder = recorder;
        this.transactions = transactions;
        this.events = events;
        this.followUps = followUps;
        this.eventRepository = eventRepository;
        this.serviceAccount = serviceAccount;
        this.jira = jira;
        this.reopenWindow = Duration.ofDays(reopenDays);
    }

    @Override
    public void movedIntoDone(String issueKey, Instant at) {
        try {
            repository.findByJiraIssueKey(issueKey).ifPresent(row -> {
                int expired = tokens.expireAll(row.getId(), at);
                log.info("{} moved into Done: {} answer links expired", issueKey, expired);
            });
        } catch (RuntimeException e) {
            log.warn(
                    "Answer links not expired for {}: {}",
                    issueKey,
                    e.getClass().getSimpleName());
        }
        try {
            transactions.run(
                    () -> events.publishEvent(new IssueClosedEvent(issueKey, IssueOutcome.CLOSED_IN_JIRA, null)));
        } catch (RuntimeException e) {
            log.warn(
                    "Issue closed event not published for {}: {}",
                    issueKey,
                    e.getClass().getSimpleName());
        }
    }

    @Override
    public void movedOutOfDone(String issueKey, Instant at) {
        SuggestionResult row = null;
        try {
            Optional<SuggestionResult> found = repository.findByJiraIssueKey(issueKey);
            if (found.isEmpty() || !reopenedInTime(found.get(), at)) {
                try {
                    transactions.run(() -> events.publishEvent(new IssueReopenedEvent(issueKey, false)));
                } catch (RuntimeException e) {
                    log.warn(
                            "Issue reopened event not published for {}: {}",
                            issueKey,
                            e.getClass().getSimpleName());
                }
                return;
            }
            row = found.get();
            TimelineEvent reopened = new TimelineEvent(
                    TimelineEventType.REOPENED, at, ActorType.SYSTEM, null, null, null, null, null, reopenKey(row));
            recorder.record(issueKey, null, null, List.of(reopened));
            log.info("Reopen in Jira recorded: {}", issueKey);
            finishReopen(row.getId());
        } catch (JiraUnavailableException e) {
            log.warn("Reopen of {} recorded, Jira unavailable: follow-up queued", issueKey);
            followUps.enqueue(row.getId(), issueKey);
        } catch (RuntimeException e) {
            log.warn("Reopen not recorded for {}: {}", issueKey, e.getClass().getSimpleName());
        }
    }

    /**
     * Hands a reopened Issue to a Resolver with the outcome REOPENED and publishes the event, once: an Issue whose
     * outcome is already REOPENED, or that has no recorded REOPENED event, is left alone. Called again by the
     * follow-up job when Jira was unavailable (edge row 125); throws {@code JiraUnavailableException} for a retry.
     * Reads Jira before hand-over, outside a transaction; if the Issue is Done again, publishes closed after
     * reopened in the same transaction so triage ends closed.
     */
    void finishReopen(UUID suggestionId) {
        Optional<SuggestionResult> found = repository.findById(suggestionId);
        if (found.isEmpty() || !CLOSED_BY_TSOLVE.contains(found.get().getOutcome())) {
            return;
        }
        SuggestionResult row = found.get();
        String issueKey = row.getJiraIssueKey();
        String reopenKey = reopenKey(row);
        boolean recorded = eventRepository.findBySuggestionIdOrderByOccurredAtAscIdAsc(suggestionId).stream()
                .anyMatch(event -> reopenKey.equals(event.getDedupeKey()));
        if (!recorded) {
            return;
        }
        boolean doneInJira = isDoneInJira(issueKey);
        handover.handOver(issueKey, IssueOutcome.REOPENED, CAUSE_REOPENED);
        boolean wrongSuggestion =
                AnswerKind.fromStoredAnswer(row.getReporterAnswer()).orElse(null) == AnswerKind.SOLVED;
        // In a transaction, so after-commit listeners in triage run (AC-019.3).
        transactions.run(() -> {
            events.publishEvent(new IssueReopenedEvent(issueKey, wrongSuggestion));
            // BUG-556: a late reopen must leave triage closed when Jira is Done again.
            if (doneInJira) {
                events.publishEvent(new IssueClosedEvent(issueKey, IssueOutcome.CLOSED_IN_JIRA, null));
            }
        });
        log.info("Reopened {} handed over (wrong suggestion: {})", issueKey, wrongSuggestion);
    }

    private boolean isDoneInJira(String issueKey) {
        Optional<JiraAccount> account = serviceAccount.current();
        if (account.isEmpty()) {
            return false;
        }
        try {
            return "done"
                    .equalsIgnoreCase(jira.issueState(account.get(), issueKey).statusCategoryKey());
        } catch (JiraRejectedException e) {
            log.warn("Reopen status read refused for {}: status {}", issueKey, e.getStatus());
            return false;
        }
    }

    // AC-019.2, AC-019.6: closed by T-Solve (which always sets closed_at), not already REOPENED, and moved out of
    // Done within Z calendar days.
    private boolean reopenedInTime(SuggestionResult row, Instant at) {
        return CLOSED_BY_TSOLVE.contains(row.getOutcome())
                && Duration.between(row.getClosedAt(), at).compareTo(reopenWindow) <= 0;
    }

    // One reopen per close: a second close and reopen gets a new key (edge row 123).
    private static String reopenKey(SuggestionResult row) {
        return "reopened:" + row.getClosedAt();
    }
}
