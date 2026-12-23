package vn.tsolve.analytics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.jobrunr.jobs.annotations.Job;
import org.jobrunr.scheduling.JobRequestScheduler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.web.client.RestClientResponseException;
import vn.tsolve.analytics.repository.DashboardReadModelRepository;
import vn.tsolve.analytics.repository.DashboardReadModelRepository.IssueSnapshot;
import vn.tsolve.analytics.repository.DashboardReadModelRepository.ProjectCursor;
import vn.tsolve.analytics.service.DashboardReadModelService;
import vn.tsolve.analytics.service.impl.DashboardReadModelJob;
import vn.tsolve.analytics.service.impl.DashboardReadModelSchedule;
import vn.tsolve.analytics.service.impl.DashboardReadModelServiceImpl;
import vn.tsolve.analytics.service.port.AssistSettingsHistory;
import vn.tsolve.analytics.service.port.TrackerIssueHistory;
import vn.tsolve.analytics.service.port.TrackerIssueHistory.Issue;
import vn.tsolve.worker.config.JobRunrRuntime;
import vn.tsolve.worker.service.TenantExecutionService;
import vn.tsolve.worker.service.WorkerTenantService;

@ExtendWith(OutputCaptureExtension.class)
class DashboardReadModelJobTest {
    private static final UUID WORKSPACE = UUID.randomUUID();
    private static final UUID APP = UUID.randomUUID();
    private static final UUID OPS = UUID.randomUUID();
    private static final UUID HELP = UUID.randomUUID();
    private static final Instant NOW = Instant.parse("2026-11-07T16:00:00Z");
    private static final Instant PREVIOUS = NOW.minusSeconds(86400);
    private static final Instant BACKFILL = Instant.parse("2025-11-05T17:00:00Z");
    private static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    private final DashboardReadModelRepository repository = mock(DashboardReadModelRepository.class);
    private final PlatformTransactionManager transaction = mock(PlatformTransactionManager.class);
    private final StaticListableBeanFactory beans = new StaticListableBeanFactory();
    private final TrackerIssueHistory tracker = mock(TrackerIssueHistory.class);

    @BeforeEach
    void setUp() {
        beans.addBean("tracker", tracker);
        when(transaction.getTransaction(any())).thenAnswer(call -> new SimpleTransactionStatus());
        when(repository.findActiveProjects()).thenReturn(List.of(new ProjectCursor(APP, "APP", true, PREVIOUS)));
        when(repository.findCountedThrough()).thenReturn(Optional.of(LocalDate.of(2026, 11, 4)));
    }

    @Test
    void registersNightlyDispatchAndRunsActiveWorkspaceInItsTenant_AC_007_1() {
        var tenants = mock(WorkerTenantService.class);
        var runtime = mock(JobRunrRuntime.class);
        var scheduler = mock(JobRequestScheduler.class);
        var execution = mock(TenantExecutionService.class);
        var service = mock(DashboardReadModelService.class);
        when(runtime.scheduler()).thenReturn(scheduler);
        when(tenants.activeWorkspaceIds()).thenReturn(Set.of(WORKSPACE));
        when(tenants.isWorkspaceActive(WORKSPACE)).thenReturn(true);
        doAnswer(call -> {
                    call.<Runnable>getArgument(1).run();
                    return null;
                })
                .when(execution)
                .runInTenant(eq(WORKSPACE), any());
        var dispatch = new DashboardReadModelSchedule.Dispatch();
        var schedule = new DashboardReadModelSchedule(runtime, tenants);
        schedule.register();
        schedule.run(dispatch);
        var refresh = new DashboardReadModelJob.Refresh(WORKSPACE);
        new DashboardReadModelJob(tenants, execution, service).run(refresh);
        assertThat(dispatch.getJobRequestHandler()).isEqualTo(DashboardReadModelSchedule.class);
        assertThat(refresh.getJobRequestHandler()).isEqualTo(DashboardReadModelJob.class);
        verify(scheduler).scheduleRecurrently("analytics-dashboard-read-model", "0 23 * * *", ZONE, dispatch);
        verify(scheduler).enqueue(refresh);
        verify(service).refresh();
    }

    @Test
    void readsIncrementalIssuesMappingResolutionDatesAndRecordingRun_AC_007_2_AC_007_4() {
        when(tracker.issues("APP", PREVIOUS))
                .thenReturn(List.of(
                        new Issue("APP-1", PREVIOUS, NOW, "done", PREVIOUS, "test-reporter"),
                        new Issue("APP-2", PREVIOUS, null, "done", NOW, null),
                        new Issue("APP-3", PREVIOUS, NOW, "in-progress", NOW, null)));
        service().refresh();
        verify(tracker).issues("APP", PREVIOUS);
        verify(repository)
                .storeIssues(
                        APP,
                        List.of(
                                new IssueSnapshot("APP-1", PREVIOUS, NOW, "test-reporter"),
                                new IssueSnapshot("APP-2", PREVIOUS, NOW, null),
                                new IssueSnapshot("APP-3", PREVIOUS, null, null)));
        verify(repository).publishIssues();
        verify(repository).recordRun(APP, NOW, true);
        verify(repository).recordRun(null, NOW, true);
    }

    @Test
    void startsEmptyOrUnrecordedProjectsAtBackfillWindow_AC_007_3() {
        var history = mock(AssistSettingsHistory.class);
        beans.addBean("history", history);
        when(repository.findActiveProjects())
                .thenReturn(List.of(
                        new ProjectCursor(APP, "APP", false, PREVIOUS),
                        new ProjectCursor(OPS, "OPS", false, null),
                        new ProjectCursor(HELP, "HELP", true, null)));
        when(history.firstEnabledAt(APP)).thenReturn(Optional.of(Instant.parse("2025-08-15T00:00:00Z")));
        service().refresh();
        verify(tracker).issues("APP", Instant.parse("2025-05-15T00:00:00Z"));
        verify(tracker).issues("OPS", BACKFILL);
        verify(tracker).issues("HELP", BACKFILL);
    }

    @ParameterizedTest
    @MethodSource("chatbotWindows")
    void countsUncountedChatbotDaysUpToThreeDaysBeforeToday_AC_007_5_AC_007_7(
            Optional<LocalDate> countedThrough,
            int expectedDays,
            List<LocalDate> expectedCounted,
            List<LocalDate> forbiddenDays) {
        when(repository.findCountedThrough()).thenReturn(countedThrough);
        service().refresh();
        verify(repository, times(expectedDays)).countChatbotDay(any(), any(), any());
        expectedCounted.forEach(this::verifyDay);
        forbiddenDays.forEach(day -> verify(repository, never()).countChatbotDay(eq(day), any(), any()));
    }

    @ParameterizedTest
    @MethodSource("trackerFailures")
    void keepsFailedProjectWatermarkLogsSafelyAndStoresOtherProjects_AC_007_8_AC_007_9(
            RuntimeException failure, String expectedLog, String[] forbiddenLogText, CapturedOutput output) {
        when(repository.findActiveProjects())
                .thenReturn(List.of(
                        new ProjectCursor(APP, "APP", true, PREVIOUS), new ProjectCursor(OPS, "OPS", true, PREVIOUS)));
        when(tracker.issues("APP", PREVIOUS)).thenThrow(failure);
        service().refresh();
        verify(repository, never()).storeIssues(eq(APP), any());
        verify(repository).recordRun(APP, NOW, false);
        verify(repository).recordRun(OPS, NOW, true);
        verify(repository).recordRun(null, NOW, false);
        verify(repository, never()).countChatbotDay(any(), any(), any());
        verify(repository, never()).publishIssues();
        assertThat(output.getAll()).contains(expectedLog).doesNotContain(forbiddenLogText);
    }

    @Test
    void recordsFailureWithTheTrackerStandIn_AC_007_8() {
        var empty = new StaticListableBeanFactory();
        service(empty).refresh();
        verify(repository).recordRun(APP, NOW, false);
        verify(repository).recordRun(null, NOW, false);
    }

    @Test
    void propagatesSanitizedWholeRunFailureSoTheWorkerRetries_AC_007_8() throws Exception {
        doThrow(new IllegalStateException("private SQL value")).when(repository).recordRun(null, NOW, true);
        assertThatThrownBy(() -> service().refresh())
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Dashboard read model refresh failed")
                .hasNoCause();
        verify(transaction).rollback(any());
        verify(repository).recordRun(null, NOW, false);
        assertThat(DashboardReadModelJob.class
                        .getMethod("run", DashboardReadModelJob.Refresh.class)
                        .getAnnotation(Job.class)
                        .retries())
                .isPositive();
    }

    @Test
    void propagatesSanitizedFailureWhenRecordingFailureAlsoThrows_AC_007_8(CapturedOutput output) {
        doThrow(new IllegalStateException("private SQL value")).when(repository).recordRun(null, NOW, true);
        doThrow(new IllegalStateException("private recording failure"))
                .when(repository)
                .recordRun(null, NOW, false);
        assertThatThrownBy(() -> service().refresh())
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Dashboard read model refresh failed")
                .hasNoCause();
        verify(transaction, times(2)).rollback(any());
        verify(repository).recordRun(null, NOW, false);
        assertThat(output.getAll())
                .contains("Dashboard failure could not be recorded")
                .doesNotContain("private SQL value", "private recording failure");
    }

    @Test
    void skipsStoringWhenNewerRunExists_AC_007_2(CapturedOutput output) {
        when(repository.hasNewerRun(NOW)).thenReturn(true);
        service().refresh();
        verify(repository).lockRuns();
        verify(repository).hasNewerRun(NOW);
        verify(repository, never()).storeIssues(any(), any());
        verify(repository, never()).recordRun(any(), any(), anyBoolean());
        verify(repository, never()).publishIssues();
        verify(repository, never()).countChatbotDay(any(), any(), any());
        assertThat(output.getAll()).doesNotContain("Dashboard refresh succeeded");
    }

    @Test
    void neverStartsATenantTransactionWhenWorkspaceIsSuspended_AC_007_10() {
        var tenants = mock(WorkerTenantService.class);
        var execution = mock(TenantExecutionService.class);
        var service = mock(DashboardReadModelService.class);
        new DashboardReadModelJob(tenants, execution, service).run(new DashboardReadModelJob.Refresh(WORKSPACE));
        verify(tenants).isWorkspaceActive(WORKSPACE);
        verifyNoInteractions(execution, service);
    }

    private static Stream<Arguments> chatbotWindows() {
        return Stream.of(
                Arguments.of(
                        Optional.empty(),
                        28,
                        List.of(LocalDate.of(2026, 10, 8), LocalDate.of(2026, 11, 4)),
                        List.of(LocalDate.of(2026, 11, 5))),
                Arguments.of(
                        Optional.of(LocalDate.of(2026, 11, 3)),
                        1,
                        List.of(LocalDate.of(2026, 11, 4)),
                        List.of(LocalDate.of(2026, 11, 3), LocalDate.of(2026, 11, 5))),
                Arguments.of(Optional.of(LocalDate.of(2026, 11, 4)), 0, List.of(), List.of()));
    }

    private static Stream<Arguments> trackerFailures() {
        return Stream.of(
                Arguments.of(
                        new IllegalStateException("private Jira content"),
                        "Dashboard Project APP failed",
                        new String[] {"private Jira content"}),
                Arguments.of(
                        new RestClientResponseException(
                                "sensitive tracker body", 503, "sensitive status text", null, null, null),
                        "Dashboard Project APP failed with HTTP 503",
                        new String[] {"sensitive tracker body", "sensitive status text"}));
    }

    private void verifyDay(LocalDate day) {
        verify(repository)
                .countChatbotDay(
                        day,
                        day.atStartOfDay(ZONE).toInstant(),
                        day.plusDays(1).atStartOfDay(ZONE).toInstant());
    }

    private DashboardReadModelServiceImpl service() {
        return service(beans);
    }

    private DashboardReadModelServiceImpl service(StaticListableBeanFactory factory) {
        return new DashboardReadModelServiceImpl(
                repository, DashboardTestPorts.from(factory), Clock.fixed(NOW, ZoneOffset.UTC), transaction);
    }
}
