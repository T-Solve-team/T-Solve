package vn.tsolve.tracker.service.impl;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import vn.tsolve.common.audit.AuditAction;
import vn.tsolve.common.audit.AuditService;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.project.dto.OwnProject;
import vn.tsolve.project.service.ProjectPeople;
import vn.tsolve.tracker.client.TicketTrackerClient;
import vn.tsolve.tracker.dto.ChangedMyTicketStatus;
import vn.tsolve.tracker.dto.JiraAccount;
import vn.tsolve.tracker.dto.MyTicketFilters;
import vn.tsolve.tracker.dto.MyTicketStatus;
import vn.tsolve.tracker.dto.MyTicketTransition;
import vn.tsolve.tracker.dto.MyTicketsResponse;
import vn.tsolve.tracker.dto.MyTicketsResponse.MyTicket;
import vn.tsolve.tracker.dto.OwnStatusChange;
import vn.tsolve.tracker.dto.TrackerAssignedIssues;
import vn.tsolve.tracker.dto.TrackerIssueStatus;
import vn.tsolve.tracker.dto.TrackerTransition;
import vn.tsolve.tracker.exception.JiraRejectedException;
import vn.tsolve.tracker.exception.JiraUnavailableException;
import vn.tsolve.tracker.exception.MyTicketsException;
import vn.tsolve.tracker.exception.MyTicketsException.Failure;
import vn.tsolve.tracker.service.JiraServiceAccount;
import vn.tsolve.tracker.service.MyTicketsService;
import vn.tsolve.tracker.service.OwnOpenDrafts;
import vn.tsolve.tracker.service.OwnStatusChangeListener;
import vn.tsolve.tracker.service.ResolverJiraAccounts;

/**
 * Jira holds every status; nothing is stored here (AC-024.14). The T-Solve Jira App may change any issue, so the
 * assignee is checked against Jira right before each change (AC-024.7).
 */
@Service
public class MyTicketsServiceImpl implements MyTicketsService {

    private static final Logger log = LoggerFactory.getLogger(MyTicketsServiceImpl.class);
    private static final String DONE = "done";

    private final ProjectPeople people;
    private final ResolverJiraAccounts jiraAccounts;
    private final JiraServiceAccount serviceAccount;
    private final TicketTrackerClient jira;
    private final AuditService audit;
    private final CountdownTransactions transactions;
    private final OwnStatusChangeListener listener;
    private final OwnOpenDrafts drafts;

    public MyTicketsServiceImpl(
            ProjectPeople people,
            ResolverJiraAccounts jiraAccounts,
            JiraServiceAccount serviceAccount,
            TicketTrackerClient jira,
            AuditService audit,
            CountdownTransactions transactions,
            OwnStatusChangeListener listener,
            OwnOpenDrafts drafts) {
        this.people = people;
        this.jiraAccounts = jiraAccounts;
        this.serviceAccount = serviceAccount;
        this.jira = jira;
        this.audit = audit;
        this.transactions = transactions;
        this.listener = listener;
        this.drafts = drafts;
    }

    @Override
    public MyTicketsResponse list(
            TSolveUser user, boolean includeDone, UUID projectId, List<String> statusIds, String pageToken) {
        Optional<String> accountId = jiraAccounts.jiraAccountId(user.id());
        if (accountId.isEmpty()) {
            return new MyTicketsResponse(false, null, List.of());
        }
        Map<String, UUID> projects = ownProjects(user);
        if (projects.isEmpty()) {
            return new MyTicketsResponse(true, null, List.of());
        }
        if (projectId != null) {
            String key = projects.entrySet().stream()
                    .filter(entry -> projectId.equals(entry.getValue()))
                    .map(Map.Entry::getKey)
                    .findFirst()
                    .orElseThrow(() -> new MyTicketsException(Failure.NOT_OWN_PROJECT, null));
            projects = Map.of(key, projectId);
        }
        Map<String, UUID> selectedProjects = projects;
        JiraAccount account = account(null);
        TrackerAssignedIssues found = read(
                null,
                () -> jira.assignedIssues(
                        account, accountId.get(), selectedProjects.keySet(), includeDone, statusIds, pageToken));
        // An issue moved to another Jira project meanwhile is not one of an own Project.
        List<TrackerAssignedIssues.Issue> ownIssues = found.issues().stream()
                .filter(issue -> selectedProjects.containsKey(issue.projectKey()))
                .toList();
        Set<String> draftKeys = ownIssues.stream().anyMatch(issue -> DONE.equals(issue.statusCategory()))
                ? openDraftKeys(user.id())
                : Set.of();
        List<MyTicket> issues = ownIssues.stream()
                .map(issue -> new MyTicket(
                        issue.key(),
                        account.siteUrl() + "/browse/" + issue.key(),
                        issue.summary(),
                        selectedProjects.get(issue.projectKey()),
                        issue.projectName(),
                        issue.priority(),
                        new MyTicketStatus(issue.statusName(), issue.statusCategory()),
                        issue.updatedAt(),
                        DONE.equals(issue.statusCategory()) && draftKeys.contains(issue.key())))
                .toList();
        return new MyTicketsResponse(true, found.nextPageToken(), issues);
    }

    @Override
    public MyTicketFilters filters(TSolveUser user) {
        if (jiraAccounts.jiraAccountId(user.id()).isEmpty()) {
            return new MyTicketFilters(List.of());
        }
        List<OwnProject> projects = people.ownProjects(user.id());
        if (projects.isEmpty()) {
            return new MyTicketFilters(List.of());
        }
        JiraAccount account = account(null);
        return new MyTicketFilters(projects.stream()
                .map(project -> new MyTicketFilters.Project(
                        project.projectId(),
                        project.jiraProjectKey(),
                        filterStatuses(account, project.jiraProjectKey())))
                .toList());
    }

    private List<MyTicketFilters.Status> filterStatuses(JiraAccount account, String projectKey) {
        try {
            Map<String, MyTicketFilters.Status> statuses = new LinkedHashMap<>();
            jira.projectStatuses(account, projectKey)
                    .forEach(status ->
                            statuses.putIfAbsent(status.id(), new MyTicketFilters.Status(status.id(), status.name())));
            return List.copyOf(statuses.values());
        } catch (JiraUnavailableException e) {
            log.warn(
                    "My Tickets: statuses not read for {}: {} {}",
                    projectKey,
                    e.getStatus(),
                    e.getClass().getSimpleName());
        } catch (JiraRejectedException e) {
            log.warn(
                    "My Tickets: statuses not read for {}: {} {}",
                    projectKey,
                    e.getStatus(),
                    e.getClass().getSimpleName());
        }
        return List.of();
    }

    @Override
    public List<MyTicketTransition> transitions(TSolveUser user, String issueKey) {
        OwnIssue own = ownIssue(user, issueKey);
        return read(issueKey, () -> jira.transitions(own.account(), issueKey)).stream()
                .map(transition -> new MyTicketTransition(transition.id(), target(transition), transition.blocked()))
                .toList();
    }

    @Override
    public ChangedMyTicketStatus changeStatus(TSolveUser user, String issueKey, String transitionId) {
        OwnIssue own = ownIssue(user, issueKey);
        TrackerTransition selected = read(issueKey, () -> jira.transitions(own.account(), issueKey)).stream()
                .filter(transition -> transition.id().equals(transitionId))
                .findFirst()
                .orElseThrow(() -> new MyTicketsException(Failure.REFUSED, issueKey));
        if (selected.blocked()) {
            throw new MyTicketsException(Failure.NEEDS_INPUT, issueKey);
        }
        make(own.account(), issueKey, transitionId);
        MyTicketStatus now = statusAfter(own.account(), issueKey, target(selected));
        recordChange(user, own, issueKey, now);
        tellListener(own, issueKey, now);
        boolean hasOpenDraft =
                DONE.equals(now.category()) && openDraftKeys(user.id()).contains(issueKey);
        return new ChangedMyTicketStatus(now, hasOpenDraft);
    }

    private Set<String> openDraftKeys(UUID userId) {
        try {
            return drafts.issueKeys(userId);
        } catch (RuntimeException e) {
            log.warn("My Tickets: open Drafts not read: {}", e.getClass().getSimpleName());
            return Set.of();
        }
    }

    private record OwnIssue(UUID projectId, JiraAccount account, TrackerIssueStatus before) {}

    private Map<String, UUID> ownProjects(TSolveUser user) {
        return people.ownProjects(user.id()).stream()
                .collect(Collectors.toMap(OwnProject::jiraProjectKey, OwnProject::projectId));
    }

    private OwnIssue ownIssue(TSolveUser user, String issueKey) {
        String projectKey = issueKey.substring(0, issueKey.lastIndexOf('-'));
        Map<String, UUID> projects = ownProjects(user);
        UUID projectId = projects.get(projectKey);
        if (projectId == null) {
            throw new MyTicketsException(Failure.NOT_OWN_PROJECT, issueKey);
        }
        String accountId = jiraAccounts
                .jiraAccountId(user.id())
                .orElseThrow(() -> new MyTicketsException(Failure.NOT_ASSIGNEE, issueKey));
        JiraAccount account = account(issueKey);
        TrackerIssueStatus issue = read(issueKey, () -> jira.issueStatus(account, issueKey));
        if (!issueKey.equals(issue.key()) || !projectKey.equals(issue.projectKey())) {
            Failure failure = projects.containsKey(issue.projectKey()) ? Failure.REFUSED : Failure.NOT_OWN_PROJECT;
            throw new MyTicketsException(failure, issueKey);
        }
        if (!accountId.equals(issue.assigneeAccountId())) {
            throw new MyTicketsException(Failure.NOT_ASSIGNEE, issueKey);
        }
        return new OwnIssue(projectId, account, issue);
    }

    private JiraAccount account(String issueKey) {
        return serviceAccount.current().orElseThrow(() -> new MyTicketsException(Failure.UNAVAILABLE, issueKey));
    }

    private <T> T read(String issueKey, Supplier<T> request) {
        try {
            return request.get();
        } catch (JiraUnavailableException e) {
            log.warn("My Tickets: Jira unavailable for {}: {}", issueKey, e.getStatus());
            throw new MyTicketsException(Failure.UNAVAILABLE, issueKey);
        } catch (JiraRejectedException e) {
            log.warn("My Tickets: Jira refused {}: {}", issueKey, e.getStatus());
            throw new MyTicketsException(Failure.UNAVAILABLE, issueKey);
        }
    }

    // Sent once: after a timeout Jira may have made the move, and the next read of the list tells (AC-024.10).
    private void make(JiraAccount account, String issueKey, String transitionId) {
        try {
            jira.transition(account, issueKey, transitionId);
        } catch (JiraUnavailableException e) {
            log.warn("My Tickets: Jira unavailable for {}: {}", issueKey, e.getStatus());
            throw new MyTicketsException(Failure.UNAVAILABLE, issueKey);
        } catch (JiraRejectedException e) {
            log.warn("My Tickets: Jira refused {}: {}", issueKey, e.getStatus());
            throw new MyTicketsException(e.getStatus() == 401 ? Failure.UNAVAILABLE : Failure.REFUSED, issueKey);
        }
    }

    // The move is made: a failed read must not report it as refused.
    private MyTicketStatus statusAfter(JiraAccount account, String issueKey, MyTicketStatus expected) {
        try {
            return status(jira.issueStatus(account, issueKey));
        } catch (JiraUnavailableException | JiraRejectedException e) {
            log.warn(
                    "Status after the change not read for {}: {}",
                    issueKey,
                    e.getClass().getSimpleName());
            return expected;
        }
    }

    private void recordChange(TSolveUser user, OwnIssue own, String issueKey, MyTicketStatus now) {
        Map<String, Object> details =
                Map.of("issueKey", issueKey, "from", own.before().statusName(), "to", now.name());
        try {
            transactions.run(() -> audit.recordFor(
                    user.id(), user.email(), AuditAction.ISSUE_STATUS_CHANGE, "PROJECT", own.projectId(), details));
        } catch (RuntimeException e) {
            log.error(
                    "Status change of {} not audited: {}",
                    issueKey,
                    e.getClass().getSimpleName());
        }
    }

    private void tellListener(OwnIssue own, String issueKey, MyTicketStatus now) {
        TrackerIssueStatus before = own.before();
        if (DONE.equals(before.statusCategory()) == DONE.equals(now.category())) {
            return;
        }
        try {
            listener.statusChanged(new OwnStatusChange(
                    own.account().cloudId(),
                    issueKey,
                    before.summary(),
                    before.assigneeAccountId(),
                    before.statusId(),
                    now.category()));
        } catch (RuntimeException e) {
            log.warn("Done move of {} not handled: {}", issueKey, e.getClass().getSimpleName());
        }
    }

    private static MyTicketStatus target(TrackerTransition transition) {
        return new MyTicketStatus(transition.statusName(), transition.statusCategory());
    }

    private static MyTicketStatus status(TrackerIssueStatus issue) {
        return new MyTicketStatus(issue.statusName(), issue.statusCategory());
    }
}
