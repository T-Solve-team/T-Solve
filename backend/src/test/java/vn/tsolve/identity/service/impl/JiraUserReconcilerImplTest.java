package vn.tsolve.identity.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import vn.tsolve.common.security.Role;
import vn.tsolve.identity.account.Account;
import vn.tsolve.identity.account.AccountSource;
import vn.tsolve.identity.account.AccountStatus;
import vn.tsolve.identity.account.DeactivationReason;
import vn.tsolve.identity.dto.ActiveJiraProject;
import vn.tsolve.identity.dto.DepartmentRefResponse;
import vn.tsolve.identity.dto.JiraMappingResponse;
import vn.tsolve.identity.dto.JiraMappingResponse.GroupMapping;
import vn.tsolve.identity.dto.JiraMappingResponse.ProjectRole;
import vn.tsolve.identity.dto.JiraMappingResponse.ProjectRoleMapping;
import vn.tsolve.identity.dto.JiraUserSnapshot;
import vn.tsolve.identity.dto.JiraUserSnapshot.SkipReason;
import vn.tsolve.identity.dto.JiraUserSnapshot.SkippedUser;
import vn.tsolve.identity.dto.JiraUserSnapshot.User;
import vn.tsolve.identity.jiralink.JiraAccountLink;
import vn.tsolve.identity.jiralink.JiraAccountLinkRepository;
import vn.tsolve.identity.repository.AccountHandoverRepository;
import vn.tsolve.identity.repository.JiraMappingRepository;
import vn.tsolve.identity.repository.JiraUserSyncRepository;
import vn.tsolve.identity.repository.JiraUserSyncRepository.AccountState;
import vn.tsolve.identity.repository.UserRoleUpdateRepository;
import vn.tsolve.identity.service.JiraSyncAuditLog;
import vn.tsolve.identity.service.JiraUserReconciler.Result;
import vn.tsolve.identity.service.ProjectHandoverService;
import vn.tsolve.identity.service.WorkspaceEmailRegistry;
import vn.tsolve.identity.signin.IdentityClock;
import vn.tsolve.identity.signin.port.TenantScope;

class JiraUserReconcilerImplTest {

    private static final UUID WORKSPACE = UUID.randomUUID();
    private static final Instant NOW = Instant.parse("2026-12-10T10:00:00Z");
    private static final UUID DEPT_ACTIVE_1 = UUID.randomUUID();
    private static final UUID DEPT_ACTIVE_2 = UUID.randomUUID();
    private static final UUID DEPT_INACTIVE = UUID.randomUUID();
    private static final UUID PROJECT_1 = UUID.randomUUID();

    private TenantScope scope;
    private JiraUserSyncRepository repository;
    private UserRoleUpdateRepository updates;
    private AccountHandoverRepository handovers;
    private JiraMappingRepository mappings;
    private JiraAccountLinkRepository links;
    private WorkspaceEmailRegistry registry;
    private JiraSyncAuditLog auditLog;
    private ProjectHandoverService projectHandovers;
    private JiraUserReconcilerImpl reconciler;

    @BeforeEach
    void setUp() {
        scope = mock(TenantScope.class);
        repository = mock(JiraUserSyncRepository.class);
        updates = mock(UserRoleUpdateRepository.class);
        handovers = mock(AccountHandoverRepository.class);
        mappings = mock(JiraMappingRepository.class);
        links = mock(JiraAccountLinkRepository.class);
        registry = mock(WorkspaceEmailRegistry.class);
        auditLog = mock(JiraSyncAuditLog.class);
        projectHandovers = mock(ProjectHandoverService.class);
        when(scope.currentWorkspaceId()).thenReturn(WORKSPACE);
        when(mappings.lockActiveDepartments(any())).thenReturn(Map.of());
        when(handovers.pendingSpaceIds()).thenReturn(List.of());
        when(handovers.managedSpaceIds(any())).thenReturn(List.of());
        reconciler = new JiraUserReconcilerImpl(
                scope,
                repository,
                updates,
                handovers,
                mappings,
                links,
                registry,
                Optional.of(auditLog),
                new IdentityClock(Clock.fixed(NOW, ZoneOffset.UTC)),
                projectHandovers);
        TransactionSynchronizationManager.initSynchronization();
    }

    @AfterEach
    void tearDown() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    private static AccountState state(
            UUID id,
            String email,
            String fullName,
            AccountSource source,
            AccountStatus status,
            DeactivationReason reason,
            UUID dept,
            boolean conflict,
            String jiraId,
            Set<Role> roles,
            Map<UUID, String> memberships) {
        return new AccountState(
                id, email, fullName, source, status, reason, dept, conflict, jiraId, roles, memberships);
    }

    @Test
    void throwsWhenAuditPortIsMissing() {
        var noAudit = new JiraUserReconcilerImpl(
                scope,
                repository,
                updates,
                handovers,
                mappings,
                links,
                registry,
                Optional.empty(),
                new IdentityClock(Clock.fixed(NOW, ZoneOffset.UTC)),
                projectHandovers);
        var snapshot = new JiraUserSnapshot(
                new JiraMappingResponse(List.of(), List.of(), List.of()),
                List.of(),
                List.of(),
                List.of(),
                Map.of(),
                Map.of());

        assertThatThrownBy(() -> noAudit.reconcile(snapshot))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("audit port missing");
        verifyNoInteractions(repository);
    }

    @Test
    void createsUpdatesReactivatesDeactivatesProtectsLastAdminAndAuditsChanges() {
        UUID unchangedId = UUID.randomUUID();
        UUID updatedNameId = UUID.randomUUID();
        UUID updatedSourceId = UUID.randomUUID();
        UUID updatedDeptId = UUID.randomUUID();
        UUID updatedConflictId = UUID.randomUUID();
        UUID reactivatedId = UUID.randomUUID();
        UUID removedAdmin1 = UUID.randomUUID();
        UUID lastAdmin = UUID.randomUUID();
        UUID removedKm = UUID.randomUUID();
        UUID removedEmp = UUID.randomUUID();
        UUID tsolveMissing = UUID.randomUUID();
        UUID alreadyDeactivated = UUID.randomUUID();
        UUID unrelatedNew = UUID.randomUUID();

        List<AccountState> before = List.of(
                state(
                        unchangedId,
                        "same@acme.test",
                        "Same",
                        AccountSource.JIRA,
                        AccountStatus.ACTIVE,
                        null,
                        DEPT_ACTIVE_1,
                        false,
                        "j-same",
                        Set.of(Role.EMPLOYEE),
                        Map.of()),
                state(
                        updatedNameId,
                        "name@acme.test",
                        "Old",
                        AccountSource.JIRA,
                        AccountStatus.ACTIVE,
                        null,
                        null,
                        false,
                        "j-name",
                        Set.of(Role.EMPLOYEE),
                        Map.of()),
                state(
                        updatedSourceId,
                        "src@acme.test",
                        "Src",
                        AccountSource.T_SOLVE,
                        AccountStatus.ACTIVE,
                        null,
                        null,
                        false,
                        "j-src",
                        Set.of(Role.EMPLOYEE),
                        Map.of()),
                state(
                        updatedDeptId,
                        "dept@acme.test",
                        "Dept",
                        AccountSource.JIRA,
                        AccountStatus.ACTIVE,
                        null,
                        null,
                        false,
                        "j-dept",
                        Set.of(Role.EMPLOYEE),
                        Map.of()),
                state(
                        updatedConflictId,
                        "conf@acme.test",
                        "Conf",
                        AccountSource.JIRA,
                        AccountStatus.ACTIVE,
                        null,
                        null,
                        false,
                        "j-conf",
                        Set.of(Role.EMPLOYEE),
                        Map.of()),
                state(
                        reactivatedId,
                        "react@acme.test",
                        "React",
                        AccountSource.JIRA,
                        AccountStatus.DEACTIVATED,
                        DeactivationReason.REMOVED_FROM_JIRA,
                        null,
                        false,
                        "j-react",
                        Set.of(Role.EMPLOYEE),
                        Map.of()),
                state(
                        removedAdmin1,
                        "adm1@acme.test",
                        "Adm1",
                        AccountSource.JIRA,
                        AccountStatus.ACTIVE,
                        null,
                        null,
                        false,
                        "j-a1",
                        Set.of(Role.EMPLOYEE, Role.ADMIN),
                        Map.of()),
                state(
                        lastAdmin,
                        "adm2@acme.test",
                        "Adm2",
                        AccountSource.JIRA,
                        AccountStatus.ACTIVE,
                        null,
                        null,
                        false,
                        "j-a2",
                        Set.of(Role.EMPLOYEE, Role.ADMIN),
                        Map.of()),
                state(
                        removedKm,
                        "km@acme.test",
                        "KM",
                        AccountSource.JIRA,
                        AccountStatus.ACTIVE,
                        null,
                        null,
                        false,
                        "j-km",
                        Set.of(Role.EMPLOYEE, Role.KNOWLEDGE_MANAGER),
                        Map.of()),
                state(
                        removedEmp,
                        "emp@acme.test",
                        "Emp",
                        AccountSource.JIRA,
                        AccountStatus.ACTIVE,
                        null,
                        null,
                        false,
                        "j-emp",
                        Set.of(Role.EMPLOYEE),
                        Map.of()),
                state(
                        tsolveMissing,
                        "local@acme.test",
                        "Local",
                        AccountSource.T_SOLVE,
                        AccountStatus.ACTIVE,
                        null,
                        null,
                        false,
                        null,
                        Set.of(Role.EMPLOYEE),
                        Map.of()),
                state(
                        alreadyDeactivated,
                        "dead@acme.test",
                        "Dead",
                        AccountSource.JIRA,
                        AccountStatus.DEACTIVATED,
                        DeactivationReason.ADMIN,
                        null,
                        false,
                        "j-dead",
                        Set.of(Role.EMPLOYEE),
                        Map.of()));

        String longName = "a".repeat(Account.FULL_NAME_MAX + 5);
        var mapping = new JiraMappingResponse(
                List.of(),
                List.of(
                        new GroupMapping("g1", "D1", new DepartmentRefResponse(DEPT_ACTIVE_1, "D1")),
                        new GroupMapping("g2", "D2", new DepartmentRefResponse(DEPT_ACTIVE_2, "D2")),
                        new GroupMapping("g-dead", "Dead", new DepartmentRefResponse(DEPT_INACTIVE, "Dead"))),
                List.of());
        var snapshot = new JiraUserSnapshot(
                mapping,
                List.of(),
                List.of(
                        new User("j-same", "Same", "same@acme.test"),
                        new User("j-name", "New", "name@acme.test"),
                        new User("j-src", "Src", "src@acme.test"),
                        new User("j-dept", "Dept", "dept@acme.test"),
                        new User("j-conf", "Conf", "conf@acme.test"),
                        new User("j-react", "React", "react@acme.test"),
                        new User("j-new", longName, "new@acme.test"),
                        new User("j-other-ws", "Other", "other@acme.test"),
                        new User("j-new-fail", "FailLink", "faillink@acme.test")),
                List.of(new SkippedUser("Bot", SkipReason.NOT_A_PERSON)),
                Map.of(
                        "g1", Set.of("j-same", "j-dept", "j-conf"),
                        "g2", Set.of("j-conf"),
                        "g-dead", Set.of("j-name")),
                Map.of());

        when(mappings.lockActiveDepartments(Set.of(DEPT_ACTIVE_1, DEPT_ACTIVE_2, DEPT_INACTIVE)))
                .thenReturn(Map.of(
                        DEPT_ACTIVE_1, new DepartmentRefResponse(DEPT_ACTIVE_1, "D1"),
                        DEPT_ACTIVE_2, new DepartmentRefResponse(DEPT_ACTIVE_2, "D2")));
        when(registry.claim(WORKSPACE, "new@acme.test")).thenReturn(true);
        when(registry.claim(WORKSPACE, "other@acme.test")).thenReturn(false);
        when(registry.claim(WORKSPACE, "faillink@acme.test")).thenReturn(true);
        when(links.replaceForSync(any(JiraAccountLink.class))).thenAnswer(inv -> !((JiraAccountLink) inv.getArgument(0))
                .trackerAccountId()
                .equals("j-new-fail"));
        when(updates.activeAdminCount()).thenReturn(2L);
        UUID pendingSpace = UUID.randomUUID();
        UUID managedSpace = UUID.randomUUID();
        when(handovers.pendingSpaceIds()).thenReturn(List.of(pendingSpace));
        when(handovers.managedSpaceIds(List.of(removedKm))).thenReturn(List.of(managedSpace));

        List<UUID> insertedIds = new ArrayList<>();
        doAnswer(invocation -> {
                    insertedIds.add(invocation.getArgument(0));
                    return null;
                })
                .when(repository)
                .insertAccount(any(UUID.class), anyString());
        when(repository.accounts()).thenReturn(before).thenAnswer(invocation -> {
            UUID createdId = insertedIds.get(0);
            return List.of(
                    before.get(0),
                    state(
                            updatedNameId,
                            "name@acme.test",
                            "New",
                            AccountSource.JIRA,
                            AccountStatus.ACTIVE,
                            null,
                            null,
                            false,
                            "j-name",
                            Set.of(Role.EMPLOYEE),
                            Map.of()),
                    state(
                            reactivatedId,
                            "react@acme.test",
                            "React",
                            AccountSource.JIRA,
                            AccountStatus.ACTIVE,
                            null,
                            null,
                            false,
                            "j-react",
                            Set.of(Role.EMPLOYEE),
                            Map.of()),
                    state(
                            removedAdmin1,
                            "adm1@acme.test",
                            "Adm1",
                            AccountSource.JIRA,
                            AccountStatus.DEACTIVATED,
                            DeactivationReason.REMOVED_FROM_JIRA,
                            null,
                            false,
                            "j-a1",
                            Set.of(Role.EMPLOYEE, Role.ADMIN),
                            Map.of()),
                    before.get(7),
                    state(
                            createdId,
                            "new@acme.test",
                            "a".repeat(Account.FULL_NAME_MAX),
                            AccountSource.JIRA,
                            AccountStatus.ACTIVE,
                            null,
                            null,
                            false,
                            "j-new",
                            Set.of(Role.EMPLOYEE),
                            Map.of()),
                    state(
                            unrelatedNew,
                            "concurrent@acme.test",
                            "Concurrent",
                            AccountSource.T_SOLVE,
                            AccountStatus.ACTIVE,
                            null,
                            null,
                            false,
                            null,
                            Set.of(Role.EMPLOYEE),
                            Map.of()));
        });

        Result result = reconciler.reconcile(snapshot);

        assertThat(insertedIds).hasSize(2);
        assertThat(result.created()).isEqualTo(1);
        assertThat(result.updated()).isEqualTo(1);
        assertThat(result.reactivated()).isEqualTo(1);
        assertThat(result.deactivated()).isEqualTo(1);
        assertThat(result.warnings()).containsExactly("LAST_ADMIN_REMOVED_FROM_JIRA");
        assertThat(result.skipped())
                .containsExactly(
                        new SkippedUser("Bot", SkipReason.NOT_A_PERSON),
                        new SkippedUser("Other", SkipReason.OTHER_WORKSPACE),
                        new SkippedUser("FailLink", SkipReason.IDENTITY_CONFLICT));

        verify(repository, never()).updateJiraFields(eq(unchangedId), anyString(), any(), anyBoolean());
        verify(repository).updateJiraFields(updatedNameId, "New", null, false);
        verify(repository).updateJiraFields(updatedSourceId, "Src", null, false);
        verify(repository).updateJiraFields(updatedDeptId, "Dept", DEPT_ACTIVE_1, false);
        verify(repository).updateJiraFields(updatedConflictId, "Conf", null, true);
        verify(repository).updateJiraFields(reactivatedId, "React", null, false);
        verify(handovers).closeForAccount(reactivatedId);
        verify(repository).discardUnlinkedAccount(insertedIds.get(1));
        verify(registry, times(1)).release(WORKSPACE, "faillink@acme.test");
        verify(repository).deactivate(removedAdmin1);
        verify(repository).deactivate(removedKm);
        verify(repository).deactivate(removedEmp);
        verify(repository, never()).deactivate(lastAdmin);
        verify(repository, never()).deactivate(tsolveMissing);
        verify(repository, never()).deactivate(alreadyDeactivated);
        verify(handovers).managedSpaceIds(List.of(removedKm));
        var order = inOrder(updates, repository, handovers);
        order.verify(updates).lockSpaces(Set.of(pendingSpace, managedSpace));
        order.verify(repository).deactivate(removedKm);
        order.verify(handovers).openForRemovedManagers(List.of(removedKm), Set.of(pendingSpace, managedSpace));
        order.verify(handovers).closeCoveredSpaces(Set.of(pendingSpace, managedSpace));
        verify(auditLog, never()).recordRoleChange(eq(unchangedId), anyMap());
        verify(auditLog, never()).recordRoleChange(eq(unrelatedNew), anyMap());
        verify(auditLog).recordRoleChange(eq(lastAdmin), eq(Map.of("warning", "LAST_ADMIN_REMOVED_FROM_JIRA")));

        // Verify rollback compensation runs once for new@acme.test and does not double-release faillink@acme.test
        List<TransactionSynchronization> syncs = TransactionSynchronizationManager.getSynchronizations();
        assertThat(syncs).hasSize(2);
        syncs.get(0).afterCompletion(TransactionSynchronization.STATUS_COMMITTED);
        verify(registry, never()).release(WORKSPACE, "new@acme.test");
        syncs.get(0).afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK);
        verify(registry, times(1)).release(WORKSPACE, "new@acme.test");
        syncs.get(1).afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK);
        verify(registry, times(1)).release(WORKSPACE, "faillink@acme.test");
    }

    @Test
    void handlesIdentityConflictsAndReconcilesProjectMembershipsKeepingUntouchedAccounts() {
        UUID existingDupId = UUID.randomUUID();
        UUID ownerOnlyId = UUID.randomUUID();
        UUID ownerMismatchId = UUID.randomUUID();
        UUID emailMatchId = UUID.randomUUID();
        UUID linkReplaceFailId = UUID.randomUUID();
        UUID pmAndResolver1 = UUID.randomUUID();
        UUID pmAndResolver2 = UUID.randomUUID();

        List<AccountState> before = List.of(
                state(
                        existingDupId,
                        "dup@acme.test",
                        "Dup",
                        AccountSource.JIRA,
                        AccountStatus.ACTIVE,
                        null,
                        null,
                        false,
                        "j-dup",
                        Set.of(Role.EMPLOYEE),
                        Map.of(PROJECT_1, "MEMBER")),
                state(
                        ownerOnlyId,
                        "owner-old@acme.test",
                        "OwnerOld",
                        AccountSource.JIRA,
                        AccountStatus.ACTIVE,
                        null,
                        null,
                        false,
                        "j-owner-only",
                        Set.of(Role.EMPLOYEE),
                        Map.of()),
                state(
                        ownerMismatchId,
                        "owner-a@acme.test",
                        "OwnerA",
                        AccountSource.JIRA,
                        AccountStatus.ACTIVE,
                        null,
                        null,
                        false,
                        "j-owner-a",
                        Set.of(Role.EMPLOYEE),
                        Map.of()),
                state(
                        emailMatchId,
                        "target-b@acme.test",
                        "TargetB",
                        AccountSource.JIRA,
                        AccountStatus.ACTIVE,
                        null,
                        null,
                        false,
                        "j-other-b",
                        Set.of(Role.EMPLOYEE),
                        Map.of()),
                state(
                        linkReplaceFailId,
                        "relink@acme.test",
                        "Relink",
                        AccountSource.JIRA,
                        AccountStatus.ACTIVE,
                        null,
                        null,
                        false,
                        "j-old-relink",
                        Set.of(Role.EMPLOYEE),
                        Map.of()),
                state(
                        pmAndResolver1,
                        "pm1@acme.test",
                        "PM1",
                        AccountSource.JIRA,
                        AccountStatus.ACTIVE,
                        null,
                        null,
                        false,
                        "j-pm1",
                        Set.of(Role.EMPLOYEE),
                        Map.of()),
                state(
                        pmAndResolver2,
                        "pm2@acme.test",
                        "PM2",
                        AccountSource.JIRA,
                        AccountStatus.ACTIVE,
                        null,
                        null,
                        false,
                        "j-pm2",
                        Set.of(Role.EMPLOYEE),
                        Map.of()));

        var mapping = new JiraMappingResponse(
                List.of(
                        new ProjectRoleMapping("r-pm", "Managers", ProjectRole.PROJECT_MANAGER),
                        new ProjectRoleMapping("r-res", "Resolvers", ProjectRole.RESOLVER),
                        new ProjectRoleMapping("r-pm2", "Leads", ProjectRole.PROJECT_MANAGER)),
                List.of(),
                List.of());
        var project = new ActiveJiraProject(PROJECT_1, "100", "SUP", "Support");
        var snapshot = new JiraUserSnapshot(
                mapping,
                List.of(project),
                List.of(
                        new User("j-dup", "Dup1", "dup@acme.test"),
                        new User("j-dup2", "Dup2", "dup@acme.test"),
                        new User("j-new-dup1", "NewDup1", "newdup@acme.test"),
                        new User("j-new-dup2", "NewDup2", "newdup@acme.test"),
                        new User("j-owner-only", "Moved", "new-email@acme.test"),
                        new User("j-owner-a", "Swapped", "target-b@acme.test"),
                        new User("j-new-for-a", "SecondForA", "owner-a@acme.test"),
                        new User("j-new-relink", "Relink", "relink@acme.test"),
                        new User("j-pm1", "PM1", "pm1@acme.test"),
                        new User("j-pm2", "PM2", "pm2@acme.test")),
                List.of(),
                Map.of(),
                Map.of(
                        PROJECT_1,
                        Map.of(
                                "r-pm", Set.of("j-pm1", "j-unsynced"),
                                "r-res", Set.of("j-pm1", "j-pm2"),
                                "r-pm2", Set.of("j-pm2"))));

        when(repository.lockActiveProjects(List.of(PROJECT_1))).thenReturn(List.of(PROJECT_1));
        when(repository.accounts()).thenReturn(before, before);
        when(links.replaceForSync(any(JiraAccountLink.class))).thenReturn(false);

        UUID runId = UUID.randomUUID();
        Result result = reconciler.reconcile(runId, snapshot);

        var order = inOrder(updates, repository, projectHandovers);
        order.verify(updates).serializeUpdates();
        order.verify(updates).lockActiveAdmins();
        order.verify(repository).lockAccounts();
        order.verify(repository).accounts();
        order.verify(projectHandovers).stage(runId, before, before);
        assertThat(result.warnings()).isEmpty();
        assertThat(result.skipped()).extracting(SkippedUser::reason).containsOnly(SkipReason.IDENTITY_CONFLICT);
        assertThat(result.skipped()).hasSize(8);
        verify(repository)
                .replaceMemberships(
                        PROJECT_1,
                        Map.of(existingDupId, "MEMBER"),
                        Map.of(
                                existingDupId, "MEMBER",
                                pmAndResolver1, "PROJECT_MANAGER",
                                pmAndResolver2, "PROJECT_MANAGER"));
        verify(repository)
                .deriveProjectRoles(
                        Set.of(existingDupId, ownerOnlyId, ownerMismatchId, emailMatchId, linkReplaceFailId));
    }
}
