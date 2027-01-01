package vn.tsolve.tracker.service.impl;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import vn.tsolve.tracker.client.TicketTrackerClient;
import vn.tsolve.tracker.dto.ActorType;
import vn.tsolve.tracker.dto.AnswerKind;
import vn.tsolve.tracker.dto.DoneTransition;
import vn.tsolve.tracker.dto.HandoverResult;
import vn.tsolve.tracker.dto.IssueAnswerPreview;
import vn.tsolve.tracker.dto.IssueAnswerView;
import vn.tsolve.tracker.dto.IssueNotice;
import vn.tsolve.tracker.dto.IssueOutcome;
import vn.tsolve.tracker.dto.JiraAccount;
import vn.tsolve.tracker.dto.TimelineEvent;
import vn.tsolve.tracker.dto.TimelineEventType;
import vn.tsolve.tracker.dto.TrackerIssueState;
import vn.tsolve.tracker.entity.IssueAnswerToken;
import vn.tsolve.tracker.entity.IssueAssistEvent;
import vn.tsolve.tracker.entity.SuggestionResult;
import vn.tsolve.tracker.event.IssueClosedEvent;
import vn.tsolve.tracker.exception.IssueAnswerException;
import vn.tsolve.tracker.exception.JiraRejectedException;
import vn.tsolve.tracker.exception.JiraUnavailableException;
import vn.tsolve.tracker.repository.IssueAssistEventRepository;
import vn.tsolve.tracker.repository.SuggestionResultRepository;
import vn.tsolve.tracker.service.IssueAnswerService;
import vn.tsolve.tracker.service.IssueAssistNotifier;
import vn.tsolve.tracker.service.IssueAssistRecorder;
import vn.tsolve.tracker.service.IssueHandover;
import vn.tsolve.tracker.service.JiraServiceAccount;

/**
 * The Reporter's answer from the panel or answer page. Jira first, then one short transaction, then the action:
 *
 * <ol>
 *   <li>the token by its hash (unknown or malformed → 404; another Workspace's token is not in this tenant database);
 *   <li>used or expired, or the Issue no longer waiting → the earlier answer, nothing recorded (AC-017.4);
 *   <li>the Issue's Jira status: Done → both tokens expired, nothing recorded (TR3); Jira unreadable → 503;
 *   <li>invalidate both tokens, store the answer and the ANSWERED event in one transaction (one winner across
 *       the panel and the links, edge rows 34 and 109);
 *   <li>Solved → the closing transition, SOLVED_AUTOMATICALLY, CLOSED, "issue closed" (AC-017.1), or, when T-Solve
 *       may not close it, still solved: a person closes it and the Project Managers are told (AC-017.6); Not solved → hand-over (AC-017.2). Jira unavailable
 *       here → the follow-up job retries, the Reporter is still thanked (edge row 112).
 * </ol>
 *
 * <p>Logs carry the issue key, the token kind and the outcome, never a token (AC-017.5).
 */
@Service
public class IssueAnswerServiceImpl implements IssueAnswerService {

    static final String DEDUPE_ANSWERED = "answered";
    static final String DEDUPE_CLOSED = "closed";
    static final String CAUSE_NOT_SOLVED = "REPORTER_NOT_SOLVED";
    static final String CAUSE_CLOSE_FAILED = "SOLVED_CLOSE_FAILED";
    static final String REASON_SOLVED_PREFIX = "SOLVED_";
    static final String REASON_CLOSE_REFUSED = "SOLVED_CLOSE_REFUSED";
    static final String REASON_NOT_CONNECTED = "JIRA_NOT_CONNECTED";
    static final String REASON_REPORTER_REASON = "REPORTER_REASON";
    static final String REASON_COMMENT_PREFIX = "Reporter's reason (via T-Solve):";
    static final String DEDUPE_REASON = "reporter-reason";
    static final int MAX_REASON_LENGTH = 500;
    private static final String MSG_REQUIRED = "MSG01";
    private static final String MSG_TOO_LONG = "MSG02";
    private static final String PROJECT_TYPE_SERVICE_DESK = "service_desk";
    private static final String DONE_CATEGORY = "done";
    private static final boolean INTERNAL_COMMENT = false;

    private static final Logger log = LoggerFactory.getLogger(IssueAnswerServiceImpl.class);

    private final AnswerTokens tokens;
    private final SuggestionResultRepository repository;
    private final JiraServiceAccount serviceAccount;
    private final TicketTrackerClient jira;
    private final IssueHandover handover;
    private final IssueAssistRecorder recorder;
    private final IssueAssistNotifier notifier;
    private final IssueAssistPorts ports;
    private final CountdownTransactions transactions;
    private final ApplicationEventPublisher events;
    private final AnswerFollowUpQueue followUps;
    private final IssueAssistEventRepository eventRepository;
    private final Clock clock = Clock.systemUTC();

    IssueAnswerServiceImpl(
            AnswerTokens tokens,
            SuggestionResultRepository repository,
            JiraServiceAccount serviceAccount,
            TicketTrackerClient jira,
            IssueHandover handover,
            IssueAssistRecorder recorder,
            IssueAssistNotifier notifier,
            IssueAssistPorts ports,
            CountdownTransactions transactions,
            ApplicationEventPublisher events,
            AnswerFollowUpQueue followUps,
            IssueAssistEventRepository eventRepository) {
        this.tokens = tokens;
        this.repository = repository;
        this.serviceAccount = serviceAccount;
        this.jira = jira;
        this.handover = handover;
        this.recorder = recorder;
        this.notifier = notifier;
        this.ports = ports;
        this.transactions = transactions;
        this.events = events;
        this.followUps = followUps;
        this.eventRepository = eventRepository;
    }

    @Override
    public boolean canAnswerFromPanel(String issueKey, String accountId) {
        try {
            return repository
                            .findByJiraIssueKey(issueKey)
                            .filter(SuggestionResult::hasComment)
                            .filter(row -> row.getReporterAnswer() == null)
                            .isPresent()
                    && isReporter(issueState(issueKey), accountId);
        } catch (RuntimeException e) {
            // A failed optional lookup must not prevent the rest of the Issue Panel from loading.
            log.warn(
                    "Reporter question unavailable for {}: {}",
                    issueKey,
                    e.getClass().getSimpleName());
            return false;
        }
    }

    @Override
    public void answerFromPanel(String issueKey, String accountId, AnswerKind answer) {
        TrackerIssueState state = issueState(issueKey);
        if (!isReporter(state, accountId)) {
            throw IssueAnswerException.notReporter();
        }
        SuggestionResult row = repository
                .findByJiraIssueKey(issueKey)
                .filter(SuggestionResult::hasSuggestion)
                .filter(result -> result.getReporterAnswer() == null)
                .orElseThrow(IssueAnswerException::conflict);
        if (!record(row, answer, Optional.empty(), state)) {
            throw IssueAnswerException.conflict();
        }
    }

    private static boolean isReporter(TrackerIssueState state, String accountId) {
        return accountId != null && !accountId.isBlank() && accountId.equals(state.reporterAccountId());
    }

    @Override
    public IssueAnswerPreview preview(String rawToken) {
        IssueAnswerToken token = tokens.find(rawToken).orElseThrow(IssueAnswerException::notFound);
        SuggestionResult row = repository.findById(token.getSuggestionId()).orElseThrow(IssueAnswerException::notFound);
        if (canStillAnswer(row, token)) {
            return new IssueAnswerPreview(row.getJiraIssueKey(), row.getIssueSummary(), token.getKind(), true, false);
        }
        IssueAnswerView earlier = earlier(row, token);
        return new IssueAnswerPreview(
                earlier.issueKey(), earlier.summary(), earlier.answer(), false, earlier.reasonAllowed());
    }

    private static boolean canStillAnswer(SuggestionResult row, IssueAnswerToken token) {
        return token.isUnused() && row.getOutcome() == IssueOutcome.WAITING_FOR_REPORTER;
    }

    @Override
    public IssueAnswerView answer(String rawToken) {
        IssueAnswerToken token = tokens.find(rawToken).orElseThrow(IssueAnswerException::notFound);
        SuggestionResult row = repository.findById(token.getSuggestionId()).orElseThrow(IssueAnswerException::notFound);
        String issueKey = row.getJiraIssueKey();
        if (!canStillAnswer(row, token)) {
            log.info("Answer link opened again for {} ({})", issueKey, token.getKind());
            return earlier(row, token);
        }
        if (!record(row, token.getKind(), Optional.of(token), issueState(issueKey))) {
            return earlier(repository.findById(row.getId()).orElse(row), token);
        }
        return new IssueAnswerView(
                issueKey,
                row.getIssueSummary(),
                token.getKind(),
                true,
                token.getKind() == AnswerKind.NOT_SOLVED,
                isClosed(row.getId()));
    }

    // Read again: the close stored its time, or left the Issue to a person or to the follow-up (AC-017.3).
    private boolean isClosed(UUID suggestionId) {
        return repository
                .findById(suggestionId)
                .filter(stored -> stored.getClosedAt() != null)
                .isPresent();
    }

    private TrackerIssueState issueState(String issueKey) {
        JiraAccount account = serviceAccount.current().orElseThrow(IssueAnswerException::unavailable);
        try {
            return jira.issueState(account, issueKey);
        } catch (JiraUnavailableException | JiraRejectedException e) {
            log.warn(
                    "Answer not recorded for {}: Jira read failed ({})",
                    issueKey,
                    e.getClass().getSimpleName());
            throw IssueAnswerException.unavailable();
        }
    }

    private boolean record(
            SuggestionResult row, AnswerKind answer, Optional<IssueAnswerToken> token, TrackerIssueState state) {
        String issueKey = row.getJiraIssueKey();
        Instant now = clock.instant();
        if (DONE_CATEGORY.equalsIgnoreCase(state.statusCategoryKey())) {
            tokens.expireAll(row.getId(), now);
            log.info("Answer not recorded for {}: the Issue is closed in Jira", issueKey);
            return false;
        }
        if (!claim(row, answer, token, now)) {
            return false;
        }
        log.info("Answer recorded for {}: {}", issueKey, answer);
        try {
            finish(row.getId());
        } catch (JiraUnavailableException e) {
            log.warn("Answer of {} recorded, Jira unavailable: follow-up queued", issueKey);
            followUps.enqueue(row.getId(), issueKey);
        }
        return true;
    }

    @Override
    public void finish(UUID suggestionId) {
        Optional<SuggestionResult> found = repository.findById(suggestionId);
        if (found.isEmpty()) {
            return;
        }
        SuggestionResult row = found.get();
        if (row.getReasonAt() != null) {
            postReason(row);
        }
        Optional<AnswerKind> answer = AnswerKind.fromStoredAnswer(row.getReporterAnswer());
        if (row.getOutcome() != IssueOutcome.WAITING_FOR_REPORTER || answer.isEmpty()) {
            return;
        }
        if (answer.get() == AnswerKind.NOT_SOLVED) {
            handover.handOver(row.getJiraIssueKey(), IssueOutcome.HANDED_TO_PERSON, CAUSE_NOT_SOLVED);
            return;
        }
        close(row);
    }

    @Override
    public void reason(String rawToken, String text) {
        IssueAnswerToken token = tokens.find(rawToken).orElseThrow(IssueAnswerException::notFound);
        if (token.getKind() != AnswerKind.NOT_SOLVED || token.getUsedAt() == null) {
            throw IssueAnswerException.conflict();
        }
        SuggestionResult row = repository.findById(token.getSuggestionId()).orElseThrow(IssueAnswerException::notFound);
        if (row.getReasonAt() != null) {
            throw IssueAnswerException.conflict();
        }
        String line = oneLine(text);
        String issueKey = row.getJiraIssueKey();
        Instant now = clock.instant();
        TimelineEvent reason = new TimelineEvent(
                TimelineEventType.ANSWERED,
                now,
                ActorType.REPORTER,
                null,
                null,
                null,
                REASON_REPORTER_REASON,
                line,
                DEDUPE_REASON);
        transactions.run(() -> {
            if (repository.markReasonGiven(row.getId(), now) == 0) {
                throw IssueAnswerException.conflict();
            }
            recorder.record(issueKey, null, null, List.of(reason));
        });
        log.info("Reporter's reason stored for {}", issueKey);
        try {
            postReason(row, line);
        } catch (JiraUnavailableException e) {
            log.warn("Reporter's reason of {} stored, Jira unavailable: follow-up queued", issueKey);
            followUps.enqueue(row.getId(), issueKey);
        } catch (JiraRejectedException e) {
            log.warn("Reporter's reason of {} not posted: Jira answered {}", issueKey, e.getStatus());
        }
    }

    // The reason stored on the timeline, posted once: a comment with the prefix is never posted again.
    private void postReason(SuggestionResult row) {
        events(row.getId()).stream()
                .filter(event -> REASON_REPORTER_REASON.equals(event.getReason()))
                .findFirst()
                .ifPresent(event -> postReason(row, event.getText()));
    }

    private void postReason(SuggestionResult row, String line) {
        String issueKey = row.getJiraIssueKey();
        Optional<JiraAccount> account = serviceAccount.current();
        if (account.isEmpty()) {
            log.warn("Reporter's reason of {} not posted: no Jira service account", issueKey);
            return;
        }
        if (jira.findComment(account.get(), issueKey, REASON_COMMENT_PREFIX).isPresent()) {
            return;
        }
        boolean customerVisible = PROJECT_TYPE_SERVICE_DESK.equalsIgnoreCase(
                jira.issueState(account.get(), issueKey).projectTypeKey());
        jira.addComment(account.get(), issueKey, List.of(REASON_COMMENT_PREFIX + " \"" + line + "\""), customerVisible);
        log.info("Reporter's reason posted on {}", issueKey);
    }

    private List<IssueAssistEvent> events(UUID suggestionId) {
        return eventRepository.findBySuggestionIdOrderByOccurredAtAscIdAsc(suggestionId);
    }

    // AC-017.3: one line of at most 500 characters; kept as plain text (never markup) on the timeline and in Jira.
    static String oneLine(String text) {
        String line = text == null ? "" : text.strip().replaceAll("\\s*\\R\\s*", " ");
        if (line.isEmpty()) {
            throw IssueAnswerException.invalidReason(MSG_REQUIRED);
        }
        if (line.length() > MAX_REASON_LENGTH) {
            throw IssueAnswerException.invalidReason(MSG_TOO_LONG);
        }
        return line;
    }

    // Only a link marks a token used (granting permission to send a reason). The panel expires both.
    private boolean claim(SuggestionResult row, AnswerKind answer, Optional<IssueAnswerToken> token, Instant now) {
        AtomicBoolean claimed = new AtomicBoolean();
        TimelineEvent answered = new TimelineEvent(
                TimelineEventType.ANSWERED,
                now,
                ActorType.REPORTER,
                null,
                null,
                null,
                answer.name(),
                null,
                DEDUPE_ANSWERED);
        transactions.run(() -> {
            if (repository.lockForAnswer(row.getId()).isEmpty()) {
                return;
            }
            if (token.isPresent() && !tokens.claim(token.get(), now)) {
                return;
            }
            if (repository.recordAnswer(row.getId(), answer.storedAnswer(), now) == 0) {
                return;
            }
            if (token.isEmpty()) {
                tokens.expireAll(row.getId(), now);
            }
            recorder.record(row.getJiraIssueKey(), null, null, List.of(answered));
            claimed.set(true);
        });
        return claimed.get();
    }

    private void close(SuggestionResult row) {
        String issueKey = row.getJiraIssueKey();
        Optional<JiraAccount> account = serviceAccount.current();
        if (account.isEmpty()) {
            closeFailed(row, REASON_NOT_CONNECTED);
            return;
        }
        try {
            DoneTransition closing = jira.doneTransition(account.get(), issueKey);
            if (closing.isPresent()) {
                jira.transition(account.get(), issueKey, closing.id());
            } else if (!DONE_CATEGORY.equalsIgnoreCase(
                    jira.issueState(account.get(), issueKey).statusCategoryKey())) {
                closeFailed(row, REASON_SOLVED_PREFIX + closing.problem().name());
                return;
            }
            // No closing transition and already Done: a countdown step closed it in Jira while the answer came in.
        } catch (JiraRejectedException e) {
            log.warn("Close after Solved failed for {}: Jira answered {}", issueKey, e.getStatus());
            closeFailed(row, REASON_CLOSE_REFUSED);
            return;
        }
        Instant now = clock.instant();
        TimelineEvent closed = new TimelineEvent(
                TimelineEventType.CLOSED, now, ActorType.SYSTEM, null, null, null, null, null, DEDUPE_CLOSED);
        transactions.run(() -> {
            if (repository.markSolvedAutomatically(row.getId(), now) == 0) {
                return;
            }
            recorder.record(issueKey, null, null, List.of(closed));
            events.publishEvent(
                    new IssueClosedEvent(issueKey, IssueOutcome.SOLVED_AUTOMATICALLY, row.getBestTicketId()));
            log.info("Closed after the Reporter's Solved: {}", issueKey);
        });
    }

    // AC-017.6: the Issue counts as solved but stays open: a person closes it, and the Project Managers are told why.
    // Without a close time, movedIntoDone finishes it later (AC-017.10).
    private void closeFailed(SuggestionResult row, String reason) {
        String issueKey = row.getJiraIssueKey();
        Instant now = clock.instant();
        TimelineEvent failed = new TimelineEvent(
                TimelineEventType.ACTION_FAILED,
                now,
                ActorType.SYSTEM,
                null,
                null,
                null,
                reason,
                null,
                "solved-close-failed:" + reason);
        recorder.record(issueKey, null, null, List.of(failed));
        String note = IssueAssistReasons.closingNote(reason);
        HandoverResult handedOver =
                handover.handOver(issueKey, IssueOutcome.SOLVED_AUTOMATICALLY, CAUSE_CLOSE_FAILED, note);
        if (IssueHandoverImpl.REASON_ASSIGNEE_NOT_IN_TSOLVE.equals(handedOver.reason())) {
            postClosingNote(issueKey, note);
        }
        Set<UUID> managers = ports.projectManagers(row.getProjectId());
        notifier.actionFailed(
                notice(row),
                managers,
                IssueAssistReasons.text(reason),
                "failed:" + row.getId() + ":" + reason + ":" + CAUSE_CLOSE_FAILED);
    }

    // AC-017.9: T-Solve cannot notify an assignee without an account, so it tells them on the Issue, once and only if
    // Jira takes the comment: the hand-over is stored and must not run again.
    private void postClosingNote(String issueKey, String note) {
        try {
            serviceAccount
                    .current()
                    .ifPresent(account ->
                            jira.addComment(account, issueKey, List.of("T-Solve: " + note), INTERNAL_COMMENT));
        } catch (JiraRejectedException | JiraUnavailableException e) {
            log.warn("Closing note not posted on {}: {}", issueKey, e.getClass().getSimpleName());
        }
    }

    private static IssueAnswerView earlier(SuggestionResult row, IssueAnswerToken token) {
        AnswerKind answer = AnswerKind.fromStoredAnswer(row.getReporterAnswer()).orElse(null);
        boolean reasonAllowed = answer == AnswerKind.NOT_SOLVED
                && token.getKind() == AnswerKind.NOT_SOLVED
                && token.getUsedAt() != null
                && row.getReasonAt() == null;
        return new IssueAnswerView(row.getJiraIssueKey(), row.getIssueSummary(), answer, false, reasonAllowed, false);
    }

    private static IssueNotice notice(SuggestionResult row) {
        String issueKey = row.getJiraIssueKey();
        String summary = row.getIssueSummary();
        // A stored issue key always has the project key before its dash.
        return new IssueNotice(
                issueKey,
                summary == null || summary.isBlank() ? issueKey : summary,
                issueKey.substring(0, issueKey.indexOf('-')));
    }
}
