package vn.tsolve.tracker.service.impl;

import java.time.Clock;
import java.time.Duration;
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
import vn.tsolve.tracker.client.TicketTrackerClient;
import vn.tsolve.tracker.dto.ActorType;
import vn.tsolve.tracker.dto.IssueNotice;
import vn.tsolve.tracker.dto.JiraAccount;
import vn.tsolve.tracker.dto.TimelineEvent;
import vn.tsolve.tracker.dto.TimelineEventType;
import vn.tsolve.tracker.entity.SuggestionResult;
import vn.tsolve.tracker.exception.IssueAssistActionException;
import vn.tsolve.tracker.exception.IssueAssistActionException.Failure;
import vn.tsolve.tracker.exception.JiraRejectedException;
import vn.tsolve.tracker.exception.JiraUnavailableException;
import vn.tsolve.tracker.repository.SuggestionResultRepository;
import vn.tsolve.tracker.service.IssueAssistActions;
import vn.tsolve.tracker.service.IssueAssistNotifier;
import vn.tsolve.tracker.service.IssueAssistRecorder;
import vn.tsolve.tracker.service.JiraServiceAccount;

// Not @Transactional: Jira writes must run outside any database transaction (backend AGENTS §4).
@Service
public class IssueAssistActionsImpl implements IssueAssistActions {

    private static final Logger log = LoggerFactory.getLogger(IssueAssistActionsImpl.class);

    private static final int MAX_ISSUE_KEY_LENGTH = 50;
    private static final Pattern ISSUE_KEY_PATTERN = Pattern.compile("^[A-Z][A-Z0-9_]+-[0-9]+$");
    private static final String DUPLICATE_LINK_TYPE = "Duplicate";
    private static final String DUPLICATE_DISMISSED = "DISMISSED";
    /** Longer than the Jira calls of one decision, the Automatic comment included, take with their timeouts. */
    private static final Duration DUPLICATE_CLAIM = Duration.ofMinutes(5);

    private static final String DEDUPE_DUPLICATE_LINKED = "duplicate-linked";
    private static final String DEDUPE_DUPLICATE_DISMISSED = "duplicate-dismissed";
    private static final String REASON_POSSIBLE_DUPLICATE = "POSSIBLE_DUPLICATE";
    private static final String REASON_RESOLVER_NOT_LINKED = "RESOLVER_NOT_LINKED";
    private static final String REASON_ASSIGNEE_REFUSED = "ASSIGNEE_REFUSED";
    private static final String REASON_JIRA_NOT_CONNECTED = "JIRA_NOT_CONNECTED";
    private static final String REASON_DUPLICATE_LINK_TYPE_MISSING = "DUPLICATE_LINK_TYPE_MISSING";
    private static final String REASON_JIRA_REFUSED = "JIRA_REFUSED";
    private static final String REASON_JIRA_UNAVAILABLE = "JIRA_UNAVAILABLE";

    private final SuggestionResultRepository suggestionResultRepository;
    private final JiraServiceAccount serviceAccount;
    private final TicketTrackerClient jira;
    private final IssueAssistPorts ports;
    private final IssueAssistRecorder recorder;
    private final IssueAssistNotifier notifier;
    private final Clock clock;

    @Autowired
    public IssueAssistActionsImpl(
            SuggestionResultRepository suggestionResultRepository,
            JiraServiceAccount serviceAccount,
            TicketTrackerClient jira,
            IssueAssistPorts ports,
            IssueAssistRecorder recorder,
            IssueAssistNotifier notifier) {
        this(suggestionResultRepository, serviceAccount, jira, ports, recorder, notifier, Clock.systemUTC());
    }

    IssueAssistActionsImpl(
            SuggestionResultRepository suggestionResultRepository,
            JiraServiceAccount serviceAccount,
            TicketTrackerClient jira,
            IssueAssistPorts ports,
            IssueAssistRecorder recorder,
            IssueAssistNotifier notifier,
            Clock clock) {
        this.suggestionResultRepository = suggestionResultRepository;
        this.serviceAccount = serviceAccount;
        this.jira = jira;
        this.ports = ports;
        this.recorder = recorder;
        this.notifier = notifier;
        this.clock = clock;
    }

    @Override
    public void reassign(String issueKey, UUID actorAccountId, UUID resolverAccountId) {
        if (issueKey == null || issueKey.isBlank()) {
            throw new IllegalArgumentException("Issue key is required");
        }
        if (actorAccountId == null) {
            throw new IllegalArgumentException("Actor account id is required");
        }
        if (resolverAccountId == null) {
            throw new IllegalArgumentException("Resolver account id is required");
        }

        SuggestionResult row = suggestionResultRepository
                .findByJiraIssueKey(issueKey)
                .orElseThrow(() -> new IssueAssistActionException(Failure.NOT_FOUND, issueKey));
        UUID projectId = row.getProjectId();

        Set<UUID> managers = ports.projectManagers(projectId);
        if (managers == null || !managers.contains(actorAccountId)) {
            log.warn("Reassign refused for {}: caller is not a Project Manager of project {}", issueKey, projectId);
            throw new IssueAssistActionException(Failure.REFUSED, issueKey);
        }
        Set<UUID> resolvers = ports.resolvers(projectId);
        if (resolvers == null || !resolvers.contains(resolverAccountId)) {
            log.warn("Reassign refused for {}: target is not a Resolver of project {}", issueKey, projectId);
            throw new IssueAssistActionException(Failure.REFUSED, issueKey);
        }

        Optional<JiraAccount> account = serviceAccount.current();
        if (account.isEmpty()) {
            log.warn("Reassign unavailable for {}: JIRA_NOT_CONNECTED", issueKey);
            throw new IssueAssistActionException(Failure.JIRA_UNAVAILABLE, issueKey);
        }

        UUID previousResolverId = row.getResolverId();
        Optional<String> jiraAccountId = ports.jiraAccountId(resolverAccountId).filter(id -> !id.isBlank());
        if (jiraAccountId.isEmpty()) {
            log.warn("Reassign for {}: {}", issueKey, REASON_RESOLVER_NOT_LINKED);
            recordReassignActionFailed(
                    row, actorAccountId, resolverAccountId, previousResolverId, managers, REASON_RESOLVER_NOT_LINKED);
            return;
        }

        try {
            jira.assign(account.get(), issueKey, jiraAccountId.get());
        } catch (JiraRejectedException e) {
            log.warn("Reassign for {}: {} (status {})", issueKey, REASON_ASSIGNEE_REFUSED, e.getStatus());
            recordReassignActionFailed(
                    row, actorAccountId, resolverAccountId, previousResolverId, managers, REASON_ASSIGNEE_REFUSED);
            return;
        } catch (JiraUnavailableException e) {
            log.warn(
                    "Reassign unavailable for {}: Jira assign unavailable (status {})",
                    issueKey,
                    e.getStatus() == 0 ? "none" : e.getStatus());
            throw new IssueAssistActionException(Failure.JIRA_UNAVAILABLE, issueKey);
        }

        Instant now = clock.instant();
        TimelineEvent reassigned = reassignedEvent(now, actorAccountId, resolverAccountId, previousResolverId);
        recorder.record(issueKey, null, resolverAccountId, List.of(reassigned));
    }

    @Override
    public void confirmDuplicate(String issueKey, String duplicateOfKey) {
        requireValidIssueKey(issueKey, "Issue key");
        requireValidIssueKey(duplicateOfKey, "Duplicate issue key");
        if (issueKey.equals(duplicateOfKey)) {
            throw new IllegalArgumentException("Duplicate issue key must differ from issue key");
        }

        SuggestionResult row = suggestionResultRepository
                .findByJiraIssueKey(issueKey)
                .orElseThrow(() -> new IssueAssistActionException(Failure.NOT_FOUND, issueKey));
        Instant claimedAt = clock.instant();
        if (row.getDuplicateDecision() != null
                || suggestionResultRepository.claimDuplicateDecision(
                                row.getId(), claimedAt, claimedAt.plus(DUPLICATE_CLAIM))
                        == 0) {
            throw new IssueAssistActionException(Failure.ALREADY_DECIDED, issueKey);
        }
        try {
            linkDuplicate(issueKey, duplicateOfKey);
        } finally {
            releaseDuplicateClaim(row, issueKey);
        }
    }

    private void linkDuplicate(String issueKey, String duplicateOfKey) {
        Optional<JiraAccount> account = serviceAccount.current();
        if (account.isEmpty()) {
            log.warn("Confirm duplicate unavailable for {}: {}", issueKey, REASON_JIRA_NOT_CONNECTED);
            recordDuplicateActionFailed(issueKey, REASON_JIRA_NOT_CONNECTED);
            throw new IssueAssistActionException(Failure.JIRA_UNAVAILABLE, issueKey);
        }

        Optional<String> linkType;
        try {
            linkType = jira.issueLinkType(account.get(), DUPLICATE_LINK_TYPE);
        } catch (JiraRejectedException e) {
            String reason = jiraRefusedReason(e.getStatus());
            log.warn("Confirm duplicate failed for {}: {} (status {})", issueKey, reason, e.getStatus());
            recordDuplicateActionFailed(issueKey, reason);
            throw new IssueAssistActionException(Failure.JIRA_REFUSED, issueKey);
        } catch (JiraUnavailableException e) {
            log.warn(
                    "Confirm duplicate unavailable for {}: {} (status {})",
                    issueKey,
                    REASON_JIRA_UNAVAILABLE,
                    e.getStatus() == 0 ? "none" : e.getStatus());
            recordDuplicateActionFailed(issueKey, REASON_JIRA_UNAVAILABLE);
            throw new IssueAssistActionException(Failure.JIRA_UNAVAILABLE, issueKey);
        }
        if (linkType.isEmpty()) {
            log.warn("Confirm duplicate failed for {}: {}", issueKey, REASON_DUPLICATE_LINK_TYPE_MISSING);
            recordDuplicateActionFailed(issueKey, REASON_DUPLICATE_LINK_TYPE_MISSING);
            throw new IssueAssistActionException(Failure.LINK_TYPE_MISSING, issueKey);
        }

        try {
            jira.linkIssues(account.get(), linkType.get(), issueKey, duplicateOfKey);
        } catch (JiraRejectedException e) {
            String reason = jiraRefusedReason(e.getStatus());
            log.warn("Confirm duplicate failed for {}: {} (status {})", issueKey, reason, e.getStatus());
            recordDuplicateActionFailed(issueKey, reason);
            throw new IssueAssistActionException(Failure.JIRA_REFUSED, issueKey);
        } catch (JiraUnavailableException e) {
            log.warn(
                    "Confirm duplicate unavailable for {}: {} (status {})",
                    issueKey,
                    REASON_JIRA_UNAVAILABLE,
                    e.getStatus() == 0 ? "none" : e.getStatus());
            recordDuplicateActionFailed(issueKey, REASON_JIRA_UNAVAILABLE);
            throw new IssueAssistActionException(Failure.JIRA_UNAVAILABLE, issueKey);
        }

        recordDuplicateLinked(issueKey);
    }

    private void recordDuplicateLinked(String issueKey) {
        Instant now = clock.instant();
        TimelineEvent linked = new TimelineEvent(
                TimelineEventType.DUPLICATE_LINKED,
                now,
                ActorType.SYSTEM,
                null,
                null,
                null,
                null,
                null,
                DEDUPE_DUPLICATE_LINKED);
        recorder.record(issueKey, null, null, List.of(linked));
    }

    @Override
    public void dismissDuplicate(String issueKey) {
        requireValidIssueKey(issueKey, "Issue key");

        SuggestionResult row = suggestionResultRepository
                .findByJiraIssueKey(issueKey)
                .orElseThrow(() -> new IssueAssistActionException(Failure.NOT_FOUND, issueKey));
        Instant claimedAt = clock.instant();
        if (suggestionResultRepository.claimDuplicateDismissal(row.getId(), claimedAt, claimedAt.plus(DUPLICATE_CLAIM))
                == 0) {
            throw new IssueAssistActionException(Failure.ALREADY_DECIDED, issueKey);
        }
        try {
            dismissAndComment(row, issueKey);
        } finally {
            releaseDuplicateClaim(row, issueKey);
        }
    }

    private void dismissAndComment(SuggestionResult row, String issueKey) {
        if (!DUPLICATE_DISMISSED.equals(row.getDuplicateDecision())) {
            if (isLinkedInJira(issueKey, row.getDuplicateIssueKey())) {
                recordDuplicateLinked(issueKey);
                throw new IssueAssistActionException(Failure.ALREADY_DECIDED, issueKey);
            }
            Instant now = clock.instant();
            TimelineEvent dismissed = new TimelineEvent(
                    TimelineEventType.DUPLICATE_DISMISSED,
                    now,
                    ActorType.SYSTEM,
                    null,
                    null,
                    null,
                    null,
                    null,
                    DEDUPE_DUPLICATE_DISMISSED);
            recorder.record(issueKey, null, null, List.of(dismissed));
        }

        if (!isEligibleForAutomaticComment(row)) {
            return;
        }

        try {
            ports.postAutomaticComment(row.getId(), issueKey);
        } catch (JiraRejectedException e) {
            String reason = jiraRefusedReason(e.getStatus());
            log.warn("Dismiss duplicate comment failed for {}: {} (status {})", issueKey, reason, e.getStatus());
            recordDuplicateActionFailed(issueKey, reason);
            throw new IssueAssistActionException(Failure.JIRA_REFUSED, issueKey);
        } catch (JiraUnavailableException e) {
            log.warn(
                    "Dismiss duplicate automatic comment unavailable for {}: {} (status {})",
                    issueKey,
                    REASON_JIRA_UNAVAILABLE,
                    e.getStatus() == 0 ? "none" : e.getStatus());
            recordDuplicateActionFailed(issueKey, REASON_JIRA_UNAVAILABLE);
            throw new IssueAssistActionException(Failure.JIRA_UNAVAILABLE, issueKey);
        }
    }

    /**
     * A confirmation whose Jira answer was lost leaves the link in Jira and no decision here (BUG-587). When Jira
     * cannot tell, the dismissal goes on: this check must never block it.
     */
    private boolean isLinkedInJira(String issueKey, String duplicateOfKey) {
        if (duplicateOfKey == null) {
            return false;
        }
        String reason;
        int status;
        try {
            Optional<JiraAccount> account = serviceAccount.current();
            if (account.isPresent()) {
                return jira.hasIssueLink(account.get(), DUPLICATE_LINK_TYPE, issueKey, duplicateOfKey);
            }
            reason = REASON_JIRA_NOT_CONNECTED;
            status = 0;
        } catch (JiraRejectedException e) {
            reason = jiraRefusedReason(e.getStatus());
            status = e.getStatus();
        } catch (JiraUnavailableException e) {
            reason = REASON_JIRA_UNAVAILABLE;
            status = e.getStatus();
        }
        log.warn(
                "Dismiss duplicate without checking the Jira links of {}: {} (status {})",
                issueKey,
                reason,
                status == 0 ? "none" : status);
        return false;
    }

    private void releaseDuplicateClaim(SuggestionResult row, String issueKey) {
        try {
            suggestionResultRepository.releaseDuplicateClaim(row.getId());
        } catch (RuntimeException e) {
            // The claim runs out by itself; the caller must still get the result of the decision.
            log.warn(
                    "Failed to release the duplicate claim of {} ({})",
                    issueKey,
                    e.getClass().getSimpleName());
        }
    }

    private static boolean isEligibleForAutomaticComment(SuggestionResult row) {
        if (row.hasComment()) {
            return false;
        }
        if (!REASON_POSSIBLE_DUPLICATE.equals(row.getComplexReason())) {
            return false;
        }
        String suggestion = row.getSuggestedSolution();
        return suggestion != null && !suggestion.isBlank();
    }

    private void recordDuplicateActionFailed(String issueKey, String reason) {
        Instant now = clock.instant();
        TimelineEvent actionFailed = new TimelineEvent(
                TimelineEventType.ACTION_FAILED, now, ActorType.SYSTEM, null, null, null, reason, null, null);
        try {
            recorder.record(issueKey, null, null, List.of(actionFailed));
        } catch (RuntimeException e) {
            log.warn(
                    "Failed to record {} for {} ({})",
                    reason,
                    issueKey,
                    e.getClass().getSimpleName());
        }
    }

    private static void requireValidIssueKey(String key, String label) {
        if (key == null
                || key.length() > MAX_ISSUE_KEY_LENGTH
                || !ISSUE_KEY_PATTERN.matcher(key).matches()) {
            throw new IllegalArgumentException(label + " is invalid");
        }
    }

    private static String jiraRefusedReason(int status) {
        return status > 0 ? REASON_JIRA_REFUSED + "_" + status : REASON_JIRA_REFUSED;
    }

    private void recordReassignActionFailed(
            SuggestionResult row,
            UUID actorAccountId,
            UUID resolverAccountId,
            UUID previousResolverId,
            Set<UUID> managers,
            String failureReason) {
        String issueKey = row.getJiraIssueKey();
        Instant now = clock.instant();
        TimelineEvent reassigned = reassignedEvent(now, actorAccountId, resolverAccountId, previousResolverId);
        TimelineEvent actionFailed = new TimelineEvent(
                TimelineEventType.ACTION_FAILED, now, ActorType.SYSTEM, null, null, null, failureReason, null, null);
        recorder.record(issueKey, null, resolverAccountId, List.of(reassigned, actionFailed));
        notifier.actionFailed(notice(row), managers, IssueAssistReasons.text(failureReason), null);
    }

    private static TimelineEvent reassignedEvent(
            Instant at, UUID actorAccountId, UUID resolverAccountId, UUID previousResolverId) {
        return new TimelineEvent(
                TimelineEventType.REASSIGNED,
                at,
                ActorType.ACCOUNT,
                actorAccountId,
                resolverAccountId,
                previousResolverId,
                null,
                null,
                null);
    }

    private static IssueNotice notice(SuggestionResult row) {
        String issueKey = row.getJiraIssueKey();
        String summary = row.getIssueSummary();
        String title = summary == null || summary.isBlank() ? issueKey : summary;
        int dash = issueKey.indexOf('-');
        String projectKey = dash > 0 ? issueKey.substring(0, dash) : null;
        return new IssueNotice(issueKey, title, projectKey);
    }
}
