package vn.tsolve.jiraapp.service.impl;

import java.time.Instant;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.RejectedExecutionException;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import vn.tsolve.common.security.JiraAppPrincipal;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.identity.service.ScopeAccessService;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.jiraapp.client.JiraStatusClient;
import vn.tsolve.jiraapp.dto.IssueUpdatedPayload;
import vn.tsolve.jiraapp.dto.IssueUpdatedPayload.Item;
import vn.tsolve.jiraapp.service.IssueUpdatedService;
import vn.tsolve.jiraapp.service.JiraAskerLookup;
import vn.tsolve.jiraapp.service.JiraWorkspaceLookup;
import vn.tsolve.jiraapp.service.SolutionFormAi;
import vn.tsolve.project.service.ProjectService;
import vn.tsolve.ticket.dto.IssueStatusChange;
import vn.tsolve.ticket.dto.SolutionSections;
import vn.tsolve.ticket.service.SolutionDraftService;
import vn.tsolve.ticket.service.SolutionFormTicketService;
import vn.tsolve.tracker.dto.IssueOutcome;
import vn.tsolve.tracker.dto.IssueOutcomeView;
import vn.tsolve.tracker.dto.TimelineEventType;
import vn.tsolve.tracker.service.IssueOutcomes;
import vn.tsolve.tracker.service.IssueStatusChanges;
import vn.tsolve.tracker.service.JiraServiceAccount;
import vn.tsolve.tracker.service.TrackerIssueService;

/**
 * Reads run inside the site's Workspace first, then — only for an issue T-Solve has not recorded yet — Jira is asked
 * for the category of the status before the change, outside any transaction; then the Done state and the Draft are
 * written together (AC-005.10). The event's {@code from} is a status id, not a category, so the recorded state is the
 * "before" whenever there is one (design, KAN-371), except for an issue T-Solve closed itself (BUG-622).
 */
@Service
public class IssueUpdatedServiceImpl implements IssueUpdatedService {

    private static final Logger log = LoggerFactory.getLogger(IssueUpdatedServiceImpl.class);
    private static final Pattern ISSUE_KEY = Pattern.compile("^[A-Z][A-Z0-9_]*-[1-9][0-9]*$");
    private static final int MAX_KEY_LENGTH = 50;
    private static final Set<IssueOutcome> CLOSED_BY_TSOLVE =
            EnumSet.of(IssueOutcome.SOLVED_AUTOMATICALLY, IssueOutcome.CLOSED_NO_RESPONSE);

    private final JiraWorkspaceLookup workspaces;
    private final TenantScope tenantScope;
    private final ProjectService projects;
    private final JiraAskerLookup users;
    private final ScopeAccessService scopes;
    private final SolutionFormTicketService tickets;
    private final SolutionDraftService drafts;
    private final JiraServiceAccount jiraAccounts;
    private final JiraStatusClient statuses;
    private final TrackerIssueService issues;
    private final SolutionFormAi formAi;
    private final IssueStatusChanges statusChanges;
    private final IssueOutcomes outcomes;

    public IssueUpdatedServiceImpl(
            JiraWorkspaceLookup workspaces,
            TenantScope tenantScope,
            ProjectService projects,
            JiraAskerLookup users,
            ScopeAccessService scopes,
            SolutionFormTicketService tickets,
            SolutionDraftService drafts,
            JiraServiceAccount jiraAccounts,
            JiraStatusClient statuses,
            TrackerIssueService issues,
            SolutionFormAi formAi,
            IssueStatusChanges statusChanges,
            IssueOutcomes outcomes) {
        this.workspaces = workspaces;
        this.tenantScope = tenantScope;
        this.projects = projects;
        this.users = users;
        this.scopes = scopes;
        this.tickets = tickets;
        this.drafts = drafts;
        this.jiraAccounts = jiraAccounts;
        this.statuses = statuses;
        this.issues = issues;
        this.formAi = formAi;
        this.statusChanges = statusChanges;
        this.outcomes = outcomes;
    }

    @Override
    public void receive(JiraAppPrincipal caller, IssueUpdatedPayload event) {
        Optional<String> key = event.issueKey()
                .filter(value -> value.length() <= MAX_KEY_LENGTH
                        && ISSUE_KEY.matcher(value).matches());
        Optional<Item> change = event.statusChange();
        Optional<String> category = event.statusCategory();
        if (key.isEmpty() || change.isEmpty() || category.isEmpty()) {
            return;
        }
        Optional<UUID> workspace = workspaces.workspaceOf(caller == null ? null : caller.cloudId());
        if (workspace.isEmpty()) {
            log.info("Issue update from a site with no Workspace: {}", key.get());
            return;
        }
        String issueKey = key.get();
        boolean done = IssueUpdatedPayload.DONE.equals(category.get());
        Optional<Before> before = tenantScope.runIn(workspace.get(), () -> projects.findActivePublicIdByJiraProjectKey(
                        JiraIssueAccessImpl.projectKey(issueKey))
                .map(project -> new Before(project, drafts.findIssueDone(project, issueKey))));
        if (before.isEmpty()) {
            return;
        }
        UUID project = before.get().project();
        boolean movedIntoDone = done
                && !wasDone(
                        workspace.get(), before.get().recorded(), change.get().from());
        boolean offersDraft = movedIntoDone && !closedByTSolve(workspace.get(), issueKey);
        String description = offersDraft ? draftDescription(workspace.get(), issueKey, event) : "";
        Optional<UUID> created = tenantScope.runIn(workspace.get(), () -> {
            Optional<UUID> owner = offersDraft ? owner(caller, event, project, issueKey) : Optional.empty();
            SolutionSections sections = owner.isPresent() ? IssueText.sections(event.summary(), description) : null;
            boolean isCreated = drafts.recordIssueStatus(
                    new IssueStatusChange(project, issueKey, done, owner.orElse(null), sections));
            return isCreated ? owner : Optional.<UUID>empty();
        });
        log.info("Issue status recorded: {} done={} draftOffered={}", issueKey, done, offersDraft);
        boolean movedOutOfDone = !done
                && (before.get().recorded().orElse(false)
                        || reopenedAfterTSolveClosed(
                                workspace.get(), issueKey, change.get().from()));
        tellTracker(workspace.get(), issueKey, movedIntoDone, movedOutOfDone);
        created.ifPresent(
                owner -> startAiDraft(workspace.get(), project, issueKey, owner, event.summary(), description));
    }

    // BUG-624: Forge's issue-updated event has no description, so read it from Jira before writing the Draft.
    private String draftDescription(UUID workspace, String issueKey, IssueUpdatedPayload event) {
        try {
            String description = AdfText.issueText(event.description());
            if (!description.isBlank()) {
                return description;
            }
            return tenantScope
                    .runIn(workspace, jiraAccounts::current)
                    .flatMap(account -> statuses.descriptionOf(account, issueKey))
                    .map(AdfText::issueText)
                    .orElse("");
        } catch (RuntimeException e) {
            log.warn(
                    "Issue description not read for {}: {}",
                    issueKey,
                    e.getClass().getSimpleName());
            return "";
        }
    }

    // Tracker TR3 and AC-019.2: one call after the status is recorded; it never fails the webhook.
    private void tellTracker(UUID workspace, String issueKey, boolean movedIntoDone, boolean movedOutOfDone) {
        if (!movedIntoDone && !movedOutOfDone) {
            return;
        }
        Instant now = Instant.now();
        try {
            tenantScope.runIn(workspace, () -> {
                if (movedIntoDone) {
                    statusChanges.movedIntoDone(issueKey, now);
                } else {
                    statusChanges.movedOutOfDone(issueKey, now);
                }
                return null;
            });
        } catch (RuntimeException e) {
            log.warn(
                    "Tracker not told of the status change of {}: {}",
                    issueKey,
                    e.getClass().getSimpleName());
        }
    }

    // AC-005.11: in the background, so the event is still answered at once; any failure keeps the Draft (AC-005.12).
    private void startAiDraft(
            UUID workspace, UUID project, String issueKey, UUID owner, String summary, String description) {
        try {
            formAi.startDraft(
                    summary,
                    description,
                    () -> tenantScope.runIn(workspace, () -> issues.comments(issueKey)),
                    sections -> {
                        boolean isReplaced = tenantScope.runIn(
                                workspace, () -> drafts.replaceUnsavedDraft(owner, project, issueKey, sections));
                        log.info("Issue AI draft {}: {}", isReplaced ? "applied" : "dropped, Draft saved", issueKey);
                    });
        } catch (RejectedExecutionException e) {
            log.info("Issue AI draft not started, pool full: {}", issueKey);
        }
    }

    // AC-005.13: T-Solve solved or closed the issue itself, or linked it as a duplicate, so no Draft. A failed read
    // counts as "not closed by T-Solve" and keeps the Draft (design "Change 2026-12-24"); it never fails the webhook.
    private boolean closedByTSolve(UUID workspace, String issueKey) {
        try {
            return tenantScope.runIn(workspace, () -> {
                Optional<IssueOutcome> outcome = outcomes.of(issueKey).map(IssueOutcomeView::outcome);
                if (outcome.filter(CLOSED_BY_TSOLVE::contains).isPresent()) {
                    return true;
                }
                return outcomes.timeline(issueKey).stream()
                        .anyMatch(entry ->
                                TimelineEventType.DUPLICATE_LINKED.name().equals(entry.type()));
            });
        } catch (RuntimeException e) {
            log.warn(
                    "Issue outcome not read for {}, Draft kept: {}",
                    issueKey,
                    e.getClass().getSimpleName());
            return false;
        }
    }

    // BUG-622: the manifest's ignoreSelf hides T-Solve's own move into Done, so the recorded state is missing or older
    // than the close. The outcome tells of the close; the status before keeps out a move between two open statuses. An
    // unknown status counts as Done, else the reopen is lost for good. It never fails the webhook.
    private boolean reopenedAfterTSolveClosed(UUID workspace, String issueKey, String fromStatusId) {
        try {
            boolean isClosed = tenantScope
                    .runIn(workspace, () -> outcomes.of(issueKey))
                    .map(IssueOutcomeView::outcome)
                    .filter(CLOSED_BY_TSOLVE::contains)
                    .isPresent();
            if (!isClosed) {
                return false;
            }
        } catch (RuntimeException e) {
            log.warn(
                    "Issue outcome not read for {}, reopen not checked: {}",
                    issueKey,
                    e.getClass().getSimpleName());
            return false;
        }
        try {
            return isDoneStatus(workspace, fromStatusId).orElse(true);
        } catch (RuntimeException e) {
            log.warn(
                    "Status before not read for {}, counted as Done: {}",
                    issueKey,
                    e.getClass().getSimpleName());
            return true;
        }
    }

    // A failed or unknown read counts as "not Done before": a missing Draft costs a reminder, an extra one nothing.
    private boolean wasDone(UUID workspace, Optional<Boolean> recorded, String fromStatusId) {
        return recorded.orElseGet(() -> isDoneStatus(workspace, fromStatusId).orElse(false));
    }

    private Optional<Boolean> isDoneStatus(UUID workspace, String statusId) {
        return tenantScope
                .runIn(workspace, jiraAccounts::current)
                .flatMap(account -> statuses.categoryOf(account, statusId))
                .map(IssueUpdatedPayload.DONE::equals);
    }

    // The assignee, else the mover: linked, a member of the Project, and the issue has no ticket (AC-005.8).
    private Optional<UUID> owner(JiraAppPrincipal caller, IssueUpdatedPayload event, UUID project, String issueKey) {
        if (tickets.findStatus(issueKey).isPresent()) {
            return Optional.empty();
        }
        return event.draftOwner()
                .flatMap(accountId -> users.find(caller.cloudId(), accountId))
                .map(TSolveUser::id)
                .filter(user -> scopes.canAccessProject(user, project));
    }

    private record Before(UUID project, Optional<Boolean> recorded) {}
}
