package vn.tsolve.tracker.service.impl;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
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

    private static final String REASON_RESOLVER_NOT_LINKED = "RESOLVER_NOT_LINKED";
    private static final String REASON_ASSIGNEE_REFUSED = "ASSIGNEE_REFUSED";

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
