package vn.tsolve.project.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.lang.reflect.Method;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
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
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.LoggerFactory;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import vn.tsolve.common.event.JiraSyncFinished;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.notification.dto.NotificationTarget;
import vn.tsolve.notification.dto.NotificationTargetType;
import vn.tsolve.notification.dto.NotificationType;
import vn.tsolve.notification.service.NotificationService;
import vn.tsolve.platform.service.TenantAuditLog;
import vn.tsolve.project.entity.ProjectStatus;
import vn.tsolve.project.repository.ProjectSettingsRepository;
import vn.tsolve.project.repository.ProjectSettingsRepository.ProjectDetailRow;
import vn.tsolve.project.repository.ProjectSettingsRepository.ProjectSettingsRow;
import vn.tsolve.project.repository.ProjectSyncOutcomeRepository;
import vn.tsolve.project.service.ProjectPeople;
import vn.tsolve.tracker.dto.TrackerProjectList;
import vn.tsolve.tracker.dto.TrackerProjectLookup.Outcome;
import vn.tsolve.tracker.dto.TrackerProjectRef;
import vn.tsolve.tracker.service.TrackerProjectService;

@ExtendWith(MockitoExtension.class)
class ProjectSyncListenerTest {
    private static final UUID WORKSPACE = new UUID(542, 1);
    private static final UUID RUN_ID = new UUID(542, 2);
    private static final UUID PROJECT_A = new UUID(542, 101);
    private static final UUID PROJECT_B = new UUID(542, 102);
    private static final UUID PROJECT_C = new UUID(542, 103);
    private static final UUID DEPT_A = new UUID(542, 201);
    private static final UUID DEPT_B = new UUID(542, 202);
    private static final UUID PM_A = new UUID(542, 301);
    private static final UUID PM_B = new UUID(542, 302);
    private static final UUID STALE_RESOLVER = new UUID(542, 401);
    private static final UUID ACTIVE_RESOLVER = new UUID(542, 402);
    private static final Instant NOW = Instant.parse("2026-12-14T08:30:00Z");
    private static final TrackerProjectList FOUND_PROJECTS =
            TrackerProjectList.found(List.of(new TrackerProjectRef("OPS", "Operations", null, null)));

    @Mock
    private TenantContext tenantContext;

    @Mock
    private TrackerProjectService trackerProjects;

    @Mock
    private ProjectSettingsRepository settings;

    @Mock
    private DepartmentDecider departmentDecider;

    @Mock
    private ProjectPeople people;

    @Mock
    private TenantAuditLog auditLog;

    @Mock
    private NotificationService notificationService;

    @Mock
    private PlatformTransactionManager transactionManager;

    @Mock
    private TransactionStatus transactionStatus;

    @Mock
    private ProjectSyncOutcomeRepository outcomes;

    private Logger listenerLogger;
    private ListAppender<ILoggingEvent> logAppender;
    private ProjectSyncListener listener;

    @BeforeEach
    void setUp() {
        listenerLogger = (Logger) LoggerFactory.getLogger(ProjectSyncListener.class);
        logAppender = new ListAppender<>();
        logAppender.start();
        listenerLogger.addAppender(logAppender);

        doAnswer(invocation -> {
                    Runnable action = invocation.getArgument(1);
                    action.run();
                    return null;
                })
                .when(tenantContext)
                .runIn(eq(WORKSPACE), any(Runnable.class));
        lenient().when(transactionManager.getTransaction(any())).thenReturn(transactionStatus);

        listener = new ProjectSyncListener(
                tenantContext,
                trackerProjects,
                settings,
                departmentDecider,
                people,
                auditLog,
                notificationService,
                transactionManager,
                outcomes,
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @AfterEach
    void tearDown() {
        listenerLogger.detachAppender(logAppender);
    }

    @Test
    void updatesDepartmentRecordsAuditAndStoresSuccessTime_AC_015_1_AC_015_3_AC_015_10() {
        given(trackerProjects.listProjects()).willReturn(FOUND_PROJECTS);
        given(settings.findActive()).willReturn(List.of(activeRow(PROJECT_A, null, null)));
        given(departmentDecider.decide(PROJECT_A, null)).willReturn(Optional.of(DEPT_A));
        given(settings.updateDepartment(PROJECT_A, null, DEPT_A)).willReturn(1);

        listener.onJiraSyncFinished(new JiraSyncFinished(WORKSPACE, RUN_ID));

        Map<String, Object> expectedDetail = departmentDetail(PROJECT_A, null, DEPT_A);
        InOrder order = inOrder(trackerProjects, transactionManager, settings, auditLog);
        order.verify(trackerProjects).listProjects();
        order.verify(transactionManager).getTransaction(any());
        order.verify(settings).updateDepartment(PROJECT_A, null, DEPT_A);
        order.verify(transactionManager).commit(transactionStatus);
        order.verify(auditLog).record("TRACKER_CONFIGURATION_CHANGE", "Jira sync", expectedDetail);
        verify(transactionManager, times(1)).getTransaction(any());
        verify(outcomes).recordSuccess(NOW); // AC-015.10
        verify(outcomes, never()).recordFailure(any());
        verifyNoInteractions(notificationService);
        assertThat(logsAt(Level.INFO)).singleElement().satisfies(event -> assertThat(event.getFormattedMessage())
                .contains(WORKSPACE.toString()));
    }

    @Test
    void matchesCategoriesByJiraKeyAndClearsStaleDepartment_AC_015_1_AC_015_3_BUG_666() {
        given(trackerProjects.listProjects())
                .willReturn(TrackerProjectList.found(List.of(
                        new TrackerProjectRef("SUP", "Support", null, null),
                        new TrackerProjectRef("OPS", "Operations", "42", "Services"))));
        given(settings.findActive())
                .willReturn(List.of(activeRow(PROJECT_A, DEPT_B, null), activeRow(PROJECT_B, DEPT_A, null)));
        given(departmentDecider.decide(PROJECT_A, "42")).willReturn(Optional.of(DEPT_A));
        given(departmentDecider.decide(PROJECT_B, null)).willReturn(Optional.empty());
        given(settings.updateDepartment(PROJECT_A, DEPT_B, DEPT_A)).willReturn(1);
        given(settings.updateDepartment(PROJECT_B, DEPT_A, null)).willReturn(1);

        listener.onJiraSyncFinished(new JiraSyncFinished(WORKSPACE, RUN_ID));

        verify(settings).updateDepartment(PROJECT_A, DEPT_B, DEPT_A);
        verify(settings).updateDepartment(PROJECT_B, DEPT_A, null);
        verify(auditLog)
                .record("TRACKER_CONFIGURATION_CHANGE", "Jira sync", departmentDetail(PROJECT_A, DEPT_B, DEPT_A));
        verify(auditLog).record("TRACKER_CONFIGURATION_CHANGE", "Jira sync", departmentDetail(PROJECT_B, DEPT_A, null));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("noDepartmentChangeCases")
    void skipsWriteAndAuditWhenNoDepartmentChanges_AC_015_2_AC_015_3(
            String scenario, Consumer<ProjectSyncListenerTest> setup) {
        setup.accept(this);

        listener.onJiraSyncFinished(new JiraSyncFinished(WORKSPACE, RUN_ID));

        verify(settings, never()).updateDepartment(any(), any(), any());
        verify(settings, never()).clearDefaultResolver(any(), any());
        verifyNoInteractions(auditLog, notificationService, transactionManager);
    }

    private static Stream<Arguments> noDepartmentChangeCases() {
        return Stream.of(
                Arguments.of("keeps stored department when Jira is unavailable", (Consumer<ProjectSyncListenerTest>)
                        test -> {
                            given(test.trackerProjects.listProjects())
                                    .willReturn(TrackerProjectList.failed(Outcome.UNAVAILABLE));
                            given(test.settings.findActive()).willReturn(List.of(activeRow(PROJECT_A, DEPT_A, null)));
                        }),
                Arguments.of("decided department matches stored", (Consumer<ProjectSyncListenerTest>) test -> {
                    given(test.trackerProjects.listProjects()).willReturn(FOUND_PROJECTS);
                    given(test.settings.findActive())
                            .willReturn(List.of(activeRow(PROJECT_A, DEPT_A, null), activeRow(PROJECT_B, null, null)));
                    given(test.departmentDecider.decide(PROJECT_A, null)).willReturn(Optional.of(DEPT_A));
                    given(test.departmentDecider.decide(PROJECT_B, null)).willReturn(Optional.empty());
                }));
    }

    @ParameterizedTest
    @EnumSource(
            value = Outcome.class,
            names = {"DENIED", "UNAVAILABLE"})
    void keepsDepartmentsStoresFailureTimeAndStillClearsDefaultResolverWhenJiraFails_AC_015_4_AC_015_10_AC_020_3(
            Outcome failureOutcome) {
        given(trackerProjects.listProjects()).willReturn(TrackerProjectList.failed(failureOutcome));
        given(settings.findActive()).willReturn(List.of(activeRow(PROJECT_A, DEPT_A, STALE_RESOLVER)));
        given(people.resolvers(PROJECT_A)).willReturn(Set.of(ACTIVE_RESOLVER));
        given(settings.clearDefaultResolver(PROJECT_A, STALE_RESOLVER)).willReturn(1);
        given(settings.findJiraProjectKey(PROJECT_A)).willReturn(Optional.of("OPS"));
        given(people.projectManagers(PROJECT_A)).willReturn(Set.of(PM_A));

        listener.onJiraSyncFinished(new JiraSyncFinished(WORKSPACE, RUN_ID));

        verifyNoInteractions(departmentDecider);
        verify(outcomes).recordFailure(NOW); // AC-015.10
        verify(outcomes, never()).recordSuccess(any());
        verify(settings, never()).updateDepartment(any(), any(), any());
        verify(settings).clearDefaultResolver(PROJECT_A, STALE_RESOLVER);
        verify(auditLog)
                .record("TRACKER_CONFIGURATION_CHANGE", "Jira sync", clearedResolverDetail(PROJECT_A, STALE_RESOLVER));
        verify(notificationService)
                .notify(
                        Set.of(PM_A),
                        NotificationType.DEFAULT_RESOLVER_CLEARED,
                        new NotificationTarget(
                                NotificationTargetType.PROJECT, PROJECT_A.toString(), "OPS", null, null, null),
                        ProjectSyncListener.DEFAULT_RESOLVER_CLEARED_TEXT,
                        RUN_ID + ":" + PROJECT_A);
        assertThat(logsAt(Level.WARN)).singleElement().satisfies(event -> {
            assertThat(event.getFormattedMessage())
                    .contains(WORKSPACE.toString())
                    .doesNotContain(PROJECT_A.toString(), STALE_RESOLVER.toString(), failureOutcome.name());
            assertThat(event.getThrowableProxy()).isNull();
        });
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("clearedResolverTitleCases")
    void clearsStaleDefaultResolverAuditsAndNotifiesProjectManagersAfterCommit_AC_020_3(
            String scenario, Optional<String> jiraKey, String expectedTitle) {
        given(trackerProjects.listProjects()).willReturn(FOUND_PROJECTS);
        given(settings.findActive())
                .willReturn(List.of(
                        activeRow(PROJECT_A, DEPT_A, STALE_RESOLVER), activeRow(PROJECT_B, DEPT_B, ACTIVE_RESOLVER)));
        given(departmentDecider.decide(PROJECT_A, null)).willReturn(Optional.of(DEPT_A));
        given(departmentDecider.decide(PROJECT_B, null)).willReturn(Optional.of(DEPT_B));
        given(people.resolvers(PROJECT_A)).willReturn(Set.of(ACTIVE_RESOLVER));
        given(people.resolvers(PROJECT_B)).willReturn(Set.of(ACTIVE_RESOLVER));
        given(settings.clearDefaultResolver(PROJECT_A, STALE_RESOLVER)).willReturn(1);
        given(settings.findJiraProjectKey(PROJECT_A)).willReturn(jiraKey);
        given(people.projectManagers(PROJECT_A)).willReturn(Set.of(PM_A, PM_B));

        listener.onJiraSyncFinished(new JiraSyncFinished(WORKSPACE, RUN_ID));

        NotificationTarget expectedTarget = new NotificationTarget(
                NotificationTargetType.PROJECT, PROJECT_A.toString(), expectedTitle, null, null, null);
        InOrder order = inOrder(trackerProjects, transactionManager, settings, auditLog, notificationService);
        order.verify(trackerProjects).listProjects();
        order.verify(transactionManager).getTransaction(any());
        order.verify(settings).clearDefaultResolver(PROJECT_A, STALE_RESOLVER);
        order.verify(transactionManager).commit(transactionStatus);
        order.verify(auditLog)
                .record("TRACKER_CONFIGURATION_CHANGE", "Jira sync", clearedResolverDetail(PROJECT_A, STALE_RESOLVER));
        order.verify(notificationService)
                .notify(
                        Set.of(PM_A, PM_B),
                        NotificationType.DEFAULT_RESOLVER_CLEARED,
                        expectedTarget,
                        ProjectSyncListener.DEFAULT_RESOLVER_CLEARED_TEXT,
                        RUN_ID + ":" + PROJECT_A);
        verify(settings, never()).clearDefaultResolver(eq(PROJECT_B), any());
    }

    private static Stream<Arguments> clearedResolverTitleCases() {
        return Stream.of(
                Arguments.of("uses Jira key when non-blank", Optional.of("OPS"), "OPS"),
                Arguments.of(
                        "falls back to project id when Jira key is blank", Optional.of("   "), PROJECT_A.toString()));
    }

    @Test
    void skipsNotificationWhenClearRaceLostOrNoProjectManagersExist_AC_020_3() {
        given(trackerProjects.listProjects()).willReturn(FOUND_PROJECTS);
        given(settings.findActive())
                .willReturn(List.of(
                        activeRow(PROJECT_A, DEPT_A, STALE_RESOLVER), activeRow(PROJECT_B, DEPT_B, STALE_RESOLVER)));
        given(departmentDecider.decide(PROJECT_A, null)).willReturn(Optional.of(DEPT_A));
        given(departmentDecider.decide(PROJECT_B, null)).willReturn(Optional.of(DEPT_B));
        given(people.resolvers(PROJECT_A)).willReturn(Set.of());
        given(people.resolvers(PROJECT_B)).willReturn(Set.of());
        given(settings.clearDefaultResolver(PROJECT_A, STALE_RESOLVER)).willReturn(0);
        given(settings.clearDefaultResolver(PROJECT_B, STALE_RESOLVER)).willReturn(1);
        given(settings.findJiraProjectKey(PROJECT_B)).willReturn(Optional.of("SUP"));
        given(people.projectManagers(PROJECT_B)).willReturn(Set.of());

        listener.onJiraSyncFinished(new JiraSyncFinished(WORKSPACE, RUN_ID));

        verify(settings, never()).findJiraProjectKey(PROJECT_A);
        verify(auditLog, never())
                .record(anyString(), anyString(), eq(clearedResolverDetail(PROJECT_A, STALE_RESOLVER)));
        verify(auditLog)
                .record("TRACKER_CONFIGURATION_CHANGE", "Jira sync", clearedResolverDetail(PROJECT_B, STALE_RESOLVER));
        verifyNoInteractions(notificationService);
    }

    @Test
    void logsProjectIdOnlyAndContinuesNotifyingOtherProjectsWhenNotifyThrows_AC_020_4() {
        given(trackerProjects.listProjects()).willReturn(FOUND_PROJECTS);
        given(settings.findActive())
                .willReturn(List.of(
                        activeRow(PROJECT_A, DEPT_A, STALE_RESOLVER), activeRow(PROJECT_B, DEPT_B, STALE_RESOLVER)));
        given(departmentDecider.decide(PROJECT_A, null)).willReturn(Optional.of(DEPT_A));
        given(departmentDecider.decide(PROJECT_B, null)).willReturn(Optional.of(DEPT_B));
        given(people.resolvers(PROJECT_A)).willReturn(Set.of());
        given(people.resolvers(PROJECT_B)).willReturn(Set.of());
        given(settings.clearDefaultResolver(PROJECT_A, STALE_RESOLVER)).willReturn(1);
        given(settings.clearDefaultResolver(PROJECT_B, STALE_RESOLVER)).willReturn(1);
        given(settings.findJiraProjectKey(PROJECT_A)).willReturn(Optional.of("OPS"));
        given(settings.findJiraProjectKey(PROJECT_B)).willReturn(Optional.of("SUP"));
        given(people.projectManagers(PROJECT_A)).willReturn(Set.of(PM_A));
        given(people.projectManagers(PROJECT_B)).willReturn(Set.of(PM_B));
        doThrow(new IllegalStateException("notification failed for pm@secret.test"))
                .when(notificationService)
                .notify(
                        eq(Set.of(PM_A)),
                        eq(NotificationType.DEFAULT_RESOLVER_CLEARED),
                        any(),
                        anyString(),
                        eq(RUN_ID + ":" + PROJECT_A));

        assertThatCode(() -> listener.onJiraSyncFinished(new JiraSyncFinished(WORKSPACE, RUN_ID)))
                .doesNotThrowAnyException();

        verify(transactionManager, times(1)).getTransaction(any());
        verify(transactionManager, times(1)).commit(transactionStatus);
        verify(settings).clearDefaultResolver(PROJECT_A, STALE_RESOLVER);
        verify(settings).clearDefaultResolver(PROJECT_B, STALE_RESOLVER);
        verify(notificationService)
                .notify(
                        Set.of(PM_B),
                        NotificationType.DEFAULT_RESOLVER_CLEARED,
                        new NotificationTarget(
                                NotificationTargetType.PROJECT, PROJECT_B.toString(), "SUP", null, null, null),
                        ProjectSyncListener.DEFAULT_RESOLVER_CLEARED_TEXT,
                        RUN_ID + ":" + PROJECT_B);
        assertThat(logsAt(Level.WARN)).singleElement().satisfies(event -> {
            assertThat(event.getFormattedMessage())
                    .contains(PROJECT_A.toString())
                    .doesNotContain("pm@secret.test", PROJECT_B.toString(), STALE_RESOLVER.toString());
            assertThat(event.getThrowableProxy()).isNull();
        });
    }

    @Test
    void readsOnlyActiveRowsLeavingRemovedProjectsUntouchedAndBindsAfterCommit_AC_015_1_AC_020_3() throws Exception {
        given(trackerProjects.listProjects()).willReturn(FOUND_PROJECTS);
        given(settings.findActive()).willReturn(List.of());

        listener.onJiraSyncFinished(new JiraSyncFinished(WORKSPACE, RUN_ID));

        verify(settings).findActive();
        verify(settings, never()).findByProjectId(any());
        verifyNoInteractions(departmentDecider, people, auditLog, notificationService, transactionManager);

        Method handler = ProjectSyncListener.class.getMethod("onJiraSyncFinished", JiraSyncFinished.class);
        TransactionalEventListener annotation = handler.getAnnotation(TransactionalEventListener.class);
        assertThat(annotation).isNotNull();
        assertThat(annotation.phase()).isEqualTo(TransactionPhase.AFTER_COMMIT);
        assertThat(annotation.fallbackExecution()).isTrue();
    }

    @Test
    void appliesDepartmentAndResolverChangesAcrossProjectsInOneTransaction_AC_015_1_AC_015_3_AC_020_3() {
        given(trackerProjects.listProjects()).willReturn(FOUND_PROJECTS);
        given(settings.findActive())
                .willReturn(List.of(activeRow(PROJECT_A, null, STALE_RESOLVER), activeRow(PROJECT_B, DEPT_A, null)));
        given(departmentDecider.decide(PROJECT_A, null)).willReturn(Optional.of(DEPT_A));
        given(departmentDecider.decide(PROJECT_B, null)).willReturn(Optional.of(DEPT_B));
        given(people.resolvers(PROJECT_A)).willReturn(Set.of());
        given(settings.updateDepartment(PROJECT_A, null, DEPT_A)).willReturn(1);
        given(settings.updateDepartment(PROJECT_B, DEPT_A, DEPT_B)).willReturn(1);
        given(settings.clearDefaultResolver(PROJECT_A, STALE_RESOLVER)).willReturn(1);
        given(settings.findJiraProjectKey(PROJECT_A)).willReturn(Optional.of("OPS"));
        given(people.projectManagers(PROJECT_A)).willReturn(Set.of(PM_A));

        listener.onJiraSyncFinished(new JiraSyncFinished(WORKSPACE, RUN_ID));

        verify(transactionManager, times(1)).getTransaction(any());
        verify(transactionManager, times(1)).commit(transactionStatus);
        verify(auditLog).record("TRACKER_CONFIGURATION_CHANGE", "Jira sync", departmentDetail(PROJECT_A, null, DEPT_A));
        verify(auditLog)
                .record("TRACKER_CONFIGURATION_CHANGE", "Jira sync", departmentDetail(PROJECT_B, DEPT_A, DEPT_B));
        verify(auditLog)
                .record("TRACKER_CONFIGURATION_CHANGE", "Jira sync", clearedResolverDetail(PROJECT_A, STALE_RESOLVER));
        verify(notificationService, times(1))
                .notify(
                        eq(Set.of(PM_A)),
                        eq(NotificationType.DEFAULT_RESOLVER_CLEARED),
                        any(),
                        eq(ProjectSyncListener.DEFAULT_RESOLVER_CLEARED_TEXT),
                        eq(RUN_ID + ":" + PROJECT_A));
    }

    @Test
    void rollsBackAndRecordsNoAuditWhenSecondDepartmentUpdateThrows_AC_015_3() {
        given(trackerProjects.listProjects()).willReturn(FOUND_PROJECTS);
        given(settings.findActive())
                .willReturn(List.of(activeRow(PROJECT_A, null, null), activeRow(PROJECT_B, DEPT_A, null)));
        given(departmentDecider.decide(PROJECT_A, null)).willReturn(Optional.of(DEPT_A));
        given(departmentDecider.decide(PROJECT_B, null)).willReturn(Optional.of(DEPT_B));
        given(settings.updateDepartment(PROJECT_A, null, DEPT_A)).willReturn(1);
        given(settings.updateDepartment(PROJECT_B, DEPT_A, DEPT_B))
                .willThrow(new IllegalStateException("write failed"));

        assertThatThrownBy(() -> listener.onJiraSyncFinished(new JiraSyncFinished(WORKSPACE, RUN_ID)))
                .isInstanceOf(IllegalStateException.class);

        verify(transactionManager).rollback(transactionStatus);
        verify(transactionManager, never()).commit(any());
        verifyNoInteractions(auditLog, notificationService, outcomes);
    }

    @Test
    void recordsAuditsAfterCommitOnlyForChangedRowsAndContinuesOnAuditFailure_AC_015_3() {
        given(trackerProjects.listProjects()).willReturn(FOUND_PROJECTS);
        given(settings.findActive())
                .willReturn(List.of(
                        activeRow(PROJECT_A, null, null),
                        activeRow(PROJECT_B, DEPT_A, null),
                        activeRow(PROJECT_C, null, null)));
        given(departmentDecider.decide(PROJECT_A, null)).willReturn(Optional.of(DEPT_A));
        given(departmentDecider.decide(PROJECT_B, null)).willReturn(Optional.of(DEPT_B));
        given(departmentDecider.decide(PROJECT_C, null)).willReturn(Optional.of(DEPT_B));
        given(settings.updateDepartment(PROJECT_A, null, DEPT_A)).willReturn(1);
        given(settings.updateDepartment(PROJECT_B, DEPT_A, DEPT_B)).willReturn(0);
        given(settings.updateDepartment(PROJECT_C, null, DEPT_B)).willReturn(1);
        doThrow(new IllegalStateException("audit failed for secret@example.test"))
                .when(auditLog)
                .record("TRACKER_CONFIGURATION_CHANGE", "Jira sync", departmentDetail(PROJECT_A, null, DEPT_A));

        assertThatCode(() -> listener.onJiraSyncFinished(new JiraSyncFinished(WORKSPACE, RUN_ID)))
                .doesNotThrowAnyException();

        InOrder order = inOrder(transactionManager, settings, auditLog);
        order.verify(transactionManager).getTransaction(any());
        order.verify(settings).updateDepartment(PROJECT_A, null, DEPT_A);
        order.verify(settings).updateDepartment(PROJECT_B, DEPT_A, DEPT_B);
        order.verify(settings).updateDepartment(PROJECT_C, null, DEPT_B);
        order.verify(transactionManager).commit(transactionStatus);
        order.verify(auditLog)
                .record("TRACKER_CONFIGURATION_CHANGE", "Jira sync", departmentDetail(PROJECT_A, null, DEPT_A));
        order.verify(auditLog)
                .record("TRACKER_CONFIGURATION_CHANGE", "Jira sync", departmentDetail(PROJECT_C, null, DEPT_B));
        verify(auditLog, never()).record(anyString(), anyString(), eq(departmentDetail(PROJECT_B, DEPT_A, DEPT_B)));
        assertThat(logsAt(Level.ERROR)).singleElement().satisfies(event -> {
            assertThat(event.getFormattedMessage())
                    .contains(PROJECT_A.toString())
                    .doesNotContain("secret@example.test", PROJECT_B.toString(), PROJECT_C.toString());
            assertThat(event.getThrowableProxy()).isNull();
        });
    }

    @Test
    void logsWorkspaceIdOnlyAndReturnsWhenReadAndDecidePhaseThrows_AC_015_4() {
        given(trackerProjects.listProjects()).willReturn(FOUND_PROJECTS);
        given(settings.findActive()).willThrow(new IllegalStateException("db error carrying secret@example.test"));

        assertThatCode(() -> listener.onJiraSyncFinished(new JiraSyncFinished(WORKSPACE, RUN_ID)))
                .doesNotThrowAnyException();

        verifyNoInteractions(departmentDecider, people, auditLog, notificationService, transactionManager, outcomes);
        assertThat(logsAt(Level.ERROR)).singleElement().satisfies(event -> {
            assertThat(event.getFormattedMessage())
                    .isEqualTo("Jira sync reconciliation failed for workspace " + WORKSPACE);
            assertThat(event.getThrowableProxy()).isNull();
        });
    }

    @Test
    void logsWorkspaceIdOnlyAndKeepsThePassWhenStoringTheResultFails_AC_015_10() {
        given(trackerProjects.listProjects()).willReturn(FOUND_PROJECTS);
        given(settings.findActive()).willReturn(List.of(activeRow(PROJECT_A, null, null)));
        given(departmentDecider.decide(PROJECT_A, null)).willReturn(Optional.of(DEPT_A));
        given(settings.updateDepartment(PROJECT_A, null, DEPT_A)).willReturn(1);
        doThrow(new IllegalStateException("cannot write secret@example.test"))
                .when(outcomes)
                .recordSuccess(NOW);

        assertThatCode(() -> listener.onJiraSyncFinished(new JiraSyncFinished(WORKSPACE, RUN_ID)))
                .doesNotThrowAnyException();

        verify(transactionManager).commit(transactionStatus);
        verify(auditLog).record("TRACKER_CONFIGURATION_CHANGE", "Jira sync", departmentDetail(PROJECT_A, null, DEPT_A));
        assertThat(logsAt(Level.WARN)).singleElement().satisfies(event -> {
            assertThat(event.getFormattedMessage())
                    .contains(WORKSPACE.toString())
                    .doesNotContain("secret@example.test", PROJECT_A.toString());
            assertThat(event.getThrowableProxy()).isNull();
        });
    }

    private List<ILoggingEvent> logsAt(Level level) {
        return logAppender.list.stream()
                .filter(event -> event.getLevel() == level)
                .toList();
    }

    private static ProjectDetailRow activeRow(UUID id, UUID dept, UUID resolver) {
        String key = Map.of(PROJECT_A, "OPS", PROJECT_B, "SUP", PROJECT_C, "HR").get(id);
        ProjectSettingsRow row = new ProjectSettingsRow(
                id, ProjectStatus.ACTIVE, dept, true, null, false, 8, 16, resolver, null, null, null, null);
        return new ProjectDetailRow(row, key, null, 3);
    }

    private static Map<String, Object> departmentDetail(UUID projectId, UUID before, UUID after) {
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("operation", "DEPARTMENT");
        detail.put("projectId", projectId);
        detail.put("before", before);
        detail.put("after", after);
        return detail;
    }

    private static Map<String, Object> clearedResolverDetail(UUID projectId, UUID before) {
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("operation", "DEFAULT_RESOLVER_CLEARED");
        detail.put("projectId", projectId);
        detail.put("before", before);
        return detail;
    }
}
