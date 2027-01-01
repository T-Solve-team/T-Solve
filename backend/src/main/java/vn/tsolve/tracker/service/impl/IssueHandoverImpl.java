package vn.tsolve.tracker.service.impl;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import vn.tsolve.identity.service.JiraAccountLinkLookup;
import vn.tsolve.tracker.client.TicketTrackerClient;
import vn.tsolve.tracker.dto.ActorType;
import vn.tsolve.tracker.dto.HandoverResult;
import vn.tsolve.tracker.dto.IssueNotice;
import vn.tsolve.tracker.dto.IssueOutcome;
import vn.tsolve.tracker.dto.JiraAccount;
import vn.tsolve.tracker.dto.Recommendation;
import vn.tsolve.tracker.dto.TimelineEvent;
import vn.tsolve.tracker.dto.TimelineEventType;
import vn.tsolve.tracker.dto.TrackerIssueState;
import vn.tsolve.tracker.entity.SuggestionResult;
import vn.tsolve.tracker.exception.JiraRejectedException;
import vn.tsolve.tracker.exception.JiraUnavailableException;
import vn.tsolve.tracker.repository.SuggestionResultRepository;
import vn.tsolve.tracker.service.IssueAssistNotifier;
import vn.tsolve.tracker.service.IssueAssistRecorder;
import vn.tsolve.tracker.service.IssueHandover;
import vn.tsolve.tracker.service.JiraServiceAccount;

// Not @Transactional: Jira reads and writes must run outside any database transaction (backend AGENTS §4).
@Service
public class IssueHandoverImpl implements IssueHandover {

    private static final Logger log = LoggerFactory.getLogger(IssueHandoverImpl.class);

    private static final int MAX_CAUSE_LENGTH = 80;
    private static final Pattern CAUSE_PATTERN = Pattern.compile("[A-Z_]+");

    private static final String REASON_JIRA_NOT_CONNECTED = "JIRA_NOT_CONNECTED";
    private static final String REASON_JIRA_READ_REFUSED = "JIRA_READ_REFUSED";
    static final String REASON_ASSIGNEE_NOT_IN_TSOLVE = "ASSIGNEE_NOT_IN_TSOLVE";
    private static final String REASON_RESOLVER_NOT_LINKED = "RESOLVER_NOT_LINKED";
    private static final String REASON_ASSIGNEE_REFUSED = "ASSIGNEE_REFUSED";
    private static final String REASON_NO_DEFAULT_RESOLVER = "NO_DEFAULT_RESOLVER";
    private static final String REASON_NO_RESOLVER = "NO_RESOLVER";

    private final SuggestionResultRepository suggestionResultRepository;
    private final JiraServiceAccount serviceAccount;
    private final TicketTrackerClient jira;
    private final JiraAccountLinkLookup jiraAccountLinks;
    private final IssueAssistPorts ports;
    private final IssueAssistRecorder recorder;
    private final IssueAssistNotifier notifier;
    private final ResolverRecommender recommender;
    private final Clock clock;

    @Autowired
    public IssueHandoverImpl(
            SuggestionResultRepository suggestionResultRepository,
            JiraServiceAccount serviceAccount,
            TicketTrackerClient jira,
            JiraAccountLinkLookup jiraAccountLinks,
            IssueAssistPorts ports,
            IssueAssistRecorder recorder,
            IssueAssistNotifier notifier,
            ResolverRecommender recommender) {
        this(
                suggestionResultRepository,
                serviceAccount,
                jira,
                jiraAccountLinks,
                ports,
                recorder,
                notifier,
                recommender,
                Clock.systemUTC());
    }

    IssueHandoverImpl(
            SuggestionResultRepository suggestionResultRepository,
            JiraServiceAccount serviceAccount,
            TicketTrackerClient jira,
            JiraAccountLinkLookup jiraAccountLinks,
            IssueAssistPorts ports,
            IssueAssistRecorder recorder,
            IssueAssistNotifier notifier,
            ResolverRecommender recommender,
            Clock clock) {
        this.suggestionResultRepository = suggestionResultRepository;
        this.serviceAccount = serviceAccount;
        this.jira = jira;
        this.jiraAccountLinks = jiraAccountLinks;
        this.ports = ports;
        this.recorder = recorder;
        this.notifier = notifier;
        this.recommender = recommender;
        this.clock = clock;
    }

    @Override
    public HandoverResult handOver(String issueKey, IssueOutcome outcome, String cause, String text) {
        if (issueKey == null || issueKey.isBlank()) {
            throw new IllegalArgumentException("Issue key is required");
        }
        if (cause == null || cause.isBlank()) {
            throw new IllegalArgumentException("Hand-over cause is required");
        }
        String normalizedCause = cause.trim();
        if (normalizedCause.length() > MAX_CAUSE_LENGTH
                || !CAUSE_PATTERN.matcher(normalizedCause).matches()) {
            throw new IllegalArgumentException("Hand-over cause must match [A-Z_]+ and be at most 80 characters");
        }

        SuggestionResult row = suggestionResultRepository
                .findByJiraIssueKey(issueKey)
                .orElseThrow(() -> new IllegalArgumentException("Unknown issue key: " + issueKey));
        UUID suggestionId = row.getId();
        UUID projectId = row.getProjectId();

        Optional<JiraAccount> account = serviceAccount.current();
        if (account.isEmpty()) {
            log.warn("Hand-over for {}: {}", issueKey, REASON_JIRA_NOT_CONNECTED);
            UUID fallbackResolver = ports.defaultResolver(projectId).orElse(null);
            return recordActionFailed(
                    row,
                    outcome,
                    normalizedCause,
                    fallbackResolver,
                    REASON_JIRA_NOT_CONNECTED,
                    notice(row, null),
                    text);
        }

        TrackerIssueState state;
        try {
            state = jira.issueState(account.get(), issueKey);
        } catch (JiraRejectedException e) {
            log.warn("Hand-over for {}: {} (status {})", issueKey, REASON_JIRA_READ_REFUSED, e.getStatus());
            UUID fallbackResolver = ports.defaultResolver(projectId).orElse(null);
            return recordActionFailed(
                    row, outcome, normalizedCause, fallbackResolver, REASON_JIRA_READ_REFUSED, notice(row, null), text);
        } catch (JiraUnavailableException e) {
            log.warn(
                    "Hand-over for {} deferred: Jira issue read unavailable (status {})",
                    issueKey,
                    e.getStatus() == 0 ? "nothing" : e.getStatus());
            throw e;
        }

        IssueNotice notice = notice(row, state);
        String currentAssignee = state.assigneeAccountId();
        if (currentAssignee != null && !currentAssignee.isBlank()) {
            UUID linkedResolver = jiraAccountLinks
                    .find(currentAssignee)
                    .map(link -> link.user().id())
                    .orElse(null);
            String reason = linkedResolver == null ? REASON_ASSIGNEE_NOT_IN_TSOLVE : null;
            Instant now = clock.instant();
            recorder.record(
                    issueKey,
                    outcome,
                    linkedResolver,
                    List.of(handedOverEvent(now, linkedResolver, reason, normalizedCause)));
            if (linkedResolver != null) {
                notifier.handedOver(
                        notice, Set.of(linkedResolver), text, handoverEventKey(suggestionId, normalizedCause));
            }
            return new HandoverResult(HandoverResult.Status.KEPT_ASSIGNEE, linkedResolver, reason);
        }

        // No assignee: the Resolver auto-assign chooses, before the default Resolver (AC-023.1).
        Optional<Recommendation> recommended = recommender.recommend(account.get(), row, projectKey(state, issueKey));
        if (recommended.isPresent()) {
            return autoAssign(account.get(), row, outcome, normalizedCause, recommended.get(), notice, text);
        }

        Optional<UUID> defaultResolver = ports.defaultResolver(projectId);
        if (defaultResolver.isPresent()) {
            UUID chosen = defaultResolver.get();
            Optional<String> jiraAccountId = ports.jiraAccountId(chosen).filter(id -> !id.isBlank());
            if (jiraAccountId.isEmpty()) {
                log.warn("Hand-over for {}: {}", issueKey, REASON_RESOLVER_NOT_LINKED);
                return recordActionFailed(
                        row, outcome, normalizedCause, chosen, REASON_RESOLVER_NOT_LINKED, notice, text);
            }
            try {
                jira.assign(account.get(), issueKey, jiraAccountId.get());
            } catch (JiraRejectedException e) {
                log.warn("Hand-over for {}: {} (status {})", issueKey, REASON_ASSIGNEE_REFUSED, e.getStatus());
                return recordActionFailed(row, outcome, normalizedCause, chosen, REASON_ASSIGNEE_REFUSED, notice, text);
            } catch (JiraUnavailableException e) {
                log.warn(
                        "Hand-over for {} deferred: Jira assign unavailable (status {})",
                        issueKey,
                        e.getStatus() == 0 ? "nothing" : e.getStatus());
                throw e;
            }
            Instant now = clock.instant();
            recorder.record(issueKey, outcome, chosen, List.of(handedOverEvent(now, chosen, null, normalizedCause)));
            notifier.handedOver(notice, Set.of(chosen), text, handoverEventKey(suggestionId, normalizedCause));
            return new HandoverResult(HandoverResult.Status.ASSIGNED_DEFAULT, chosen, null);
        }

        // No assignee and no default Resolver (AC-021.2, OD2).
        Instant now = clock.instant();
        recorder.record(
                issueKey,
                outcome,
                null,
                List.of(handedOverEvent(now, null, REASON_NO_DEFAULT_RESOLVER, normalizedCause)));
        Set<UUID> resolvers = ports.resolvers(projectId);
        if (resolvers != null && !resolvers.isEmpty()) {
            notifier.handedOver(
                    notice,
                    resolvers,
                    text == null
                            ? IssueAssistReasons.NO_DEFAULT_RESOLVER_TEXT
                            : text + " " + IssueAssistReasons.NO_DEFAULT_RESOLVER_TEXT + ".",
                    handoverEventKey(suggestionId, normalizedCause));
            return new HandoverResult(HandoverResult.Status.UNASSIGNED, null, REASON_NO_DEFAULT_RESOLVER);
        }
        Set<UUID> managers = ports.projectManagers(projectId);
        notifier.actionFailed(
                notice,
                managers,
                IssueAssistReasons.text(REASON_NO_RESOLVER),
                failedEventKey(suggestionId, REASON_NO_RESOLVER, normalizedCause));
        return new HandoverResult(HandoverResult.Status.UNASSIGNED, null, REASON_NO_RESOLVER);
    }

    private HandoverResult autoAssign(
            JiraAccount account,
            SuggestionResult row,
            IssueOutcome outcome,
            String cause,
            Recommendation recommended,
            IssueNotice notice,
            String text) {
        String issueKey = row.getJiraIssueKey();
        UUID chosen = recommended.resolverId();
        try {
            jira.assign(account, issueKey, recommended.jiraAccountId());
        } catch (JiraRejectedException e) {
            // AC-023.7: as AC-021.5 with the recommended Resolver.
            log.warn("Auto-assign for {}: {} (status {})", issueKey, REASON_ASSIGNEE_REFUSED, e.getStatus());
            return recordActionFailed(row, outcome, cause, chosen, REASON_ASSIGNEE_REFUSED, notice, text);
        } catch (JiraUnavailableException e) {
            log.warn(
                    "Hand-over for {} deferred: Jira assign unavailable (status {})",
                    issueKey,
                    e.getStatus() == 0 ? "nothing" : e.getStatus());
            throw e;
        }
        Instant now = clock.instant();
        TimelineEvent autoAssigned = new TimelineEvent(
                TimelineEventType.AUTO_ASSIGNED,
                now,
                ActorType.SYSTEM,
                null,
                chosen,
                null,
                recommended.reason(),
                null,
                "auto-assign:" + cause);
        recorder.record(issueKey, outcome, chosen, List.of(autoAssigned, handedOverEvent(now, chosen, null, cause)));
        notifier.handedOver(notice, Set.of(chosen), text, handoverEventKey(row.getId(), cause));
        return new HandoverResult(HandoverResult.Status.AUTO_ASSIGNED, chosen, null);
    }

    private HandoverResult recordActionFailed(
            SuggestionResult row,
            IssueOutcome outcome,
            String cause,
            UUID chosenResolver,
            String failureReason,
            IssueNotice notice,
            String text) {
        UUID suggestionId = row.getId();
        UUID projectId = row.getProjectId();
        String issueKey = row.getJiraIssueKey();
        Instant now = clock.instant();
        TimelineEvent handedOver = handedOverEvent(now, chosenResolver, null, cause);
        TimelineEvent actionFailed = new TimelineEvent(
                TimelineEventType.ACTION_FAILED,
                now,
                ActorType.SYSTEM,
                null,
                null,
                null,
                failureReason,
                null,
                "handover-failed:" + cause);
        recorder.record(issueKey, outcome, chosenResolver, List.of(handedOver, actionFailed));
        if (chosenResolver != null) {
            notifier.handedOver(notice, Set.of(chosenResolver), text, handoverEventKey(suggestionId, cause));
        }
        Set<UUID> managers = ports.projectManagers(projectId);
        notifier.actionFailed(
                notice,
                managers,
                IssueAssistReasons.text(failureReason),
                failedEventKey(suggestionId, failureReason, cause));
        return new HandoverResult(HandoverResult.Status.ACTION_FAILED, chosenResolver, failureReason);
    }

    private static TimelineEvent handedOverEvent(Instant at, UUID resolverId, String reason, String cause) {
        return new TimelineEvent(
                TimelineEventType.HANDED_OVER,
                at,
                ActorType.SYSTEM,
                null,
                resolverId,
                null,
                reason,
                null,
                "handover:" + cause);
    }

    private static IssueNotice notice(SuggestionResult row, TrackerIssueState state) {
        String issueKey = row.getJiraIssueKey();
        String summary = row.getIssueSummary();
        String title = summary == null || summary.isBlank() ? issueKey : summary;
        return new IssueNotice(issueKey, title, projectKey(state, issueKey));
    }

    private static String projectKey(TrackerIssueState state, String issueKey) {
        if (state != null && state.projectKey() != null && !state.projectKey().isBlank()) {
            return state.projectKey();
        }
        int dash = issueKey.indexOf('-');
        return dash > 0 ? issueKey.substring(0, dash) : null;
    }

    private static String handoverEventKey(UUID suggestionId, String cause) {
        return "handover:" + suggestionId + ":" + cause;
    }

    private static String failedEventKey(UUID suggestionId, String reason, String cause) {
        return "failed:" + suggestionId + ":" + reason + ":" + cause;
    }
}
