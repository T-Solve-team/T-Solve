package vn.tsolve.tracker.service.impl;

import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import vn.tsolve.identity.service.JiraAccountLinkLookup;
import vn.tsolve.tracker.client.TicketTrackerClient;
import vn.tsolve.tracker.dto.ActorType;
import vn.tsolve.tracker.dto.IssueOutcome;
import vn.tsolve.tracker.dto.JiraAccount;
import vn.tsolve.tracker.dto.TimelineEvent;
import vn.tsolve.tracker.dto.TimelineEventType;
import vn.tsolve.tracker.dto.TrackerAssigneeChange;
import vn.tsolve.tracker.dto.TrackerCommentMeta;
import vn.tsolve.tracker.dto.TrackerIssueState;
import vn.tsolve.tracker.entity.SuggestionResult;
import vn.tsolve.tracker.repository.SuggestionResultRepository;
import vn.tsolve.tracker.service.IssueAssistRecorder;
import vn.tsolve.tracker.service.IssueHandover;

/**
 * Evaluates TR5 stop conditions before each countdown step (AC-018.4, AC-018.5, OD5, OD6) in order: not open,
 * Reporter comment, assignee changed by a person, Resolver comment, urgent priority.
 *
 * <p>Not {@code @Transactional}: outbound Jira reads and hand-over calls run outside database transactions (backend
 * AGENTS §4); the stop update and timeline write run in one short transaction via {@link CountdownTransactions}.
 */
@Component
class CountdownStopCheck {

    private static final Logger log = LoggerFactory.getLogger(CountdownStopCheck.class);

    private static final String STATUS_CATEGORY_DONE = "done";
    private static final String CAUSE_REPORTER_COMMENTED = "REPORTER_COMMENTED";
    private static final String REASON_ISSUE_NOT_OPEN = "ISSUE_NOT_OPEN";
    private static final String REASON_RESOLVER_ASSIGNED = "RESOLVER_ASSIGNED";
    private static final String REASON_RESOLVER_COMMENTED = "RESOLVER_COMMENTED";
    private static final String REASON_PRIORITY_URGENT = "PRIORITY_URGENT";
    private static final String DEDUPE_STOPPED_PREFIX = "countdown-stopped:";

    private final TicketTrackerClient jira;
    private final JiraAccountLinkLookup jiraAccountLinks;
    private final IssueAssistPorts ports;
    private final IssueHandover handover;
    private final IssueAssistRecorder recorder;
    private final SuggestionResultRepository suggestionResultRepository;
    private final CountdownTransactions transactions;

    CountdownStopCheck(
            TicketTrackerClient jira,
            JiraAccountLinkLookup jiraAccountLinks,
            IssueAssistPorts ports,
            IssueHandover handover,
            IssueAssistRecorder recorder,
            SuggestionResultRepository suggestionResultRepository,
            CountdownTransactions transactions) {
        this.jira = jira;
        this.jiraAccountLinks = jiraAccountLinks;
        this.ports = ports;
        this.handover = handover;
        this.recorder = recorder;
        this.suggestionResultRepository = suggestionResultRepository;
        this.transactions = transactions;
    }

    /**
     * Checks TR5 stop conditions using the Issue state already read for this step. Returns {@code true} when the
     * countdown has been stopped (or handed over) and the step must not proceed.
     */
    boolean check(SuggestionResult row, TrackerIssueState state, JiraAccount account, Instant now) {
        if (row == null) {
            throw new IllegalArgumentException("Suggestion result row is required");
        }
        if (state == null) {
            throw new IllegalArgumentException("Issue state is required");
        }
        if (account == null) {
            throw new IllegalArgumentException("Jira account is required");
        }
        if (now == null) {
            throw new IllegalArgumentException("Check time is required");
        }

        if (STATUS_CATEGORY_DONE.equalsIgnoreCase(state.statusCategoryKey())) {
            stopCountdown(row, REASON_ISSUE_NOT_OPEN, now);
            return true;
        }

        String issueKey = row.getJiraIssueKey();
        Instant since = sinceTime(row, now);
        List<TrackerCommentMeta> commentsAfter = commentsAfter(account, issueKey, since);

        if (handedOverForReporterComment(issueKey, state, commentsAfter)) {
            return true;
        }

        if (assignedByPerson(account, issueKey, since)) {
            stopCountdown(row, REASON_RESOLVER_ASSIGNED, now);
            return true;
        }

        if (hasResolverComment(commentsAfter, row.getProjectId())) {
            stopCountdown(row, REASON_RESOLVER_COMMENTED, now);
            return true;
        }

        if (isUrgentPriority(state.priorityName())) {
            stopCountdown(row, REASON_PRIORITY_URGENT, now);
            return true;
        }

        return false;
    }

    /**
     * The check of a Project with automatic closing off, where no countdown runs: only the Reporter's own comment
     * matters (AC-018.3, AC-018.4). Returns {@code true} when the Issue needs no further look.
     */
    boolean checkReporterComment(SuggestionResult row, TrackerIssueState state, JiraAccount account, Instant now) {
        String issueKey = row.getJiraIssueKey();
        if (STATUS_CATEGORY_DONE.equalsIgnoreCase(state.statusCategoryKey())) {
            // No countdown was running, so there is nothing to tell on the timeline.
            suggestionResultRepository.stopRunningCountdown(row.getId());
            return true;
        }
        return handedOverForReporterComment(issueKey, state, commentsAfter(account, issueKey, sinceTime(row, now)));
    }

    private boolean handedOverForReporterComment(
            String issueKey, TrackerIssueState state, List<TrackerCommentMeta> commentsAfter) {
        String reporterAccountId = state.reporterAccountId();
        if (reporterAccountId == null
                || reporterAccountId.isBlank()
                || !hasCommentBy(commentsAfter, reporterAccountId)) {
            return false;
        }
        // Hand over first; IssueAssistRecorder sets countdown_state = STOPPED when HANDED_TO_PERSON is recorded
        // (AC-018.4, edge row 105). If handOver throws JiraUnavailableException, nothing is recorded and a later
        // tick retries.
        handover.handOver(issueKey, IssueOutcome.HANDED_TO_PERSON, CAUSE_REPORTER_COMMENTED);
        log.info("Stopped countdown via hand-over for {}: {}", issueKey, CAUSE_REPORTER_COMMENTED);
        return true;
    }

    private List<TrackerCommentMeta> commentsAfter(JiraAccount account, String issueKey, Instant since) {
        List<TrackerCommentMeta> comments = jira.commentAuthorsSince(account, issueKey, since);
        if (comments == null || comments.isEmpty()) {
            return List.of();
        }
        return comments.stream()
                .filter(c -> c != null && c.created() != null && c.created().isAfter(since))
                .toList();
    }

    private boolean assignedByPerson(JiraAccount account, String issueKey, Instant since) {
        List<TrackerAssigneeChange> changes = jira.assigneeChangesSince(account, issueKey, since);
        if (changes == null || changes.isEmpty()) {
            return false;
        }
        List<TrackerAssigneeChange> changesAfter = changes.stream()
                .filter(c -> c != null
                        && c.created() != null
                        && c.created().isAfter(since)
                        && c.authorAccountId() != null
                        && !c.authorAccountId().isBlank())
                .toList();
        if (changesAfter.isEmpty()) {
            return false;
        }
        String selfAccountId = jira.selfAccountId(account);
        for (TrackerAssigneeChange change : changesAfter) {
            if (!change.authorAccountId().equals(selfAccountId)) {
                return true;
            }
        }
        return false;
    }

    private boolean hasResolverComment(List<TrackerCommentMeta> commentsAfter, UUID projectId) {
        Set<String> authorIds = new LinkedHashSet<>();
        for (TrackerCommentMeta comment : commentsAfter) {
            if (comment.authorAccountId() != null && !comment.authorAccountId().isBlank()) {
                authorIds.add(comment.authorAccountId());
            }
        }
        if (authorIds.isEmpty()) {
            return false;
        }
        Set<UUID> resolvers = ports.resolvers(projectId);
        if (resolvers == null || resolvers.isEmpty()) {
            return false;
        }
        Map<String, UUID> linkedAccounts = jiraAccountLinks.linkedAccountIds(authorIds);
        if (linkedAccounts == null || linkedAccounts.isEmpty()) {
            return false;
        }
        for (UUID accountId : linkedAccounts.values()) {
            if (accountId != null && resolvers.contains(accountId)) {
                return true;
            }
        }
        return false;
    }

    private void stopCountdown(SuggestionResult row, String reason, Instant now) {
        String issueKey = row.getJiraIssueKey();
        TimelineEvent event = new TimelineEvent(
                TimelineEventType.COUNTDOWN_STOPPED,
                now,
                ActorType.SYSTEM,
                null,
                null,
                null,
                reason,
                null,
                DEDUPE_STOPPED_PREFIX + reason);
        transactions.run(() -> {
            if (suggestionResultRepository.stopRunningCountdown(row.getId()) > 0) {
                recorder.record(issueKey, null, null, List.of(event));
                log.info("Stopped countdown for {}: {}", issueKey, reason);
            }
        });
    }

    /**
     * Reads from the Automatic comment itself: a resumed pause moves {@code countdown_from} later, and an answer or a
     * person's assignment made during the pause must still count.
     */
    private static Instant sinceTime(SuggestionResult row, Instant now) {
        if (row.getCommentedAt() != null) {
            return row.getCommentedAt();
        }
        if (row.getCountdownFrom() != null) {
            return row.getCountdownFrom();
        }
        return now;
    }

    private static boolean hasCommentBy(List<TrackerCommentMeta> comments, String accountId) {
        for (TrackerCommentMeta comment : comments) {
            if (accountId.equals(comment.authorAccountId())) {
                return true;
            }
        }
        return false;
    }

    private static boolean isUrgentPriority(String priorityName) {
        if (priorityName == null) {
            return false;
        }
        String trimmed = priorityName.trim();
        return "high".equalsIgnoreCase(trimmed) || "highest".equalsIgnoreCase(trimmed);
    }
}
