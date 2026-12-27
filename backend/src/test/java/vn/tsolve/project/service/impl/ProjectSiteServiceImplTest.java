package vn.tsolve.project.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import vn.tsolve.common.audit.AuditAction;
import vn.tsolve.common.audit.AuditService;
import vn.tsolve.common.exception.BusinessRuleException;
import vn.tsolve.common.exception.NotFoundException;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.common.session.dto.DepartmentRef;
import vn.tsolve.identity.service.ProjectMembers;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.project.dto.ActivateProjectRequest;
import vn.tsolve.project.dto.PersonDepartments;
import vn.tsolve.project.dto.ProjectActivationResult;
import vn.tsolve.project.dto.SiteProjectList;
import vn.tsolve.project.dto.SiteProjectRow;
import vn.tsolve.project.dto.SiteProjectRow.State;
import vn.tsolve.project.dto.WaitingReasonCode;
import vn.tsolve.project.dto.WaitingReasonResponse;
import vn.tsolve.project.entity.ProjectStatus;
import vn.tsolve.project.exception.ProjectAccessDeniedException;
import vn.tsolve.project.exception.ProjectTrackerUnavailableException;
import vn.tsolve.project.repository.ProjectSettingsRepository;
import vn.tsolve.project.repository.ProjectSettingsRepository.ProjectDetailRow;
import vn.tsolve.project.repository.ProjectSettingsRepository.ProjectSettingsRow;
import vn.tsolve.project.service.JiraSyncRequests;
import vn.tsolve.project.service.ProjectPeople;
import vn.tsolve.tracker.dto.TrackerProjectList;
import vn.tsolve.tracker.dto.TrackerProjectLookup;
import vn.tsolve.tracker.dto.TrackerProjectLookup.Outcome;
import vn.tsolve.tracker.dto.TrackerProjectRef;
import vn.tsolve.tracker.service.TrackerProjectService;

@ExtendWith(MockitoExtension.class)
class ProjectSiteServiceImplTest {
    private static final UUID WORKSPACE = new UUID(574, 1);
    private static final UUID ADMIN = new UUID(574, 2);
    private static final UUID DEPT_OPS = new UUID(574, 10);
    private static final UUID DEPT_SUP = new UUID(574, 11);
    private static final UUID PM_ALICE = new UUID(574, 21);
    private static final UUID PM_BOB = new UUID(574, 22);
    private static final UUID PROJ_ACTIVE = new UUID(574, 101);
    private static final UUID PROJ_WAITING = new UUID(574, 102);
    private static final UUID PROJ_REMOVED = new UUID(574, 103);
    private static final UUID PROJ_GONE_ACTIVE = new UUID(574, 104);
    private static final UUID PROJ_GONE_REMOVED = new UUID(574, 105);

    @Mock
    private TenantScope scope;

    @Mock
    private TrackerProjectService tracker;

    @Mock
    private ProjectSettingsRepository settings;

    @Mock
    private ProjectPeople people;

    @Mock
    private AuditService audit;

    @Mock
    private PlatformTransactionManager transactionManager;

    @Mock
    private TransactionStatus transactionStatus;

    @Mock
    private JiraSyncRequests syncRequests;

    @Mock
    private ProjectMembers members;

    private ProjectSiteServiceImpl service;

    @BeforeEach
    void setUp() {
        ProjectStateResolver stateResolver = new ProjectStateResolver(people);
        service = new ProjectSiteServiceImpl(
                scope, tracker, settings, stateResolver, audit, transactionManager, syncRequests, members);
        TSolveUser admin = new TSolveUser(ADMIN, "admin@example.test", "Admin", Set.of(Role.ADMIN));
        SecurityContextHolder.getContext()
                .setAuthentication(UsernamePasswordAuthenticationToken.authenticated(admin, null, admin.authorities()));
        lenient().when(scope.currentWorkspaceId()).thenReturn(WORKSPACE);
        lenient().when(settings.isActiveAdmin(ADMIN)).thenReturn(true);
        lenient().when(transactionManager.getTransaction(any())).thenReturn(transactionStatus);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void listsJiraProjectsWithStatesReasonsAndCCollationOrder_AC_013_1_AC_013_2_AC_013_6_BUG_666() {
        given(tracker.listProjects())
                .willReturn(TrackerProjectList.found(List.of(
                        new TrackerProjectRef("OPS_A", "Ops Underscore", null, null),
                        new TrackerProjectRef("OPSB", "Ops B", null, null),
                        new TrackerProjectRef("OPS9", "Ops Nine", "24", "Staff"),
                        new TrackerProjectRef("OPSA", "Ops A", "42", "Services"))));
        given(settings.findAllDetails())
                .willReturn(List.of(
                        detail(PROJ_ACTIVE, "OPSA", ProjectStatus.ACTIVE, DEPT_OPS, "Operations"),
                        detail(PROJ_WAITING, "OPSB", ProjectStatus.ACTIVE, null, null),
                        detail(PROJ_REMOVED, "OPS_A", ProjectStatus.REMOVED, DEPT_SUP, "Support")));
        given(people.projectManagers(PROJ_ACTIVE)).willReturn(Set.of(PM_BOB, PM_ALICE));
        given(people.departmentsOf(PM_ALICE))
                .willReturn(Optional.of(new PersonDepartments(
                        PM_ALICE, "Alice Nguyen", List.of(new DepartmentRef(DEPT_OPS, "Operations")))));
        given(people.departmentsOf(PM_BOB))
                .willReturn(Optional.of(
                        new PersonDepartments(PM_BOB, "Bob Le", List.of(new DepartmentRef(DEPT_OPS, "Operations")))));
        given(people.projectManagers(PROJ_WAITING)).willReturn(Set.of());
        given(people.projectManagers(PROJ_REMOVED)).willReturn(Set.of(PM_BOB));

        SiteProjectList result = service.listSiteProjects();

        // COLLATE "C" ASCII order: '9' (57) < 'A' (65) < 'B' (66) < '_' (95).
        assertThat(result.projects())
                .containsExactly(
                        new SiteProjectRow(
                                "OPS9", "Ops Nine", "Staff", State.NOT_IN_TSOLVE, false, null, null, List.of(), null),
                        new SiteProjectRow(
                                "OPSA",
                                "Ops A",
                                "Services",
                                State.ACTIVE,
                                false,
                                PROJ_ACTIVE,
                                "Operations",
                                List.of("Alice Nguyen", "Bob Le"),
                                null),
                        new SiteProjectRow(
                                "OPSB",
                                "Ops B",
                                null,
                                State.WAITING_TO_COMPLETE,
                                false,
                                PROJ_WAITING,
                                null,
                                List.of(),
                                new WaitingReasonResponse(WaitingReasonCode.NO_PROJECT_MANAGER, List.of())),
                        new SiteProjectRow(
                                "OPS_A",
                                "Ops Underscore",
                                null,
                                State.REMOVED,
                                false,
                                PROJ_REMOVED,
                                "Support",
                                List.of("Bob Le"),
                                null));
        InOrder order = inOrder(scope, settings, tracker);
        order.verify(scope).currentWorkspaceId();
        order.verify(settings).isActiveAdmin(ADMIN);
        order.verify(tracker).listProjects();
        order.verify(settings).findAllDetails();
        verifyNoMoreInteractions(settings);
    }

    @Test
    void includesActiveProjectsMissingFromJiraAndOmitsRemovedOnes_AC_013_3() {
        given(tracker.listProjects())
                .willReturn(TrackerProjectList.found(List.of(new TrackerProjectRef("OPS", "Operations", null, null))));
        given(settings.findAllDetails())
                .willReturn(List.of(
                        detail(PROJ_GONE_ACTIVE, "ARC", ProjectStatus.ACTIVE, null, null),
                        detail(PROJ_GONE_REMOVED, "OLD", ProjectStatus.REMOVED, DEPT_OPS, "Operations")));
        given(people.projectManagers(PROJ_GONE_ACTIVE)).willReturn(Set.of(PM_ALICE));
        given(people.departmentsOf(PM_ALICE))
                .willReturn(Optional.of(new PersonDepartments(PM_ALICE, "Alice Nguyen", List.of())));

        SiteProjectList result = service.listSiteProjects();

        assertThat(result.projects())
                .containsExactly(
                        new SiteProjectRow(
                                "ARC",
                                null,
                                null,
                                State.WAITING_TO_COMPLETE,
                                true,
                                PROJ_GONE_ACTIVE,
                                null,
                                List.of("Alice Nguyen"),
                                new WaitingReasonResponse(
                                        WaitingReasonCode.PROJECT_MANAGER_WITHOUT_DEPARTMENT,
                                        List.of(new WaitingReasonResponse.Person("Alice Nguyen", null)))),
                        new SiteProjectRow(
                                "OPS", "Operations", null, State.NOT_IN_TSOLVE, false, null, null, List.of(), null));
    }

    @ParameterizedTest
    @EnumSource(
            value = Outcome.class,
            names = {"DENIED", "UNAVAILABLE"})
    void answers503Msg06WithoutPartialListWhenTrackerFails_AC_013_4_AC_013_6(Outcome outcome) {
        given(tracker.listProjects()).willReturn(TrackerProjectList.failed(outcome));

        assertThatThrownBy(() -> service.listSiteProjects())
                .isInstanceOfSatisfying(ProjectTrackerUnavailableException.class, error -> {
                    assertThat(error.getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
                    assertThat(error.getCode()).isEqualTo("MSG06");
                    assertThat(error.getParams()).isEmpty();
                });
        verifyNoInteractions(people);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("adminOnlyOperations")
    void refusesInactiveOrNonAdminCallerBeforeCallingJira_AC_013_5_AC_014_9_AC_016_2(
            String operation, Consumer<ProjectSiteServiceImpl> call) {
        given(settings.isActiveAdmin(ADMIN)).willReturn(false);

        assertThatThrownBy(() -> call.accept(service))
                .isInstanceOfSatisfying(ProjectAccessDeniedException.class, error -> {
                    assertThat(error.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
                    assertThat(error.getCode()).isEqualTo("MSG08");
                });
        verifyNoInteractions(tracker, people, audit, transactionManager, syncRequests);
    }

    private static Stream<Arguments> adminOnlyOperations() {
        return Stream.of(
                Arguments.of("listSiteProjects", (Consumer<ProjectSiteServiceImpl>)
                        ProjectSiteServiceImpl::listSiteProjects),
                Arguments.of("activateProject", (Consumer<ProjectSiteServiceImpl>)
                        s -> s.activateProject(new ActivateProjectRequest("OPS"))),
                Arguments.of(
                        "deactivateProject", (Consumer<ProjectSiteServiceImpl>) s -> s.deactivateProject(PROJ_ACTIVE)));
    }

    @Test
    void refusesMissingPrincipalBeforeRepositoryOrJira_AC_013_5() {
        SecurityContextHolder.clearContext();

        assertThatThrownBy(() -> service.listSiteProjects()).isInstanceOf(ProjectAccessDeniedException.class);
        verifyNoInteractions(settings, tracker, people);
    }

    @Test
    void propagatesUnboundWorkspaceBeforeAnyReadOrJira_AC_013_5() {
        IllegalStateException failure = new IllegalStateException("no Workspace is bound");
        given(scope.currentWorkspaceId()).willThrow(failure);

        assertThatThrownBy(() -> service.listSiteProjects()).isSameAs(failure);
        verifyNoInteractions(settings, tracker, people);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("inTxAdminRevokedCases")
    void refusesCallerWhoseAdminRoleIsRevokedBeforeWriteTransaction_AC_014_9_AC_016_2(
            String operation, Consumer<ProjectSiteServiceImplTest> setup, Consumer<ProjectSiteServiceImpl> call) {
        given(settings.isActiveAdmin(ADMIN)).willReturn(true, false);
        setup.accept(this);

        assertThatThrownBy(() -> call.accept(service))
                .isInstanceOfSatisfying(ProjectAccessDeniedException.class, error -> {
                    assertThat(error.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
                    assertThat(error.getCode()).isEqualTo("MSG08");
                });
        verify(transactionManager).getTransaction(any());
        verifyNoInteractions(audit, syncRequests);
    }

    private static Stream<Arguments> inTxAdminRevokedCases() {
        return Stream.of(
                Arguments.of(
                        "activateProject",
                        (Consumer<ProjectSiteServiceImplTest>) test -> {
                            given(test.settings.findDetailByJiraProjectKey("OPS"))
                                    .willReturn(Optional.empty());
                            given(test.tracker.findProject("OPS"))
                                    .willReturn(TrackerProjectLookup.found("OPS", List.of()));
                        },
                        (Consumer<ProjectSiteServiceImpl>) s -> s.activateProject(new ActivateProjectRequest("OPS"))),
                Arguments.of("deactivateProject", (Consumer<ProjectSiteServiceImplTest>) test -> {}, (Consumer<
                                ProjectSiteServiceImpl>)
                        s -> s.deactivateProject(PROJ_ACTIVE)));
    }

    @Test
    void activatesNewProjectWithCanonicalKeyAuditAndPostCommitSync_AC_014_1_AC_014_3_AC_014_4_AC_014_8() {
        given(settings.findDetailByJiraProjectKey("OPS")).willReturn(Optional.empty());
        given(tracker.findProject("OPS")).willReturn(TrackerProjectLookup.found("CANON", List.of()));
        given(settings.findDetailByJiraProjectKey("CANON")).willReturn(Optional.empty());
        given(settings.insertActivatedProject("CANON")).willReturn(Optional.of(PROJ_ACTIVE));
        given(settings.findDetailByProjectId(PROJ_ACTIVE))
                .willReturn(Optional.of(detail(PROJ_ACTIVE, "CANON", ProjectStatus.ACTIVE, null, null)));
        given(people.projectManagers(PROJ_ACTIVE)).willReturn(Set.of());

        ProjectActivationResult result = service.activateProject(new ActivateProjectRequest(" ops "));

        assertThat(result.created()).isTrue();
        assertThat(result.project().jiraProjectKey()).isEqualTo("CANON");
        assertThat(result.project().projectId()).isEqualTo(PROJ_ACTIVE);
        assertThat(result.project().state()).isEqualTo(State.WAITING_TO_COMPLETE);
        assertThat(result.project().waitingReason().code()).isEqualTo(WaitingReasonCode.NO_PROJECT_MANAGER);

        InOrder order = inOrder(tracker, transactionManager, settings, audit, syncRequests);
        order.verify(tracker).findProject("OPS");
        order.verify(transactionManager).getTransaction(any());
        order.verify(settings).insertActivatedProject("CANON");
        order.verify(audit)
                .record(
                        AuditAction.TRACKER_CONFIGURATION_CHANGE,
                        "PROJECT",
                        PROJ_ACTIVE,
                        Map.of("operation", "ACTIVATE", "jiraProjectKey", "CANON"));
        order.verify(transactionManager).commit(transactionStatus);
        order.verify(syncRequests).requestRun();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("reactivationCases")
    void reactivatesRemovedProjectKeepingIdAndUpdatingRenamedCanonicalKey_AC_014_2_AC_014_3_W_E2(
            String scenario, Consumer<ProjectSiteServiceImplTest> setup) {
        setup.accept(this);
        given(tracker.findProject("OLD")).willReturn(TrackerProjectLookup.found("NEWKEY", List.of()));
        given(settings.reactivateProject(PROJ_REMOVED, "NEWKEY")).willReturn(1);
        given(people.projectManagers(PROJ_REMOVED)).willReturn(Set.of(PM_ALICE));
        given(people.departmentsOf(PM_ALICE))
                .willReturn(Optional.of(new PersonDepartments(
                        PM_ALICE, "Alice Nguyen", List.of(new DepartmentRef(DEPT_OPS, "Operations")))));

        ProjectActivationResult result = service.activateProject(new ActivateProjectRequest("OLD"));

        assertThat(result.created()).isFalse();
        assertThat(result.project().projectId()).isEqualTo(PROJ_REMOVED);
        assertThat(result.project().jiraProjectKey()).isEqualTo("NEWKEY");
        assertThat(result.project().state()).isEqualTo(State.ACTIVE);
        verify(settings, never()).insertActivatedProject(anyString());
        verify(audit)
                .record(
                        AuditAction.TRACKER_CONFIGURATION_CHANGE,
                        "PROJECT",
                        PROJ_REMOVED,
                        Map.of("operation", "ACTIVATE", "jiraProjectKey", "NEWKEY"));
        verify(syncRequests).requestRun();
    }

    private static Stream<Arguments> reactivationCases() {
        return Stream.of(
                Arguments.of("removed row still stored under old key", (Consumer<ProjectSiteServiceImplTest>) test -> {
                    ProjectDetailRow removed =
                            detail(PROJ_REMOVED, "OLD", ProjectStatus.REMOVED, DEPT_OPS, "Operations");
                    ProjectDetailRow reactivated =
                            detail(PROJ_REMOVED, "NEWKEY", ProjectStatus.ACTIVE, DEPT_OPS, "Operations");
                    given(test.settings.findDetailByJiraProjectKey("OLD")).willReturn(Optional.of(removed));
                    given(test.settings.findDetailByJiraProjectKey("NEWKEY")).willReturn(Optional.empty());
                    given(test.settings.findDetailByProjectId(PROJ_REMOVED))
                            .willReturn(Optional.of(removed), Optional.of(reactivated));
                }),
                Arguments.of(
                        "same removed row renamed concurrently during Jira lookup",
                        (Consumer<ProjectSiteServiceImplTest>) test -> {
                            ProjectDetailRow removedOld =
                                    detail(PROJ_REMOVED, "OLD", ProjectStatus.REMOVED, DEPT_OPS, "Operations");
                            ProjectDetailRow removedNew =
                                    detail(PROJ_REMOVED, "NEWKEY", ProjectStatus.REMOVED, DEPT_OPS, "Operations");
                            ProjectDetailRow reactivated =
                                    detail(PROJ_REMOVED, "NEWKEY", ProjectStatus.ACTIVE, DEPT_OPS, "Operations");
                            given(test.settings.findDetailByJiraProjectKey("OLD"))
                                    .willReturn(Optional.of(removedOld), Optional.empty());
                            given(test.settings.findDetailByJiraProjectKey("NEWKEY"))
                                    .willReturn(Optional.of(removedNew));
                            given(test.settings.findDetailByProjectId(PROJ_REMOVED))
                                    .willReturn(Optional.of(removedNew), Optional.of(reactivated));
                        }));
    }

    @Test
    void keepsActivationAndLogsOnlyTheProjectIdWhenSyncRequestFails_AC_014_5() {
        Logger logger = (Logger) LoggerFactory.getLogger(ProjectSiteServiceImpl.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            given(settings.findDetailByJiraProjectKey("OPS")).willReturn(Optional.empty());
            given(tracker.findProject("OPS")).willReturn(TrackerProjectLookup.found("OPS", List.of()));
            given(settings.insertActivatedProject("OPS")).willReturn(Optional.of(PROJ_ACTIVE));
            given(settings.findDetailByProjectId(PROJ_ACTIVE))
                    .willReturn(Optional.of(detail(PROJ_ACTIVE, "OPS", ProjectStatus.ACTIVE, null, null)));
            given(people.projectManagers(PROJ_ACTIVE)).willReturn(Set.of());
            doThrow(new IllegalStateException("secret-" + PROJ_ACTIVE + "-" + WORKSPACE))
                    .when(syncRequests)
                    .requestRun();

            ProjectActivationResult result = service.activateProject(new ActivateProjectRequest("OPS"));

            assertThat(result.created()).isTrue();
            assertThat(result.project().projectId()).isEqualTo(PROJ_ACTIVE);
            assertThat(appender.list).anySatisfy(event -> {
                String message = event.getFormattedMessage();
                assertThat(message).contains(PROJ_ACTIVE.toString());
                assertThat(message).doesNotContain(WORKSPACE.toString());
                assertThat(message).doesNotContain("IllegalStateException");
                assertThat(message).doesNotContain("secret-");
                assertThat(event.getThrowableProxy()).isNull();
            });
        } finally {
            logger.detachAppender(appender);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"1OPS", "OP-S", "A B"})
    void refusesInvalidKeyFormatOnActivateWithoutCallingJira_AC_014_6(String key) {
        assertThatThrownBy(() -> service.activateProject(new ActivateProjectRequest(key)))
                .isInstanceOfSatisfying(BusinessRuleException.class, e -> {
                    assertThat(e.getCode()).isEqualTo("MSG48");
                    assertThat(e.getParams()).containsEntry("tracker_name", "Jira");
                });
        verifyNoInteractions(tracker, audit, transactionManager, syncRequests);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("failedJiraLookupCases")
    void refusesFailedJiraLookupOnActivate_AC_014_6(
            Outcome outcome,
            Class<? extends RuntimeException> expectedType,
            String expectedCode,
            Map<String, Object> expectedParams) {
        given(settings.findDetailByJiraProjectKey("OPS")).willReturn(Optional.empty());
        given(tracker.findProject("OPS")).willReturn(TrackerProjectLookup.failed(outcome));

        assertThatThrownBy(() -> service.activateProject(new ActivateProjectRequest("OPS")))
                .isInstanceOf(expectedType)
                .extracting("code", "params")
                .containsExactly(expectedCode, expectedParams);
        verifyNoInteractions(audit, transactionManager, syncRequests);
    }

    private static Stream<Arguments> failedJiraLookupCases() {
        return Stream.of(
                Arguments.of(Outcome.NOT_FOUND, BusinessRuleException.class, "MSG48", Map.of("tracker_name", "Jira")),
                Arguments.of(Outcome.DENIED, BusinessRuleException.class, "MSG48", Map.of("tracker_name", "Jira")),
                Arguments.of(Outcome.UNAVAILABLE, ProjectTrackerUnavailableException.class, "MSG06", Map.of()));
    }

    @Test
    void refusesAlreadyActiveKeyOnActivateBeforeCallingJira_AC_014_6() {
        given(settings.findDetailByJiraProjectKey("OPS"))
                .willReturn(Optional.of(detail(PROJ_ACTIVE, "OPS", ProjectStatus.ACTIVE, DEPT_OPS, "Operations")));

        assertThatThrownBy(() -> service.activateProject(new ActivateProjectRequest("OPS")))
                .isInstanceOfSatisfying(BusinessRuleException.class, e -> assertThat(e.getCode())
                        .isEqualTo("MSG_NEW_PI_7"));
        verifyNoInteractions(tracker, audit, transactionManager, syncRequests);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("activationConflictCases")
    void mapsActivationConflictsAndCanonicalCollisionsToMsgNewPi7_AC_014_6_AC_014_7_W_E1_W_E2(
            String scenario, String requestedKey, Consumer<ProjectSiteServiceImplTest> setup) {
        setup.accept(this);

        assertThatThrownBy(() -> service.activateProject(new ActivateProjectRequest(requestedKey)))
                .isInstanceOfSatisfying(BusinessRuleException.class, e -> assertThat(e.getCode())
                        .isEqualTo("MSG_NEW_PI_7"));
        verifyNoInteractions(audit, syncRequests);
    }

    private static Stream<Arguments> activationConflictCases() {
        return Stream.of(
                Arguments.of("lost insert race", "OPS", (Consumer<ProjectSiteServiceImplTest>) test -> {
                    given(test.settings.findDetailByJiraProjectKey("OPS")).willReturn(Optional.empty());
                    given(test.tracker.findProject("OPS")).willReturn(TrackerProjectLookup.found("OPS", List.of()));
                    given(test.settings.insertActivatedProject("OPS")).willReturn(Optional.empty());
                }),
                Arguments.of(
                        "canonical DuplicateKeyException on reactivate", "OLD", (Consumer<ProjectSiteServiceImplTest>)
                                test -> {
                                    ProjectDetailRow removed =
                                            detail(PROJ_REMOVED, "OLD", ProjectStatus.REMOVED, DEPT_OPS, "Operations");
                                    given(test.settings.findDetailByJiraProjectKey("OLD"))
                                            .willReturn(Optional.of(removed));
                                    given(test.tracker.findProject("OLD"))
                                            .willReturn(TrackerProjectLookup.found("NEWKEY", List.of()));
                                    given(test.settings.findDetailByJiraProjectKey("NEWKEY"))
                                            .willReturn(Optional.empty());
                                    given(test.settings.findDetailByProjectId(PROJ_REMOVED))
                                            .willReturn(Optional.of(removed));
                                    given(test.settings.reactivateProject(PROJ_REMOVED, "NEWKEY"))
                                            .willThrow(new DuplicateKeyException(
                                                    "duplicate key violates \"uq_project_jira_key\""));
                                }),
                Arguments.of(
                        "lost reactivate race returning zero", "OLD", (Consumer<ProjectSiteServiceImplTest>) test -> {
                            ProjectDetailRow removed =
                                    detail(PROJ_REMOVED, "OLD", ProjectStatus.REMOVED, DEPT_OPS, "Operations");
                            given(test.settings.findDetailByJiraProjectKey("OLD"))
                                    .willReturn(Optional.of(removed));
                            given(test.tracker.findProject("OLD"))
                                    .willReturn(TrackerProjectLookup.found("NEWKEY", List.of()));
                            given(test.settings.findDetailByJiraProjectKey("NEWKEY"))
                                    .willReturn(Optional.empty());
                            given(test.settings.findDetailByProjectId(PROJ_REMOVED))
                                    .willReturn(Optional.of(removed));
                            given(test.settings.reactivateProject(PROJ_REMOVED, "NEWKEY"))
                                    .willReturn(0);
                        }),
                Arguments.of("canonical key already active", "OLD", (Consumer<ProjectSiteServiceImplTest>) test -> {
                    ProjectDetailRow active =
                            detail(PROJ_ACTIVE, "CANON", ProjectStatus.ACTIVE, DEPT_OPS, "Operations");
                    given(test.settings.findDetailByJiraProjectKey("OLD")).willReturn(Optional.empty());
                    given(test.tracker.findProject("OLD")).willReturn(TrackerProjectLookup.found("CANON", List.of()));
                    given(test.settings.findDetailByJiraProjectKey("CANON")).willReturn(Optional.of(active));
                }));
    }

    @Test
    void refusesKeysOfTwoDistinctRemovedProjectsBeforeTheTransaction_AC_014_7() {
        given(settings.findDetailByJiraProjectKey("OLD"))
                .willReturn(Optional.of(detail(PROJ_REMOVED, "OLD", ProjectStatus.REMOVED, DEPT_OPS, "Operations")));
        given(tracker.findProject("OLD")).willReturn(TrackerProjectLookup.found("NEWKEY", List.of()));
        given(settings.findDetailByJiraProjectKey("NEWKEY"))
                .willReturn(Optional.of(
                        detail(PROJ_GONE_REMOVED, "NEWKEY", ProjectStatus.REMOVED, DEPT_OPS, "Operations")));

        assertThatThrownBy(() -> service.activateProject(new ActivateProjectRequest("OLD")))
                .isInstanceOfSatisfying(BusinessRuleException.class, e -> assertThat(e.getCode())
                        .isEqualTo("MSG_NEW_PI_7"));
        verifyNoInteractions(transactionManager, audit, syncRequests);
    }

    @Test
    void rethrowsUnrelatedDuplicateKeyExceptionOnActivate_AC_014_7() {
        DuplicateKeyException error = new DuplicateKeyException("duplicate key violates \"other_constraint\"");
        given(settings.findDetailByJiraProjectKey("OPS")).willReturn(Optional.empty());
        given(tracker.findProject("OPS")).willReturn(TrackerProjectLookup.found("OPS", List.of()));
        given(settings.insertActivatedProject("OPS")).willThrow(error);

        assertThatThrownBy(() -> service.activateProject(new ActivateProjectRequest("OPS")))
                .isSameAs(error);
        verifyNoInteractions(audit, syncRequests);
    }

    @Test
    void deactivatesActiveProjectAndAuditsWithoutCallingJiraOrSync_AC_016_1() {
        ProjectDetailRow active = detail(PROJ_ACTIVE, "OPS", ProjectStatus.ACTIVE, DEPT_OPS, "Operations");
        ProjectDetailRow removed = detail(PROJ_ACTIVE, "OPS", ProjectStatus.REMOVED, DEPT_OPS, "Operations");
        given(settings.findDetailByProjectId(PROJ_ACTIVE))
                .willReturn(Optional.of(active), Optional.of(active), Optional.of(removed));
        given(settings.deactivateProject(PROJ_ACTIVE)).willReturn(1);
        given(people.projectManagers(PROJ_ACTIVE)).willReturn(Set.of(PM_ALICE));
        given(people.departmentsOf(PM_ALICE))
                .willReturn(Optional.of(new PersonDepartments(
                        PM_ALICE, "Alice Nguyen", List.of(new DepartmentRef(DEPT_OPS, "Operations")))));

        SiteProjectRow result = service.deactivateProject(PROJ_ACTIVE);

        assertThat(result.state()).isEqualTo(State.REMOVED);
        assertThat(result.projectId()).isEqualTo(PROJ_ACTIVE);
        assertThat(result.departmentName()).isEqualTo("Operations");
        assertThat(result.projectManagers()).containsExactly("Alice Nguyen");
        assertThat(result.waitingReason()).isNull();
        verify(audit)
                .record(
                        AuditAction.TRACKER_CONFIGURATION_CHANGE,
                        "PROJECT",
                        PROJ_ACTIVE,
                        Map.of("operation", "DEACTIVATE", "jiraProjectKey", "OPS"));
        verifyNoInteractions(tracker, syncRequests);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("deactivateRefusalCases")
    void refusesDeactivateWhenUnknownAlreadyRemovedOrRaceLost_AC_016_2(
            String scenario,
            UUID projectId,
            Consumer<ProjectSiteServiceImplTest> setup,
            Class<? extends RuntimeException> expectedType,
            String expectedCode) {
        setup.accept(this);

        assertThatThrownBy(() -> service.deactivateProject(projectId))
                .isInstanceOf(expectedType)
                .extracting("code")
                .isEqualTo(expectedCode);
        verifyNoInteractions(audit, tracker, syncRequests);
    }

    private static Stream<Arguments> deactivateRefusalCases() {
        return Stream.of(
                Arguments.of(
                        "already removed",
                        PROJ_REMOVED,
                        (Consumer<ProjectSiteServiceImplTest>) test -> {
                            ProjectDetailRow removed =
                                    detail(PROJ_REMOVED, "OLD", ProjectStatus.REMOVED, DEPT_OPS, "Operations");
                            given(test.settings.findDetailByProjectId(PROJ_REMOVED))
                                    .willReturn(Optional.of(removed));
                        },
                        BusinessRuleException.class,
                        "MSG06"),
                Arguments.of(
                        "unknown project",
                        PROJ_GONE_ACTIVE,
                        (Consumer<ProjectSiteServiceImplTest>)
                                test -> given(test.settings.findDetailByProjectId(PROJ_GONE_ACTIVE))
                                        .willReturn(Optional.empty()),
                        NotFoundException.class,
                        "MSG04"),
                Arguments.of(
                        "concurrent deactivation race returning zero",
                        PROJ_ACTIVE,
                        (Consumer<ProjectSiteServiceImplTest>) test -> {
                            ProjectDetailRow active =
                                    detail(PROJ_ACTIVE, "OPS", ProjectStatus.ACTIVE, DEPT_OPS, "Operations");
                            given(test.settings.findDetailByProjectId(PROJ_ACTIVE))
                                    .willReturn(Optional.of(active));
                            given(test.settings.deactivateProject(PROJ_ACTIVE)).willReturn(0);
                        },
                        BusinessRuleException.class,
                        "MSG06"));
    }

    private static ProjectDetailRow detail(
            UUID id, String key, ProjectStatus status, UUID departmentId, String departmentName) {
        ProjectSettingsRow row = new ProjectSettingsRow(
                id, status, departmentId, true, null, false, 8, 16, null, null, null, null, null);
        return new ProjectDetailRow(row, key, departmentName, 3);
    }
}
