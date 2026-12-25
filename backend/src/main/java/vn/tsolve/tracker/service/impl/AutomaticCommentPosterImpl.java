package vn.tsolve.tracker.service.impl;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import vn.tsolve.tracker.client.TicketTrackerClient;
import vn.tsolve.tracker.dto.ActorType;
import vn.tsolve.tracker.dto.IssueOutcome;
import vn.tsolve.tracker.dto.JiraAccount;
import vn.tsolve.tracker.dto.TimelineEvent;
import vn.tsolve.tracker.dto.TimelineEventType;
import vn.tsolve.tracker.dto.TrackerIssueState;
import vn.tsolve.tracker.entity.SuggestionResult;
import vn.tsolve.tracker.repository.SuggestionResultRepository;
import vn.tsolve.tracker.service.AutomaticCommentPoster;
import vn.tsolve.tracker.service.IssueAssistRecorder;
import vn.tsolve.tracker.service.JiraServiceAccount;

/**
 * Posts the Automatic comment of a Simple issue (STORY-016), at most once per Issue (TR2):
 *
 * <ol>
 *   <li>a row that already has its comment id → nothing (AC-012.4);
 *   <li>a row with a Ticket source of Solution scope PROJECT → nothing (triage AC-005.15, BUG-527);
 *   <li>{@code tsolve.assist} says {@code commented} → the comment found by its prefix is adopted, nothing else is
 *       stored (AC-016.3, AC-012.5); a read failure throws so the job retries (AC-016.5);
 *   <li>a comment with the prefix posted by an earlier run whose property write failed → adopted (edge row 118);
 *   <li>the Issue is already Done in Jira → no comment, NO_SUGGESTION if it has no outcome yet (AC-016.7, BUG-637);
 *   <li>otherwise two answer tokens are issued and the comment with their links is posted, customer-visible on a
 *       service project (AC-016.1, AC-016.4);
 *   <li>{@code commented} is merged into {@code tsolve.assist} (a write failure throws, AC-016.5);
 *   <li>the comment id is stored with outcome WAITING_FOR_REPORTER and the timeline event COMMENTED, which starts the
 *       countdown (AC-016.6).
 * </ol>
 *
 * <p>Not {@code @Transactional}: Jira calls run outside database transactions (backend AGENTS §4).
 */
@Service
public class AutomaticCommentPosterImpl implements AutomaticCommentPoster {

    static final String DEDUPE_COMMENTED = "commented";
    private static final String PROJECT_TYPE_SERVICE_DESK = "service_desk";
    private static final String STATUS_CATEGORY_DONE = "done";

    private static final Logger log = LoggerFactory.getLogger(AutomaticCommentPosterImpl.class);

    private final SuggestionResultRepository repository;
    private final JiraServiceAccount serviceAccount;
    private final TicketTrackerClient jira;
    private final AssistIssueProperty assistProperty;
    private final AnswerTokens answerTokens;
    private final AnswerLinkBuilder links;
    private final IssueAssistRecorder recorder;
    private final CountdownTransactions transactions;
    private final Clock clock = Clock.systemUTC();

    AutomaticCommentPosterImpl(
            SuggestionResultRepository repository,
            JiraServiceAccount serviceAccount,
            TicketTrackerClient jira,
            AssistIssueProperty assistProperty,
            AnswerTokens answerTokens,
            AnswerLinkBuilder links,
            IssueAssistRecorder recorder,
            CountdownTransactions transactions) {
        this.repository = repository;
        this.serviceAccount = serviceAccount;
        this.jira = jira;
        this.assistProperty = assistProperty;
        this.answerTokens = answerTokens;
        this.links = links;
        this.recorder = recorder;
        this.transactions = transactions;
    }

    @Override
    public void post(UUID suggestionId) {
        Optional<SuggestionResult> found = repository.findById(suggestionId);
        if (found.isEmpty()) {
            return;
        }
        SuggestionResult row = found.get();
        String issueKey = row.getJiraIssueKey();
        if (row.hasComment()) {
            log.info("Automatic comment already recorded: {}", issueKey);
            return;
        }
        if (!row.hasSuggestion()) {
            log.info("Automatic comment not posted for {}: no suggestion", issueKey);
            return;
        }
        if (repository.hasProjectScopeSource(suggestionId)) {
            // Triage AC-005.15: text built from a Solution restricted to its Project is never posted (BUG-527).
            log.info("Automatic comment not posted for {}: a source is restricted to its Project", issueKey);
            return;
        }
        Optional<JiraAccount> account = serviceAccount.current();
        if (account.isEmpty()) {
            log.warn("Automatic comment not posted for {}: no Jira service account", issueKey);
            return;
        }
        AssistIssueProperty.State property = assistProperty.read(account.get(), issueKey);
        Optional<String> earlier = jira.findComment(account.get(), issueKey, Msg80.PREFIX);
        if (property.commented()) {
            // A restored database or a lost id: adopt the comment, record nothing new (AC-016.3).
            earlier.ifPresent(id -> repository.markCommented(suggestionId, id, clock.instant()));
            log.info("Automatic comment already posted on {}, adopted: {}", issueKey, earlier.isPresent());
            return;
        }
        TrackerIssueState state = earlier.isPresent() ? null : jira.issueState(account.get(), issueKey);
        if (state != null && STATUS_CATEGORY_DONE.equalsIgnoreCase(state.statusCategoryKey())) {
            // A dismissed duplicate keeps its outcome.
            if (row.getOutcome() == null) {
                recorder.record(issueKey, IssueOutcome.NO_SUGGESTION, null, List.of());
            }
            log.info("Automatic comment not posted for {}: the issue is Done", issueKey);
            return;
        }
        String commentId = earlier.orElseGet(() -> postComment(account.get(), row, state));
        Instant commentedAt = clock.instant();
        assistProperty.writeCommented(account.get(), issueKey, property.raw(), commentedAt);
        TimelineEvent commented = new TimelineEvent(
                TimelineEventType.COMMENTED,
                commentedAt,
                ActorType.SYSTEM,
                null,
                null,
                null,
                null,
                null,
                DEDUPE_COMMENTED);
        transactions.run(() -> {
            if (repository.markCommented(suggestionId, commentId, commentedAt) > 0) {
                recorder.record(issueKey, IssueOutcome.WAITING_FOR_REPORTER, null, List.of(commented));
            }
        });
        log.info("Automatic comment posted: {}", issueKey);
    }

    private String postComment(JiraAccount account, SuggestionResult row, TrackerIssueState state) {
        String issueKey = row.getJiraIssueKey();
        boolean customerVisible = PROJECT_TYPE_SERVICE_DESK.equalsIgnoreCase(state.projectTypeKey());
        AnswerTokens.Issued tokens = answerTokens.issue(row.getId());
        return jira.addLinkedComment(
                account,
                issueKey,
                AutomaticCommentText.paragraphs(
                        row.getSuggestedSolution(), links.link(tokens.solved()), links.link(tokens.notSolved())),
                customerVisible);
    }
}
