package vn.tsolve.project.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import vn.tsolve.common.audit.AuditAction;
import vn.tsolve.common.audit.AuditService;
import vn.tsolve.common.exception.BusinessRuleException;
import vn.tsolve.common.exception.FieldMessageCodeException;
import vn.tsolve.common.exception.NotFoundException;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.identity.service.JiraAccountLinkLookup;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.project.dto.AddProjectMembersRequest;
import vn.tsolve.project.dto.MyProjectRow;
import vn.tsolve.project.dto.PersonDepartment;
import vn.tsolve.project.dto.ProjectMemberResponse;
import vn.tsolve.project.dto.ProjectState;
import vn.tsolve.project.dto.ProjectSummaryResponse;
import vn.tsolve.project.dto.WaitingReasonCode;
import vn.tsolve.project.dto.WaitingReasonResponse;
import vn.tsolve.project.entity.ProjectStatus;
import vn.tsolve.project.exception.ProjectAccessDeniedException;
import vn.tsolve.project.repository.ProjectMemberRepository;
import vn.tsolve.project.repository.ProjectMemberRepository.ProjectHeader;
import vn.tsolve.project.repository.ProjectSettingsRepository;
import vn.tsolve.project.repository.ProjectSettingsRepository.ProjectDetailRow;
import vn.tsolve.project.repository.ProjectSettingsRepository.ProjectSettingsRow;
import vn.tsolve.project.service.ProjectPeople;
import vn.tsolve.tracker.service.TrackerProjectService;

@ExtendWith(MockitoExtension.class)
class ProjectMemberServiceImplTest {
    private static final UUID CALLER = UUID.randomUUID();
    private static final UUID PROJECT = UUID.randomUUID();
    private static final UUID OTHER_PROJECT = UUID.randomUUID();
    private static final UUID DEPT = UUID.randomUUID();
    private static final UUID A = UUID.randomUUID();
    private static final UUID B = UUID.randomUUID();

    @Mock
    private ProjectMemberRepository repository;

    @Mock
    private AuditService audit;

    @Mock
    private TenantScope scope;

    @Mock
    private TrackerProjectService tracker;

    @Mock
    private JiraAccountLinkLookup links;

    @Mock
    private ProjectSettingsRepository settingsRepository;

    @Mock
    private ProjectPeople people;

    private ProjectMemberServiceImpl service;

    @BeforeEach
    void setup() {
        ProjectStateResolver stateResolver = new ProjectStateResolver(people);
        service = new ProjectMemberServiceImpl(
                repository, audit, scope, tracker, links, settingsRepository, people, stateResolver);
        var user = new TSolveUser(CALLER, "pm@example.test", "PM", Set.of(Role.PROJECT_MANAGER));
        SecurityContextHolder.getContext()
                .setAuthentication(UsernamePasswordAuthenticationToken.authenticated(user, null, user.authorities()));
    }

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    private void project(ProjectStatus status, boolean manager) {
        when(repository.findProject(PROJECT)).thenReturn(Optional.of(new ProjectHeader(PROJECT, "KEY", status)));
        when(repository.isManager(CALLER, PROJECT)).thenReturn(manager);
    }

    private ProjectDetailRow detailRow(UUID projectId, String key, ProjectStatus status, UUID deptId, String deptName) {
        ProjectSettingsRow row = new ProjectSettingsRow(
                projectId, status, deptId, true, null, false, 8, 16, null, null, null, null, null);
        return new ProjectDetailRow(row, key, deptName, 3);
    }

    @Test
    void answersNotFoundBeforeAccessCheck_AC_001_4() {
        when(settingsRepository.findDetailByProjectId(PROJECT)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getProject(PROJECT))
                .isInstanceOfSatisfying(
                        NotFoundException.class, e -> assertThat(e.getCode()).isEqualTo("MSG04"));
        assertThatThrownBy(() -> service.listMembers(PROJECT))
                .isInstanceOfSatisfying(
                        NotFoundException.class, e -> assertThat(e.getCode()).isEqualTo("MSG04"));
        verifyNoInteractions(people);
    }

    @Test
    void returnsProjectDetailForProjectManagerAndActiveAdminWithMultipleManagersAndState_AC_001_1() {
        when(settingsRepository.findDetailByProjectId(PROJECT))
                .thenReturn(Optional.of(detailRow(PROJECT, "KEY", ProjectStatus.ACTIVE, null, null)));
        when(people.isProjectManager(CALLER, PROJECT)).thenReturn(false);
        when(settingsRepository.isActiveAdmin(CALLER)).thenReturn(true);
        when(people.projectManagers(PROJECT)).thenReturn(Set.of(B, A));
        when(people.departmentOf(A)).thenReturn(Optional.of(new PersonDepartment(A, "Alice", null, null)));
        when(people.departmentOf(B)).thenReturn(Optional.of(new PersonDepartment(B, "Bob", DEPT, "Ops")));

        ProjectSummaryResponse result = service.getProject(PROJECT);

        assertThat(result)
                .isEqualTo(new ProjectSummaryResponse(
                        PROJECT,
                        "KEY",
                        null,
                        null,
                        List.of("Alice", "Bob"),
                        ProjectStatus.ACTIVE,
                        ProjectState.WAITING_TO_COMPLETE,
                        new WaitingReasonResponse(
                                WaitingReasonCode.PROJECT_MANAGER_WITHOUT_DEPARTMENT,
                                List.of(new WaitingReasonResponse.Person("Alice", null)))));
    }

    @Test
    void allowsAdminWhoIsAlsoProjectManagerOnce_AC_001_1_W_E11() {
        when(settingsRepository.findDetailByProjectId(PROJECT))
                .thenReturn(Optional.of(detailRow(PROJECT, "KEY", ProjectStatus.ACTIVE, DEPT, "Ops")));
        when(people.isProjectManager(CALLER, PROJECT)).thenReturn(true);
        when(people.projectManagers(PROJECT)).thenReturn(Set.of(CALLER));
        when(people.departmentOf(CALLER)).thenReturn(Optional.of(new PersonDepartment(CALLER, "PM", DEPT, "Ops")));

        ProjectSummaryResponse result = service.getProject(PROJECT);

        assertThat(result.state()).isEqualTo(ProjectState.ACTIVE);
        assertThat(result.projectManagers()).containsExactly("PM");
        assertThat(result.waitingReason()).isNull();
        verify(settingsRepository, never()).isActiveAdmin(any());
    }

    @Test
    void refusesCallerNeitherProjectManagerNorActiveAdmin_AC_001_3() {
        when(settingsRepository.findDetailByProjectId(PROJECT))
                .thenReturn(Optional.of(detailRow(PROJECT, "KEY", ProjectStatus.ACTIVE, DEPT, "Ops")));
        when(people.isProjectManager(CALLER, PROJECT)).thenReturn(false);
        when(settingsRepository.isActiveAdmin(CALLER)).thenReturn(false);
        project(ProjectStatus.ACTIVE, false);

        assertThatThrownBy(() -> service.getProject(PROJECT)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.listMembers(PROJECT)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.addMembers(PROJECT, new AddProjectMembersRequest(List.of(A))))
                .isInstanceOf(AccessDeniedException.class);
        verify(repository, never()).addMembers(any(), any());
        verifyNoInteractions(audit);
    }

    @Test
    void refusesSignedOutCaller_AC_001_3() {
        SecurityContextHolder.clearContext();
        when(settingsRepository.findDetailByProjectId(PROJECT))
                .thenReturn(Optional.of(detailRow(PROJECT, "KEY", ProjectStatus.ACTIVE, DEPT, "Ops")));

        assertThatThrownBy(() -> service.getProject(PROJECT)).isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void listsOnlyManagedProjectsWithManagersResolverCountStateAndReason_AC_017_1() {
        when(settingsRepository.isActiveProjectManager(CALLER)).thenReturn(true);
        when(settingsRepository.findAllDetails())
                .thenReturn(List.of(
                        detailRow(PROJECT, "ALP", ProjectStatus.ACTIVE, DEPT, "Ops"),
                        detailRow(OTHER_PROJECT, "OTH", ProjectStatus.ACTIVE, DEPT, "Ops")));
        when(people.isProjectManager(CALLER, PROJECT)).thenReturn(true);
        when(people.isProjectManager(CALLER, OTHER_PROJECT)).thenReturn(false);
        when(people.projectManagers(PROJECT)).thenReturn(Set.of(CALLER, A));
        when(people.departmentOf(CALLER)).thenReturn(Optional.of(new PersonDepartment(CALLER, "Zed", DEPT, "Ops")));
        when(people.departmentOf(A)).thenReturn(Optional.of(new PersonDepartment(A, "Alice", DEPT, "Ops")));
        when(people.resolvers(PROJECT)).thenReturn(Set.of(A, B));

        List<MyProjectRow> rows = service.listMyProjects();

        assertThat(rows)
                .containsExactly(new MyProjectRow(
                        PROJECT,
                        "ALP",
                        "Ops",
                        List.of("Alice", "Zed"),
                        2,
                        ProjectStatus.ACTIVE,
                        ProjectState.ACTIVE,
                        null));
        verifyNoInteractions(tracker, audit);
    }

    @Test
    void refusesListMyProjectsWhenCallerIsNotActiveProjectManager_AC_017_2() {
        when(settingsRepository.isActiveProjectManager(CALLER)).thenReturn(false);

        assertThatThrownBy(() -> service.listMyProjects()).isInstanceOf(ProjectAccessDeniedException.class);
        verify(settingsRepository, never()).findAllDetails();
        verifyNoInteractions(tracker);
    }

    @Test
    void rejectsQueryLongerThan100AfterTrim_AC_002_3() {
        project(ProjectStatus.ACTIVE, true);

        assertThatThrownBy(() -> service.searchCandidates(PROJECT, "x".repeat(101)))
                .isInstanceOfSatisfying(FieldMessageCodeException.class, e -> {
                    assertThat(e.getStatus().value()).isEqualTo(400);
                    assertThat(e.getCode()).isEqualTo("MSG02");
                });
        verify(repository, never()).candidates(any(), any());

        service.searchCandidates(PROJECT, "  " + "x".repeat(100) + "  ");
        verify(repository).candidates(PROJECT, "x".repeat(100));
    }

    @Test
    void searchesWithEmptyTextWhenQueryMissingOrBlank_AC_002_2() {
        project(ProjectStatus.ACTIVE, true);

        service.searchCandidates(PROJECT, null);
        service.searchCandidates(PROJECT, "   ");

        verify(repository, times(2)).candidates(PROJECT, "");
    }

    @Test
    void rejectsDuplicateIdsAndAddsNobody_AC_002_6() {
        project(ProjectStatus.ACTIVE, true);

        assertThatThrownBy(() -> service.addMembers(PROJECT, new AddProjectMembersRequest(List.of(A, B, A))))
                .isInstanceOfSatisfying(
                        FieldMessageCodeException.class,
                        e -> assertThat(e.getStatus().value()).isEqualTo(400));
        verify(repository, never()).addMembers(any(), any());
        verifyNoInteractions(audit);
    }

    @Test
    void refusesIneligibleIdAndAddsNobody_AC_002_7() {
        project(ProjectStatus.ACTIVE, true);
        when(repository.lockEligible(PROJECT, List.of(A, B))).thenReturn(1);

        assertThatThrownBy(() -> service.addMembers(PROJECT, new AddProjectMembersRequest(List.of(A, B))))
                .isInstanceOfSatisfying(BusinessRuleException.class, e -> assertThat(e.getCode())
                        .isEqualTo("MSG06"));
        verify(repository, never()).addMembers(any(), any());
        verifyNoInteractions(audit);
    }

    @Test
    void mapsConcurrentDuplicateInsertToConflictWithoutAudit_AC_002_7() {
        // Design E5: two requests add the same person at once; the loser's insert hits the primary key.
        project(ProjectStatus.ACTIVE, true);
        when(repository.lockEligible(PROJECT, List.of(A))).thenReturn(1);
        doThrow(new DuplicateKeyException("pk")).when(repository).addMembers(PROJECT, List.of(A));

        assertThatThrownBy(() -> service.addMembers(PROJECT, new AddProjectMembersRequest(List.of(A))))
                .isInstanceOf(BusinessRuleException.class);
        verifyNoInteractions(audit);
    }

    private static ProjectHeader summary(ProjectStatus status) {
        return new ProjectHeader(PROJECT, "KEY", status);
    }

    @Test
    void locksProjectThenAccountsBeforeAdding_AC_002_8() {
        project(ProjectStatus.ACTIVE, true);
        when(repository.lockEligible(PROJECT, List.of(A))).thenReturn(1);

        service.addMembers(PROJECT, new AddProjectMembersRequest(List.of(A)));

        var order = inOrder(repository);
        order.verify(repository).lockProject(PROJECT);
        order.verify(repository).lockEligible(PROJECT, List.of(A));
        order.verify(repository).addMembers(PROJECT, List.of(A));
    }

    @Test
    void refusesAddWhenProjectRemovedWhileWaitingForLocks_AC_002_8() {
        when(repository.findProject(PROJECT))
                .thenReturn(Optional.of(summary(ProjectStatus.ACTIVE)), Optional.of(summary(ProjectStatus.REMOVED)));
        when(repository.isManager(CALLER, PROJECT)).thenReturn(true);
        when(repository.lockEligible(PROJECT, List.of(A))).thenReturn(1);

        assertThatThrownBy(() -> service.addMembers(PROJECT, new AddProjectMembersRequest(List.of(A))))
                .isInstanceOfSatisfying(BusinessRuleException.class, e -> assertThat(e.getCode())
                        .isEqualTo("MSG06"));
        verify(repository, never()).addMembers(any(), any());
        verifyNoInteractions(audit);
    }

    @Test
    void refusesAddWhenManagerLostRoleWhileWaitingForLocks_AC_001_3() {
        when(repository.findProject(PROJECT)).thenReturn(Optional.of(summary(ProjectStatus.ACTIVE)));
        when(repository.isManager(CALLER, PROJECT)).thenReturn(true, false);
        when(repository.lockEligible(PROJECT, List.of(A))).thenReturn(1);

        assertThatThrownBy(() -> service.addMembers(PROJECT, new AddProjectMembersRequest(List.of(A))))
                .isInstanceOf(AccessDeniedException.class);
        verify(repository, never()).addMembers(any(), any());
        verifyNoInteractions(audit);
    }

    @Test
    void locksProjectThenAccountBeforeRemoving_AC_003_1() {
        project(ProjectStatus.ACTIVE, true);
        when(repository.removeMember(PROJECT, A)).thenReturn(1);

        service.removeMember(PROJECT, A);

        var order = inOrder(repository);
        order.verify(repository).lockProject(PROJECT);
        order.verify(repository).lockAccounts(List.of(A));
        order.verify(repository).removeMember(PROJECT, A);
    }

    @Test
    void refusesRemoveWhenProjectRemovedWhileWaitingForLocks_AC_003_4() {
        when(repository.findProject(PROJECT))
                .thenReturn(Optional.of(summary(ProjectStatus.ACTIVE)), Optional.of(summary(ProjectStatus.REMOVED)));
        when(repository.isManager(CALLER, PROJECT)).thenReturn(true);

        assertThatThrownBy(() -> service.removeMember(PROJECT, A)).isInstanceOf(BusinessRuleException.class);
        verify(repository, never()).removeMember(any(), any());
        verifyNoInteractions(audit);
    }

    @Test
    void refusesRemoveWhenManagerLostRoleWhileWaitingForLocks_AC_001_3() {
        when(repository.findProject(PROJECT)).thenReturn(Optional.of(summary(ProjectStatus.ACTIVE)));
        when(repository.isManager(CALLER, PROJECT)).thenReturn(true, false);

        assertThatThrownBy(() -> service.removeMember(PROJECT, A)).isInstanceOf(AccessDeniedException.class);
        verify(repository, never()).removeMember(any(), any());
        verifyNoInteractions(audit);
    }

    @Test
    void refusesAddToRemovedProject_AC_002_8() {
        project(ProjectStatus.REMOVED, true);

        assertThatThrownBy(() -> service.addMembers(PROJECT, new AddProjectMembersRequest(List.of(A))))
                .isInstanceOf(BusinessRuleException.class);
        verify(repository, never()).addMembers(any(), any());
        verifyNoInteractions(audit);
    }

    @Test
    void addsMembersRecordsOneAuditInSendOrderAndReturnsList_AC_002_4_AC_002_5() {
        project(ProjectStatus.ACTIVE, true);
        List<UUID> ids = new ArrayList<>(List.of(B, A));
        when(repository.lockEligible(PROJECT, ids)).thenReturn(2);
        var members = List.<ProjectMemberResponse>of();
        when(repository.members(PROJECT)).thenReturn(members);

        assertThat(service.addMembers(PROJECT, new AddProjectMembersRequest(ids)))
                .isSameAs(members);

        var order = inOrder(repository, audit);
        order.verify(repository).addMembers(PROJECT, List.of(B, A));
        order.verify(audit)
                .record(AuditAction.PROJECT_MEMBER_CHANGE, "PROJECT", PROJECT, Map.of("added", List.of(B, A)));
        order.verify(repository).members(PROJECT);
    }

    @Test
    void refusesRemoveWhenNoMemberRowIsDeletedWithoutAudit_AC_003_3() {
        project(ProjectStatus.ACTIVE, true);
        when(repository.removeMember(PROJECT, A)).thenReturn(0);

        assertThatThrownBy(() -> service.removeMember(PROJECT, A))
                .isInstanceOfSatisfying(BusinessRuleException.class, e -> assertThat(e.getCode())
                        .isEqualTo("MSG06"));
        verifyNoInteractions(audit);
    }

    @Test
    void refusesRemoveFromRemovedProjectBeforeDelete_AC_003_4() {
        project(ProjectStatus.REMOVED, true);

        assertThatThrownBy(() -> service.removeMember(PROJECT, A)).isInstanceOf(BusinessRuleException.class);
        verify(repository, never()).removeMember(any(), any());
        verifyNoInteractions(audit);
    }

    @Test
    void refusesRemoveByNonManagerBeforeDelete_AC_001_3() {
        project(ProjectStatus.ACTIVE, false);

        assertThatThrownBy(() -> service.removeMember(PROJECT, A)).isInstanceOf(AccessDeniedException.class);
        verify(repository, never()).removeMember(any(), any());
        verifyNoInteractions(audit);
    }

    @Test
    void removesMemberRecordsOneAuditAndReturnsList_AC_003_1_AC_003_2() {
        project(ProjectStatus.ACTIVE, true);
        when(repository.removeMember(PROJECT, A)).thenReturn(1);
        var members = List.<ProjectMemberResponse>of();
        when(repository.members(PROJECT)).thenReturn(members);

        assertThat(service.removeMember(PROJECT, A)).isSameAs(members);

        var order = inOrder(repository, audit);
        order.verify(repository).removeMember(PROJECT, A);
        order.verify(audit)
                .record(AuditAction.PROJECT_MEMBER_CHANGE, "PROJECT", PROJECT, Map.of("removed", List.of(A)));
        order.verify(repository).members(PROJECT);
    }
}
