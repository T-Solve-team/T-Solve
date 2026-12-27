package vn.tsolve.project.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import vn.tsolve.common.exception.NotFoundException;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.common.session.dto.DepartmentRef;
import vn.tsolve.identity.service.ProjectMembers;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.project.dto.MembersSource;
import vn.tsolve.project.dto.MyProjectRow;
import vn.tsolve.project.dto.PersonDepartments;
import vn.tsolve.project.dto.ProjectMemberResponse;
import vn.tsolve.project.dto.ProjectState;
import vn.tsolve.project.dto.ProjectSummaryResponse;
import vn.tsolve.project.dto.WaitingReasonCode;
import vn.tsolve.project.dto.WaitingReasonResponse;
import vn.tsolve.project.entity.ProjectStatus;
import vn.tsolve.project.exception.ProjectAccessDeniedException;
import vn.tsolve.project.repository.ProjectMemberRepository;
import vn.tsolve.project.repository.ProjectSettingsRepository;
import vn.tsolve.project.repository.ProjectSettingsRepository.ProjectDetailRow;
import vn.tsolve.project.repository.ProjectSettingsRepository.ProjectSettingsRow;
import vn.tsolve.project.service.ProjectPeople;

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
    private TenantScope scope;

    @Mock
    private ProjectSettingsRepository settingsRepository;

    @Mock
    private ProjectPeople people;

    @Mock
    private ProjectMembers members;

    private ProjectMemberServiceImpl service;

    @BeforeEach
    void setup() {
        ProjectStateResolver stateResolver = new ProjectStateResolver(people);
        service = new ProjectMemberServiceImpl(repository, scope, settingsRepository, people, stateResolver, members);
        var user = new TSolveUser(CALLER, "pm@example.test", "PM", Set.of(Role.PROJECT_MANAGER));
        SecurityContextHolder.getContext()
                .setAuthentication(UsernamePasswordAuthenticationToken.authenticated(user, null, user.authorities()));
    }

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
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
        when(people.departmentsOf(A)).thenReturn(Optional.of(new PersonDepartments(A, "Alice", List.of())));
        when(people.departmentsOf(B))
                .thenReturn(Optional.of(new PersonDepartments(B, "Bob", List.of(new DepartmentRef(DEPT, "Ops")))));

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
                                List.of(new WaitingReasonResponse.Person("Alice", null))),
                        MembersSource.T_SOLVE));
    }

    @Test
    void allowsAdminWhoIsAlsoProjectManagerOnce_AC_001_1_W_E11() {
        when(settingsRepository.findDetailByProjectId(PROJECT))
                .thenReturn(Optional.of(detailRow(PROJECT, "KEY", ProjectStatus.ACTIVE, DEPT, "Ops")));
        when(people.isProjectManager(CALLER, PROJECT)).thenReturn(true);
        when(people.projectManagers(PROJECT)).thenReturn(Set.of(CALLER));
        when(people.departmentsOf(CALLER))
                .thenReturn(Optional.of(new PersonDepartments(CALLER, "PM", List.of(new DepartmentRef(DEPT, "Ops")))));
        when(members.fromJira()).thenReturn(true);

        ProjectSummaryResponse result = service.getProject(PROJECT);

        assertThat(result.state()).isEqualTo(ProjectState.ACTIVE);
        assertThat(result.projectManagers()).containsExactly("PM");
        assertThat(result.waitingReason()).isNull();
        assertThat(result.membersSource()).isEqualTo(MembersSource.JIRA);
        verify(settingsRepository, never()).isActiveAdmin(any());
    }

    @Test
    void returnsProjectMembersForAuthorizedCaller_AC_001_2() {
        ProjectMemberResponse member = new ProjectMemberResponse(
                A, "Alice", "alice@example.test", ProjectMemberResponse.Role.PROJECT_MANAGER, Instant.EPOCH);
        when(settingsRepository.findDetailByProjectId(PROJECT))
                .thenReturn(Optional.of(detailRow(PROJECT, "KEY", ProjectStatus.ACTIVE, DEPT, "Ops")));
        when(people.isProjectManager(CALLER, PROJECT)).thenReturn(true);
        when(repository.members(PROJECT)).thenReturn(List.of(member));

        assertThat(service.listMembers(PROJECT)).containsExactly(member);
    }

    @Test
    void refusesCallerNeitherProjectManagerNorActiveAdmin_AC_001_3() {
        when(settingsRepository.findDetailByProjectId(PROJECT))
                .thenReturn(Optional.of(detailRow(PROJECT, "KEY", ProjectStatus.ACTIVE, DEPT, "Ops")));
        when(people.isProjectManager(CALLER, PROJECT)).thenReturn(false);
        when(settingsRepository.isActiveAdmin(CALLER)).thenReturn(false);

        assertThatThrownBy(() -> service.getProject(PROJECT)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.listMembers(PROJECT)).isInstanceOf(AccessDeniedException.class);
        verify(repository, never()).members(any());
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
        when(people.departmentsOf(CALLER))
                .thenReturn(Optional.of(new PersonDepartments(CALLER, "Zed", List.of(new DepartmentRef(DEPT, "Ops")))));
        when(people.departmentsOf(A))
                .thenReturn(Optional.of(new PersonDepartments(A, "Alice", List.of(new DepartmentRef(DEPT, "Ops")))));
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
    }

    @Test
    void refusesListMyProjectsWhenCallerIsNotActiveProjectManager_AC_017_2() {
        when(settingsRepository.isActiveProjectManager(CALLER)).thenReturn(false);

        assertThatThrownBy(() -> service.listMyProjects()).isInstanceOf(ProjectAccessDeniedException.class);
        verify(settingsRepository, never()).findAllDetails();
    }
}
