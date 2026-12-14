package vn.tsolve.project.service.impl;

import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;
import vn.tsolve.common.audit.AuditAction;
import vn.tsolve.common.event.JiraSyncFinished;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.notification.dto.NotificationTarget;
import vn.tsolve.notification.dto.NotificationTargetType;
import vn.tsolve.notification.dto.NotificationType;
import vn.tsolve.notification.service.NotificationService;
import vn.tsolve.platform.service.TenantAuditLog;
import vn.tsolve.project.repository.ProjectSettingsRepository;
import vn.tsolve.project.repository.ProjectSettingsRepository.ProjectSettingsRow;
import vn.tsolve.project.repository.ProjectSyncOutcomeRepository;
import vn.tsolve.project.service.ProjectPeople;
import vn.tsolve.tracker.dto.TrackerProjectList;
import vn.tsolve.tracker.dto.TrackerProjectLookup.Outcome;
import vn.tsolve.tracker.service.TrackerProjectService;

/**
 * Reconciles every {@code ACTIVE} Project's Department and default Resolver after each committed Jira synchronisation
 * run (AC-015.1, AC-015.3, AC-015.4, AC-015.8, AC-020.3, AC-020.4), and stores when the pass ended and how
 * (AC-015.10).
 */
@Component
public class ProjectSyncListener {
    private static final Logger log = LoggerFactory.getLogger(ProjectSyncListener.class);
    private static final String ACTOR_JIRA_SYNC = "Jira sync";
    private static final String OPERATION_DEPARTMENT = "DEPARTMENT";
    private static final String OPERATION_DEFAULT_RESOLVER_CLEARED = "DEFAULT_RESOLVER_CLEARED";
    // tracker W4: TrackerProjectRef has no category id yet; until then never clear a stored Department (review M4)
    private static final boolean CATEGORY_IDS_AVAILABLE = false;
    static final String DEFAULT_RESOLVER_CLEARED_TEXT =
            "The default Resolver was cleared because they are no longer a Resolver of the Project";

    private final TenantContext tenantContext;
    private final TrackerProjectService trackerProjects;
    private final ProjectSettingsRepository settings;
    private final DepartmentDecider departmentDecider;
    private final ProjectPeople people;
    private final TenantAuditLog auditLog;
    private final NotificationService notificationService;
    private final TransactionTemplate writeTransaction;
    private final ProjectSyncOutcomeRepository outcomes;
    private final Clock clock;

    public ProjectSyncListener(
            TenantContext tenantContext,
            TrackerProjectService trackerProjects,
            ProjectSettingsRepository settings,
            DepartmentDecider departmentDecider,
            ProjectPeople people,
            TenantAuditLog auditLog,
            NotificationService notificationService,
            PlatformTransactionManager transactionManager,
            ProjectSyncOutcomeRepository outcomes,
            Clock clock) {
        this.tenantContext = tenantContext;
        this.trackerProjects = trackerProjects;
        this.settings = settings;
        this.departmentDecider = departmentDecider;
        this.people = people;
        this.auditLog = auditLog;
        this.notificationService = notificationService;
        this.outcomes = outcomes;
        this.clock = clock;
        // REQUIRES_NEW ensures writes commit even when invoked from Spring's AFTER_COMMIT callback of an outer tx.
        this.writeTransaction = new TransactionTemplate(transactionManager);
        this.writeTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onJiraSyncFinished(JiraSyncFinished event) {
        UUID workspaceId = event.workspaceId();
        tenantContext.runIn(workspaceId, () -> reconcileWorkspace(workspaceId, event.runId()));
    }

    private void reconcileWorkspace(UUID workspaceId, UUID runId) {
        ReconciliationPlan plan;
        try {
            plan = planReconciliation(workspaceId);
        } catch (RuntimeException failure) {
            log.error("Jira sync reconciliation failed for workspace {}", workspaceId);
            return;
        }

        int departmentsChanged = 0;
        List<PendingAudit> audits = List.of();
        List<ClearedNotice> clearedNotices = List.of();
        if (!plan.departmentChanges().isEmpty() || !plan.resolverClearings().isEmpty()) {
            ApplySummary summary = writeTransaction.execute(
                    status -> applyChanges(plan.departmentChanges(), plan.resolverClearings()));
            if (summary != null) {
                departmentsChanged = summary.departmentsChanged();
                audits = summary.audits();
                clearedNotices = summary.clearedNotices();
            }
        }

        for (PendingAudit entry : audits) {
            recordAudit(entry);
        }

        for (ClearedNotice notice : clearedNotices) {
            notifyClearedDefaultResolver(runId, notice);
        }

        recordOutcome(workspaceId, plan.jiraAvailable());

        log.info(
                "Processed Jira sync for workspace {}: {} Department(s) updated, {} default Resolver(s) cleared",
                workspaceId,
                departmentsChanged,
                clearedNotices.size());
    }

    private ReconciliationPlan planReconciliation(UUID workspaceId) {
        TrackerProjectList jiraList = trackerProjects.listProjects();
        boolean jiraAvailable = jiraList != null && jiraList.outcome() == Outcome.FOUND;
        if (!jiraAvailable) {
            log.warn("Jira project list unavailable for workspace {}; keeping stored Departments", workspaceId);
        }

        List<ProjectSettingsRow> activeProjects = settings.findActive();
        List<DepartmentChange> departmentChanges = new ArrayList<>();
        List<ResolverClearing> resolverClearings = new ArrayList<>();

        for (ProjectSettingsRow row : activeProjects) {
            if (jiraAvailable) {
                String categoryId = categoryIdFor().orElse(null);
                UUID decidedDepartment =
                        departmentDecider.decide(row.projectId(), categoryId).orElse(null);
                if (shouldUpdateDepartment(row.departmentId(), decidedDepartment)) {
                    departmentChanges.add(new DepartmentChange(row.projectId(), row.departmentId(), decidedDepartment));
                }
            }

            if (row.defaultResolverId() != null
                    && !people.resolvers(row.projectId()).contains(row.defaultResolverId())) {
                resolverClearings.add(new ResolverClearing(row.projectId(), row.defaultResolverId()));
            }
        }

        return new ReconciliationPlan(jiraAvailable, List.copyOf(departmentChanges), List.copyOf(resolverClearings));
    }

    private static boolean shouldUpdateDepartment(UUID currentDepartmentId, UUID decidedDepartmentId) {
        if (Objects.equals(decidedDepartmentId, currentDepartmentId)) {
            return false;
        }
        if (!CATEGORY_IDS_AVAILABLE && decidedDepartmentId == null && currentDepartmentId != null) {
            return false;
        }
        return true;
    }

    private ApplySummary applyChanges(
            List<DepartmentChange> departmentChanges, List<ResolverClearing> resolverClearings) {
        int departmentsChanged = 0;
        List<PendingAudit> audits = new ArrayList<>();
        for (DepartmentChange change : departmentChanges) {
            if (settings.updateDepartment(change.projectId(), change.before(), change.after()) > 0) {
                departmentsChanged++;
                Map<String, Object> detail = new LinkedHashMap<>();
                detail.put("operation", OPERATION_DEPARTMENT);
                detail.put("projectId", change.projectId());
                detail.put("before", change.before());
                detail.put("after", change.after());
                audits.add(new PendingAudit(change.projectId(), detail));
            }
        }

        List<ClearedNotice> clearedNotices = new ArrayList<>();
        for (ResolverClearing clearing : resolverClearings) {
            if (settings.clearDefaultResolver(clearing.projectId(), clearing.previousResolverId()) > 0) {
                Map<String, Object> detail = new LinkedHashMap<>();
                detail.put("operation", OPERATION_DEFAULT_RESOLVER_CLEARED);
                detail.put("projectId", clearing.projectId());
                detail.put("before", clearing.previousResolverId());
                audits.add(new PendingAudit(clearing.projectId(), detail));
                String title = settings.findJiraProjectKey(clearing.projectId())
                        .filter(key -> !key.isBlank())
                        .orElse(clearing.projectId().toString());
                clearedNotices.add(new ClearedNotice(clearing.projectId(), title));
            }
        }

        return new ApplySummary(departmentsChanged, List.copyOf(audits), List.copyOf(clearedNotices));
    }

    /**
     * Stores the end of the pass: every Department decided, or ended as AC-015.4 (AC-015.10). A failed write is logged
     * with the Workspace id only and never fails the pass (design WP-11 M3).
     */
    private void recordOutcome(UUID workspaceId, boolean everyDepartmentDecided) {
        try {
            if (everyDepartmentDecided) {
                outcomes.recordSuccess(clock.instant());
            } else {
                outcomes.recordFailure(clock.instant());
            }
        } catch (RuntimeException failure) {
            log.warn("Could not store the projects sync result for workspace {}", workspaceId);
        }
    }

    private void recordAudit(PendingAudit entry) {
        try {
            auditLog.record(AuditAction.TRACKER_CONFIGURATION_CHANGE.name(), ACTOR_JIRA_SYNC, entry.detail());
        } catch (RuntimeException failure) {
            log.error("Failed to record Jira sync audit entry for project {}", entry.projectId());
        }
    }

    private void notifyClearedDefaultResolver(UUID runId, ClearedNotice notice) {
        try {
            Set<UUID> recipients = people.projectManagers(notice.projectId());
            if (recipients.isEmpty()) {
                return;
            }
            NotificationTarget target = new NotificationTarget(
                    NotificationTargetType.PROJECT, notice.projectId().toString(), notice.title(), null, null, null);
            notificationService.notify(
                    recipients,
                    NotificationType.DEFAULT_RESOLVER_CLEARED,
                    target,
                    DEFAULT_RESOLVER_CLEARED_TEXT,
                    runId + ":" + notice.projectId());
        } catch (RuntimeException failure) {
            log.warn(
                    "Failed to notify Project Managers after clearing default Resolver for project {}",
                    notice.projectId());
        }
    }

    private Optional<String> categoryIdFor() {
        // category ids arrive with tracker W4
        return Optional.empty();
    }

    private record ReconciliationPlan(
            boolean jiraAvailable,
            List<DepartmentChange> departmentChanges,
            List<ResolverClearing> resolverClearings) {}

    private record DepartmentChange(UUID projectId, UUID before, UUID after) {}

    private record ResolverClearing(UUID projectId, UUID previousResolverId) {}

    private record PendingAudit(UUID projectId, Map<String, Object> detail) {}

    private record ClearedNotice(UUID projectId, String title) {}

    private record ApplySummary(
            int departmentsChanged, List<PendingAudit> audits, List<ClearedNotice> clearedNotices) {}
}
