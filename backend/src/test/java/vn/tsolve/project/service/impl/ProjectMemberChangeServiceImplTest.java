package vn.tsolve.project.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Instant;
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
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import vn.tsolve.common.audit.AuditAction;
import vn.tsolve.common.audit.AuditService;
import vn.tsolve.common.exception.CodedException;
import vn.tsolve.common.exception.FieldMessageCodeException;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.common.session.dto.ProjectRole;
import vn.tsolve.identity.exception.NotProjectMemberCandidateException;
import vn.tsolve.identity.exception.NotProjectMemberException;
import vn.tsolve.identity.exception.OnlyProjectManagerException;
import vn.tsolve.identity.exception.ProjectMembersFromJiraException;
import vn.tsolve.identity.service.ProjectMembers;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.notification.dto.NotificationType;
import vn.tsolve.notification.service.NotificationService;
import vn.tsolve.project.dto.AddProjectMembersRequest;
import vn.tsolve.project.dto.ProjectMemberResponse;
import vn.tsolve.project.entity.ProjectStatus;
import vn.tsolve.project.exception.ProjectAccessDeniedException;
import vn.tsolve.project.repository.ProjectMemberRepository;
import vn.tsolve.project.repository.ProjectSettingsRepository;
import vn.tsolve.project.repository.ProjectSettingsRepository.ProjectDetailRow;
import vn.tsolve.project.repository.ProjectSettingsRepository.ProjectSettingsRow;
import vn.tsolve.project.service.JiraSyncRequests;
import vn.tsolve.project.service.ProjectPeople;

@ExtendWith(MockitoExtension.class)
class ProjectMemberChangeServiceImplTest {
    private static final UUID CALLER = new UUID(675, 1);
    private static final UUID PROJECT = new UUID(675, 2);
    private static final UUID PERSON = new UUID(675, 3);
    private static final AddProjectMembersRequest ADD_RESOLVER =
            new AddProjectMembersRequest(ProjectMemberResponse.Role.MEMBER, List.of(PERSON));
    private static final AddProjectMembersRequest ADD_MANAGER =
            new AddProjectMembersRequest(ProjectMemberResponse.Role.PROJECT_MANAGER, List.of(PERSON));

    @Mock
    private TenantScope scope;

    @Mock
    private ProjectMembers members;

    @Mock
    private ProjectMemberRepository repository;

    @Mock
    private ProjectSettingsRepository settings;

    @Mock
    private ProjectPeople people;

    @Mock
    private AuditService audit;

    @Mock
    private NotificationService notifications;

    @Mock
    private JiraSyncRequests syncRequests;

    @Mock
    private PlatformTransactionManager transactionManager;

    @Mock
    private TransactionStatus transactionStatus;

    private ProjectMemberChangeServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new ProjectMemberChangeServiceImpl(
                scope, members, repository, settings, people, audit, notifications, syncRequests, transactionManager);
        lenient().when(transactionManager.getTransaction(any())).thenReturn(transactionStatus);
        lenient().when(settings.findDetailByProjectId(PROJECT)).thenReturn(Optional.of(project(ProjectStatus.ACTIVE)));
        TSolveUser user = new TSolveUser(CALLER, "caller@example.test", "Caller", Set.of(Role.ADMIN));
        SecurityContextHolder.getContext()
                .setAuthentication(UsernamePasswordAuthenticationToken.authenticated(user, null, user.authorities()));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void refusesACallerWhoNeitherManagesTheProjectNorIsAdmin_AC_023_10() {
        assertThatThrownBy(() -> service.addMembers(PROJECT, ADD_RESOLVER))
                .isInstanceOf(ProjectAccessDeniedException.class);
        assertThatThrownBy(() -> service.removeMember(PROJECT, PERSON))
                .isInstanceOf(ProjectAccessDeniedException.class);
        assertThatThrownBy(() -> service.listCandidates(PROJECT, ProjectMemberResponse.Role.MEMBER, null))
                .isInstanceOf(ProjectAccessDeniedException.class);
        verifyNoInteractions(members, audit);
    }

    @Test
    void aProjectManagerChangesResolversOnly_AC_023_10() {
        manager();
        when(repository.members(PROJECT)).thenReturn(List.of(member(ProjectMemberResponse.Role.PROJECT_MANAGER)));

        assertThatThrownBy(() -> service.addMembers(PROJECT, ADD_MANAGER))
                .isInstanceOf(ProjectAccessDeniedException.class);
        assertThatThrownBy(() -> service.removeMember(PROJECT, PERSON))
                .isInstanceOf(ProjectAccessDeniedException.class);
        assertThatThrownBy(() -> service.listCandidates(PROJECT, ProjectMemberResponse.Role.PROJECT_MANAGER, null))
                .isInstanceOf(ProjectAccessDeniedException.class);
        verifyNoInteractions(members, audit);

        service.addMembers(PROJECT, ADD_RESOLVER);
        verify(members).add(PROJECT, ProjectRole.MEMBER, List.of(PERSON));
    }

    @Test
    void refusesASearchOver100CharactersAfterTrimming_AC_023_3() {
        admin();
        assertThatThrownBy(() -> service.listCandidates(PROJECT, ProjectMemberResponse.Role.MEMBER, "x".repeat(101)))
                .isInstanceOf(FieldMessageCodeException.class);
        verify(members, never()).candidates(any(), any(), any(), anyInt());

        String longest = "x".repeat(100);
        service.listCandidates(PROJECT, ProjectMemberResponse.Role.MEMBER, "  " + longest + " ");
        verify(members).candidates(PROJECT, ProjectRole.MEMBER, longest, 20);
    }

    @Test
    void answersTheMessageOfEachRefusal_AC_023_6_AC_023_7_AC_023_8_AC_023_11() {
        admin();
        doThrow(new ProjectMembersFromJiraException())
                .doThrow(new NotProjectMemberCandidateException())
                .when(members)
                .add(any(), any(), any());
        when(members.remove(PROJECT, PERSON))
                .thenThrow(
                        new ProjectMembersFromJiraException(),
                        new OnlyProjectManagerException(),
                        new NotProjectMemberException());

        assertCode(() -> service.addMembers(PROJECT, ADD_RESOLVER), "MSG_NEW_PI_13");
        assertCode(() -> service.addMembers(PROJECT, ADD_RESOLVER), "MSG06");
        assertCode(() -> service.removeMember(PROJECT, PERSON), "MSG_NEW_PI_13");
        assertThatThrownBy(() -> service.removeMember(PROJECT, PERSON))
                .isInstanceOfSatisfying(CodedException.class, refusal -> {
                    assertThat(refusal.getCode()).isEqualTo("MSG_NEW_PI_12");
                    assertThat(refusal.getParams()).isEqualTo(Map.of("project_key", "OPS"));
                });
        assertCode(() -> service.removeMember(PROJECT, PERSON), "MSG06");
        verifyNoInteractions(audit, syncRequests, notifications);
    }

    @Test
    void refusesAnyChangeOfARemovedProject_AC_023_12() {
        admin();
        when(settings.findDetailByProjectId(PROJECT)).thenReturn(Optional.of(project(ProjectStatus.REMOVED)));

        assertCode(() -> service.addMembers(PROJECT, ADD_RESOLVER), "MSG06");
        assertCode(() -> service.removeMember(PROJECT, PERSON), "MSG06");
        verifyNoInteractions(members, audit);
    }

    @Test
    void refusesAChangeOfAProjectDeactivatedMeanwhile_AC_023_12() {
        admin();
        when(settings.findDetailByProjectId(PROJECT))
                .thenReturn(Optional.of(project(ProjectStatus.ACTIVE)))
                .thenReturn(Optional.of(project(ProjectStatus.REMOVED)));

        assertCode(() -> service.addMembers(PROJECT, ADD_RESOLVER), "MSG06");
        verifyNoInteractions(audit, syncRequests);
    }

    @Test
    void requestsARunOnlyForAProjectManagerAndKeepsTheChangeWhenItFails_AC_023_15() {
        admin();
        List<ProjectMemberResponse> after = List.of(member(ProjectMemberResponse.Role.MEMBER));
        when(repository.members(PROJECT)).thenReturn(after);
        service.addMembers(PROJECT, ADD_RESOLVER);
        verifyNoInteractions(syncRequests);

        doThrow(new IllegalStateException("queue down")).when(syncRequests).requestRun();
        assertThat(service.addMembers(PROJECT, ADD_MANAGER)).isEqualTo(after);
        verify(syncRequests).requestRun();
    }

    @Test
    void clearsTheDefaultResolverAndKeepsTheRemovalWhenTheNotificationFails_AC_023_14() {
        admin();
        when(members.remove(PROJECT, PERSON)).thenReturn(ProjectRole.MEMBER);
        when(settings.clearDefaultResolver(PROJECT, PERSON)).thenReturn(1);
        when(people.projectManagers(PROJECT)).thenReturn(Set.of(CALLER));
        doThrow(new IllegalStateException("mail down")).when(notifications).notify(any(), any(), any(), any(), any());

        assertThat(service.removeMember(PROJECT, PERSON)).isEmpty();

        verify(audit)
                .record(
                        AuditAction.TRACKER_CONFIGURATION_CHANGE,
                        "PROJECT",
                        PROJECT,
                        Map.of("operation", "DEFAULT_RESOLVER_CLEARED", "projectId", PROJECT, "before", PERSON));
        verify(notifications)
                .notify(
                        eq(Set.of(CALLER)),
                        eq(NotificationType.DEFAULT_RESOLVER_CLEARED),
                        any(),
                        eq(ProjectSyncListener.DEFAULT_RESOLVER_CLEARED_TEXT),
                        any());
        verifyNoInteractions(syncRequests);
    }

    private void admin() {
        when(settings.isActiveAdmin(CALLER)).thenReturn(true);
    }

    private void manager() {
        when(people.isProjectManager(CALLER, PROJECT)).thenReturn(true);
    }

    private static void assertCode(org.assertj.core.api.ThrowableAssert.ThrowingCallable call, String code) {
        assertThatThrownBy(call).isInstanceOfSatisfying(CodedException.class, refusal -> assertThat(refusal.getCode())
                .isEqualTo(code));
    }

    private static ProjectMemberResponse member(ProjectMemberResponse.Role role) {
        return new ProjectMemberResponse(PERSON, "Person", "person@example.test", role, Instant.EPOCH);
    }

    private static ProjectDetailRow project(ProjectStatus status) {
        ProjectSettingsRow row =
                new ProjectSettingsRow(PROJECT, status, null, true, null, false, 8, 16, null, null, null, null, null);
        return new ProjectDetailRow(row, "OPS", null, 3);
    }
}
