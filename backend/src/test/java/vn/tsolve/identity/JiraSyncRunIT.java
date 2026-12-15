package vn.tsolve.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.SQLException;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import javax.sql.DataSource;
import liquibase.integration.spring.SpringLiquibase;
import org.jobrunr.scheduling.JobRequestScheduler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.context.event.EventListener;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.DefaultResourceLoader;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.lookup.AbstractRoutingDataSource;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import vn.tsolve.common.event.JiraSyncFinished;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.identity.config.JiraSyncProperties;
import vn.tsolve.identity.dto.JiraDirectoryCredential;
import vn.tsolve.identity.dto.JiraSyncRunResponse.Skipped;
import vn.tsolve.identity.dto.JiraSyncRunResponse.Status;
import vn.tsolve.identity.dto.JiraUserSnapshot.SkipReason;
import vn.tsolve.identity.repository.JiraSyncRunRepository;
import vn.tsolve.identity.service.JiraDirectoryCredentials;
import vn.tsolve.identity.service.JiraSync;
import vn.tsolve.identity.service.JiraSyncAuditLog;
import vn.tsolve.identity.service.JiraSyncService;
import vn.tsolve.identity.service.impl.JiraDirectoryReaderImpl;
import vn.tsolve.identity.service.impl.JiraSyncJobHandler;
import vn.tsolve.identity.service.impl.JiraSyncRegistration;
import vn.tsolve.identity.service.impl.JiraSyncServiceImpl;
import vn.tsolve.identity.signin.port.InMemoryWorkspaceLookup;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.identity.signin.port.WorkspaceLookup;
import vn.tsolve.tracker.dto.TrackerProjectList;
import vn.tsolve.tracker.service.TrackerProjectService;
import vn.tsolve.worker.config.JobRunrRuntime;
import vn.tsolve.worker.dto.TenantJobRequest;
import vn.tsolve.worker.service.WebJobQueue;
import vn.tsolve.worker.service.WorkerTenantService;
import vn.tsolve.worker.service.impl.TenantExecutionServiceImpl;
import vn.tsolve.worker.service.impl.TenantJobRequestHandler;

@SpringBootTest(
        properties = {
            "TSOLVE_LOGIN_ORIGIN=http://127.0.0.1:9",
            "TSOLVE_ADMIN_ORIGIN=http://admin.localhost:8081",
            "TSOLVE_SIGNING_KEY=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
            "GOOGLE_CLIENT_ID=test-client-id",
            "GOOGLE_CLIENT_SECRET=test-secret",
            "PLATFORM_OPERATOR_EMAILS=ops@example.test",
            "CORS_ALLOWED_ORIGINS=http://localhost:5173",
            "DB_HOST=unused",
            "DB_PORT=0",
            "DB_NAME=unused",
            "DB_USER=unused",
            "DB_PASSWORD=unused"
        })
@Import(JiraSyncRunIT.Fixtures.class)
class JiraSyncRunIT {
    private static final UUID ACME = TwoTenantDatabases.ACME;
    private static final UUID BETA = TwoTenantDatabases.BETA;
    private static final UUID GAMMA = InMemoryWorkspaceLookup.GAMMA.id();
    private static final String ACME_CLOUD = "10000000-0000-4000-8000-00000000000a";
    private static final String BETA_CLOUD = "10000000-0000-4000-8000-00000000000b";
    private static final String USERS = "/users/search?startAt=";

    @Autowired
    private TenantScope scope;

    @Autowired
    private JiraSyncService service;

    @Autowired
    private JiraSync jiraSync;

    @Autowired
    private JiraSyncJobHandler handler;

    @Autowired
    private vn.tsolve.identity.service.JiraSyncOutcomeReader outcomeReader;

    @Autowired
    private JiraSyncProperties properties;

    @Autowired
    private ObjectMapper mapper;

    @Autowired
    private JiraDirectoryReaderImpl directory;

    @Autowired
    private RecordingFinishedListener finishedListener;

    @MockBean
    private JiraDirectoryCredentials directoryAccess;

    @MockBean
    private JiraSyncAuditLog audit;

    @MockBean
    private WebJobQueue queue;

    @MockBean
    private TrackerProjectService trackerProjects;

    private final WorkerTenantService tenants = mock(WorkerTenantService.class);
    private final HttpClient http = mock(HttpClient.class);
    private final JdbcTemplate acme = new JdbcTemplate(Fixtures.A);
    private final JdbcTemplate beta = new JdbcTemplate(Fixtures.B);
    private final List<TenantJobRequest> enqueued = new CopyOnWriteArrayList<>();
    private final List<String> requests = new CopyOnWriteArrayList<>();

    @BeforeEach
    void setUp() {
        for (JdbcTemplate db : List.of(acme, beta)) {
            db.execute("TRUNCATE jira_sync_run, app_user, project_sync_outcome CASCADE");
        }
        finishedListener.recorded.clear();
        ReflectionTestUtils.setField(directory, "http", http);
        when(trackerProjects.listProjects()).thenReturn(TrackerProjectList.found(List.of()));
        when(directoryAccess.current())
                .thenAnswer(call -> Optional.of(
                        scope.currentWorkspaceId().equals(ACME)
                                ? new JiraDirectoryCredential(ACME_CLOUD, "acme-test")
                                : new JiraDirectoryCredential(BETA_CLOUD, "beta-test")));
        when(tenants.activeWorkspaceIds()).thenReturn(Set.of(ACME, BETA));
        when(tenants.isWorkspaceActive(ACME)).thenReturn(true);
        when(tenants.isWorkspaceActive(BETA)).thenReturn(true);
        when(tenants.currentWorkspaceId()).thenReturn(Optional.empty());
        doAnswer(call -> scope.runIn(call.getArgument(0), () -> {
                    call.<Runnable>getArgument(1).run();
                    return null;
                }))
                .when(tenants)
                .runIn(any(), any());
        when(queue.enqueue(eq(handler.handlerType()), any())).thenAnswer(call -> {
            enqueued.add(new TenantJobRequest(scope.currentWorkspaceId(), call.getArgument(0), call.getArgument(1)));
            return UUID.randomUUID();
        });
        stub((path, request) -> reply(200, "[]"));
    }

    @Test
    void registersDefaultAndMinimumIntervalForActiveTenants_AC_013_1() {
        var runtime = mock(JobRunrRuntime.class);
        var scheduler = mock(JobRequestScheduler.class);
        when(runtime.isAutoStartup()).thenReturn(true);
        when(runtime.scheduler()).thenReturn(scheduler);
        new JiraSyncRegistration(runtime, tenants, service, properties).register();
        verify(scheduler)
                .scheduleRecurrently(
                        JiraSyncRegistration.ID, Duration.ofMinutes(15), new JiraSyncRegistration.Dispatch());
        new JiraSyncRegistration(runtime, tenants, service, new JiraSyncProperties(5)).register();
        verify(scheduler)
                .scheduleRecurrently(
                        JiraSyncRegistration.ID, Duration.ofMinutes(5), new JiraSyncRegistration.Dispatch());
        assertThatThrownBy(() -> new JiraSyncProperties(4)).isInstanceOf(IllegalArgumentException.class);

        recur();
        assertThat(enqueued).extracting(TenantJobRequest::workspaceId).containsExactlyInAnyOrder(ACME, BETA);
        assertThat(enqueued).noneMatch(job -> job.workspaceId().equals(GAMMA));
    }

    @Test
    void coalescesConcurrentManualAndRecurringEnqueues_AC_013_1_AC_013_2() throws Exception {
        when(tenants.activeWorkspaceIds()).thenReturn(Set.of(ACME));
        var start = new java.util.concurrent.CountDownLatch(1);
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var manual = executor.submit(() -> {
                start.await();
                queue(ACME);
                return null;
            });
            var scheduled = executor.submit(() -> {
                start.await();
                recur();
                return null;
            });
            start.countDown();
            manual.get(10, TimeUnit.SECONDS);
            scheduled.get(10, TimeUnit.SECONDS);
        }
        assertThat(enqueued).hasSize(1);
        assertThat(acme.queryForObject("SELECT count(*) FROM jira_sync_run", Integer.class))
                .isEqualTo(1);

        stub((path, request) -> {
            assertThat(scope.runIn(ACME, service::getLatestRun).status()).isEqualTo(Status.RUNNING);
            queue(ACME);
            recur();
            execute(enqueued.getFirst());
            return reply(200, "[]");
        });
        execute(enqueued.getFirst());
        assertThat(enqueued).hasSize(1);
        assertThat(requests).hasSize(1);
    }

    @Test
    void recoversInterruptedReservations_AC_013_2() {
        when(tenants.activeWorkspaceIds()).thenReturn(Set.of(ACME));
        doThrow(new IllegalStateException("Jobs database interrupted"))
                .when(queue)
                .enqueue(eq(handler.handlerType()), any());
        queue(ACME);
        assertThat(scope.runIn(ACME, service::getLatestRun).status()).isNull();
        UUID reservation = acme.queryForObject("SELECT jira_sync_run_id FROM jira_sync_run", UUID.class);

        doReturn(UUID.randomUUID()).when(queue).enqueue(handler.handlerType(), reservation);
        recur();
        verify(queue, times(2)).enqueue(handler.handlerType(), reservation);
        var job = new TenantJobRequest(ACME, handler.handlerType(), reservation);
        stub((path, request) -> {
            throw new AssertionError("worker interrupted");
        });
        assertThatThrownBy(() -> execute(job)).isInstanceOf(AssertionError.class);
        var running = scope.runIn(ACME, service::getLatestRun);
        assertThat(running.status()).isEqualTo(Status.RUNNING);
        recur();
        verify(queue, times(3)).enqueue(handler.handlerType(), reservation);
        stub((path, request) -> reply(200, "[]"));
        execute(job);
        var completed = scope.runIn(ACME, service::getLatestRun);
        assertThat(completed.status()).isEqualTo(Status.SUCCEEDED);
        assertThat(completed.startedAt()).isEqualTo(running.startedAt());
        execute(job);
        assertThat(scope.runIn(ACME, service::getLatestRun)).isEqualTo(completed);
    }

    @Test
    void recordsFailedReadWithoutPartialWritesAndRestartsFromBeginning_AC_013_18() {
        UUID prior = addAccount("prior@acme.example", "Prior", "JIRA");
        stub((path, request) ->
                path.startsWith(USERS + "0&") ? reply(200, users("partial", "Partial")) : reply(429, "[]"));
        run(ACME);
        assertThat(scope.runIn(ACME, service::getLatestRun).status()).isEqualTo(Status.FAILED);
        assertThat(acme.queryForObject("SELECT jira_status_code FROM jira_sync_run", Integer.class))
                .isEqualTo(429);
        assertThat(acme.queryForList("SELECT id FROM app_user", UUID.class)).containsExactly(prior);
        assertThat(acme.queryForObject("SELECT status FROM app_user WHERE id = ?", String.class, prior))
                .isEqualTo("ACTIVE");
        assertThat(requests)
                .containsExactly(
                        USERS + "0&maxResults=50",
                        USERS + "1&maxResults=50",
                        USERS + "1&maxResults=50",
                        USERS + "1&maxResults=50");

        doReturn(Optional.empty()).when(directoryAccess).current();
        run(ACME);
        assertThat(acme.queryForList(
                        "SELECT jira_status_code FROM jira_sync_run WHERE status = 'FAILED'", Integer.class))
                .containsExactlyInAnyOrder(429, null);
        doReturn(Optional.of(new JiraDirectoryCredential(ACME_CLOUD, "acme-test")))
                .when(directoryAccess)
                .current();
        stub((path, request) -> reply(200, "[]"));
        run(ACME);
        assertThat(requests.getLast()).isEqualTo(USERS + "0&maxResults=50");
        assertThat(scope.runIn(ACME, service::getLatestRun).status()).isEqualTo(Status.SUCCEEDED);
    }

    @Test
    void returnsLatestRunWithCountsSkipsAndWarnings_AC_013_19() {
        var empty = scope.runIn(ACME, service::getLatestRun);
        assertThat(empty.status()).isNull();
        assertThat(empty.startedAt()).isNull();
        assertThat(empty.finishedAt()).isNull();
        assertThat(List.of(empty.created(), empty.updated(), empty.deactivated(), empty.reactivated()))
                .containsExactly(0, 0, 0, 0);
        assertThat(empty.skipped()).isEmpty();
        assertThat(empty.warnings()).isEmpty();

        UUID admin = addAccount("admin@acme.example", "Admin", "JIRA");
        acme.update("INSERT INTO user_role(user_id, role, assigned_at) VALUES (?, 'ADMIN', now())", admin);
        queue(ACME);
        assertThat(scope.runIn(ACME, service::getLatestRun)).isEqualTo(empty);
        execute(enqueued.getLast());
        var warningOnly = scope.runIn(ACME, service::getLatestRun);
        assertThat(warningOnly.status()).isEqualTo(Status.SUCCEEDED);

        stubUsers(users("new", "New", "hidden", "Hidden"), Map.of("new", "new@acme.example"));
        queue(ACME);
        assertThat(scope.runIn(ACME, service::getLatestRun)).isEqualTo(warningOnly);
        execute(enqueued.getLast());
        var completed = scope.runIn(ACME, service::getLatestRun);
        assertThat(completed.created()).isEqualTo(1);
        assertThat(completed.finishedAt()).isAfterOrEqualTo(completed.startedAt());
        assertThat(completed.skipped()).containsExactly(new Skipped("Hidden", SkipReason.EMAIL_HIDDEN));
        assertThat(completed.warnings()).containsExactly("LAST_ADMIN_REMOVED_FROM_JIRA");
    }

    @Test
    void preservesLastAdminAndRecordsOnlyOneWarningEvent_AC_013_12() {
        UUID admin = addAccount("admin@acme.example", "Admin", "JIRA");
        acme.update("INSERT INTO user_role(user_id, role, assigned_at) VALUES (?, 'ADMIN', now())", admin);

        run(ACME);

        var completed = scope.runIn(ACME, service::getLatestRun);
        assertThat(completed.status()).isEqualTo(Status.SUCCEEDED);
        assertThat(completed.warnings()).containsExactly("LAST_ADMIN_REMOVED_FROM_JIRA");
        assertThat(List.of(completed.created(), completed.updated(), completed.deactivated(), completed.reactivated()))
                .containsExactly(0, 0, 0, 0);
        assertThat(acme.queryForObject("SELECT status FROM app_user WHERE id = ?", String.class, admin))
                .isEqualTo("ACTIVE");
        verify(audit).recordRoleChange(admin, Map.of("warning", "LAST_ADMIN_REMOVED_FROM_JIRA"));
        verifyNoMoreInteractions(audit);
    }

    @Test
    void rollsBackAccountWritesWhenReconciliationFails_AC_013_19() {
        stubUsers(users("new", "New"), Map.of("new", "new@acme.example"));
        doThrow(new IllegalStateException("Audit interrupted")).when(audit).recordRoleChange(any(), any());

        run(ACME);

        var failed = scope.runIn(ACME, service::getLatestRun);
        assertThat(failed.status()).isEqualTo(Status.FAILED);
        assertThat(failed.created()).isZero();
        assertThat(acme.queryForList("SELECT id FROM app_user")).isEmpty();
        assertThat(acme.queryForList("SELECT account_id FROM jira_account_links"))
                .isEmpty();
    }

    @Test
    void isolatesTokenRunAndDatabaseByWorkspace_AC_013_21() {
        stub((path, request) -> {
            boolean isAcme = request.uri().getPath().contains(ACME_CLOUD);
            assertThat(request.headers().firstValue("Authorization"))
                    .contains(isAcme ? "Bearer acme-test" : "Bearer beta-test");
            String domain = isAcme ? "acme.example" : "beta.example";
            if (path.startsWith(USERS + "0&")) {
                return reply(200, users("user", "Person"));
            }
            if (path.startsWith("/user/email/bulk?")) {
                return reply(200, "[{\"accountId\":\"user\",\"email\":\"person@" + domain + "\"}]");
            }
            return reply(200, "[]");
        });
        run(ACME);
        assertThat(scope.runIn(BETA, service::getLatestRun).status()).isNull();
        assertThat(beta.queryForList("SELECT email FROM app_user")).isEmpty();
        run(BETA);
        assertThat(acme.queryForList("SELECT email FROM app_user", String.class))
                .containsExactly("person@acme.example");
        assertThat(beta.queryForList("SELECT email FROM app_user", String.class))
                .containsExactly("person@beta.example");
        assertThat(scope.runIn(ACME, service::getLatestRun).created()).isEqualTo(1);
        assertThat(scope.runIn(BETA, service::getLatestRun).created()).isEqualTo(1);
    }

    @Test
    void readsLatestSuccessAndFailureSeparately_AC_013_23() {
        var base = java.time.Instant.parse("2026-12-07T08:00:00Z");
        finishedRun(acme, "SUCCEEDED", base);
        finishedRun(acme, "SUCCEEDED", base.plusSeconds(600));
        finishedRun(acme, "FAILED", base.plusSeconds(300));
        finishedRun(acme, "FAILED", base.plusSeconds(900));
        finishedRun(acme, "SUCCEEDED", base.plusSeconds(100));
        acme.update("INSERT INTO jira_sync_run DEFAULT VALUES");
        finishedRun(beta, "FAILED", base.plusSeconds(5));

        var acmeOutcomes = outcomeReader.latestOutcomes(ACME);
        var betaOutcomes = outcomeReader.latestOutcomes(BETA);

        assertThat(acmeOutcomes.lastSuccessAt()).isEqualTo(base.plusSeconds(600));
        assertThat(acmeOutcomes.lastFailureAt()).isEqualTo(base.plusSeconds(900));
        assertThat(betaOutcomes.lastSuccessAt()).isNull();
        assertThat(betaOutcomes.lastFailureAt()).isEqualTo(base.plusSeconds(5));
    }

    private static void finishedRun(JdbcTemplate db, String status, java.time.Instant finishedAt) {
        db.update(
                "INSERT INTO jira_sync_run(status, started_at, finished_at) VALUES (?, ?, ?)",
                status,
                java.sql.Timestamp.from(finishedAt.minusSeconds(30)),
                java.sql.Timestamp.from(finishedAt));
    }

    @Test
    void returnsIdentityConflictForEverySkippedUser_AC_013_19_AC_013_25() {
        UUID owner = addAccount("owner@acme.example", "Owner", "JIRA");
        acme.update(
                "INSERT INTO jira_account_links(tracker_account_id, account_id, linked_at) VALUES ('linked', ?, now())",
                owner);
        stubUsers(
                users("one", "One", "two", "Two", "linked", "Linked"),
                Map.of("one", "same@acme.example", "two", "Same@acme.example", "linked", "different@acme.example"));
        run(ACME);
        var completed = scope.runIn(ACME, service::getLatestRun);
        assertThat(completed.status()).isEqualTo(Status.SUCCEEDED);
        assertThat(completed.skipped())
                .containsExactlyInAnyOrder(
                        new Skipped("One", SkipReason.IDENTITY_CONFLICT),
                        new Skipped("Two", SkipReason.IDENTITY_CONFLICT),
                        new Skipped("Linked", SkipReason.IDENTITY_CONFLICT));
        assertThat(acme.queryForList("SELECT account_id FROM jira_account_links", UUID.class))
                .containsExactly(owner);
        assertThat(acme.queryForList("SELECT id FROM app_user", UUID.class)).containsExactly(owner);
    }

    @Test
    void requestRunQueuesOneRunAndReturnsItsId_AC_015_9() {
        UUID runId = scope.runIn(ACME, jiraSync::requestRun);

        assertThat(runId).isNotNull();
        assertThat(acme.queryForList("SELECT jira_sync_run_id FROM jira_sync_run", UUID.class))
                .containsExactly(runId);
        assertThat(acme.queryForObject(
                        "SELECT status FROM jira_sync_run WHERE jira_sync_run_id = ?", String.class, runId))
                .isEqualTo("QUEUED");
        assertThat(acme.queryForObject(
                        "SELECT enqueued FROM jira_sync_run WHERE jira_sync_run_id = ?", Boolean.class, runId))
                .isTrue();
        assertThat(enqueued).containsExactly(new TenantJobRequest(ACME, handler.handlerType(), runId));
        assertThat(beta.queryForList("SELECT jira_sync_run_id FROM jira_sync_run", UUID.class))
                .isEmpty();
    }

    @Test
    void requestRunReturnsTheQueuedOrRunningRunId_AC_015_9() {
        UUID first = scope.runIn(ACME, jiraSync::requestRun);
        UUID whileQueued = scope.runIn(ACME, jiraSync::requestRun);

        assertThat(whileQueued).isEqualTo(first);
        assertThat(acme.queryForObject("SELECT count(*) FROM jira_sync_run", Integer.class))
                .isEqualTo(1);
        assertThat(enqueued).hasSize(1);

        var whileRunning = new AtomicReference<UUID>();
        stub((path, request) -> {
            assertThat(scope.runIn(ACME, service::getLatestRun).status()).isEqualTo(Status.RUNNING);
            whileRunning.set(scope.runIn(ACME, jiraSync::requestRun));
            return reply(200, "[]");
        });
        execute(enqueued.getFirst());

        assertThat(whileRunning.get()).isEqualTo(first);
        assertThat(acme.queryForObject("SELECT count(*) FROM jira_sync_run", Integer.class))
                .isEqualTo(1);
        assertThat(enqueued).hasSize(1);
        assertThat(scope.runIn(ACME, service::getLatestRun).status()).isEqualTo(Status.SUCCEEDED);
    }

    @Test
    void concurrentRequestRunAndSyncNowShareOneRunId_AC_015_9_AC_013_2() throws Exception {
        var start = new CountDownLatch(1);
        UUID firstId;
        UUID secondId;
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var first = executor.submit(() -> {
                start.await();
                return scope.runIn(ACME, jiraSync::requestRun);
            });
            var second = executor.submit(() -> {
                start.await();
                return scope.runIn(ACME, jiraSync::requestRun);
            });
            var syncNow = executor.submit(() -> {
                start.await();
                queue(ACME);
                return null;
            });
            start.countDown();
            firstId = first.get(10, TimeUnit.SECONDS);
            secondId = second.get(10, TimeUnit.SECONDS);
            syncNow.get(10, TimeUnit.SECONDS);
        }

        List<UUID> stored = acme.queryForList("SELECT jira_sync_run_id FROM jira_sync_run", UUID.class);
        assertThat(stored).hasSize(1);
        UUID runId = stored.getFirst();
        assertThat(firstId).isEqualTo(runId);
        assertThat(secondId).isEqualTo(runId);
        assertThat(enqueued).containsExactly(new TenantJobRequest(ACME, handler.handlerType(), runId));
    }

    @Test
    void requestRunInsertsAgainWhenTheInFlightRunFinishes_AC_015_9() {
        UUID first = scope.runIn(ACME, jiraSync::requestRun);
        var racingJdbc = new JdbcTemplate(Fixtures.A) {
            private boolean finishedFirst;

            @Override
            public <T> List<T> queryForList(String sql, Class<T> elementType) {
                if (!finishedFirst && sql.contains("SELECT jira_sync_run_id")) {
                    finishedFirst = true;
                    finishInNewConnection(first);
                }
                return super.queryForList(sql, elementType);
            }
        };
        var racingSync = new JiraSyncServiceImpl(
                scope,
                new JiraSyncRunRepository(racingJdbc, Fixtures.A, mapper),
                Optional.empty(),
                Optional.of(queue),
                new DataSourceTransactionManager(Fixtures.A));

        UUID second = scope.runIn(ACME, racingSync::requestRun);

        assertThat(second).isNotNull().isNotEqualTo(first);
        assertThat(acme.queryForList("SELECT jira_sync_run_id FROM jira_sync_run", UUID.class))
                .containsExactlyInAnyOrder(first, second);
        assertThat(acme.queryForObject(
                        "SELECT status FROM jira_sync_run WHERE jira_sync_run_id = ?", String.class, first))
                .isEqualTo("SUCCEEDED");
        assertThat(acme.queryForObject(
                        "SELECT status FROM jira_sync_run WHERE jira_sync_run_id = ?", String.class, second))
                .isEqualTo("QUEUED");
        assertThat(enqueued).extracting(TenantJobRequest::recordId).containsExactly(first, second);

        JdbcTemplate alwaysEmpty = mock(JdbcTemplate.class);
        when(alwaysEmpty.queryForList(anyString(), eq(UUID.class))).thenReturn(List.of());
        var exhausted = new JiraSyncRunRepository(alwaysEmpty, Fixtures.A, mapper);
        assertThatThrownBy(exhausted::reserve).isInstanceOf(IllegalStateException.class);
        verify(alwaysEmpty, times(6)).queryForList(anyString(), eq(UUID.class));
    }

    @Test
    void requestRunReturnsTheIdWhenTheOfferFails_AC_015_9() {
        when(tenants.activeWorkspaceIds()).thenReturn(Set.of(ACME));
        doThrow(new IllegalStateException("Jobs database interrupted"))
                .when(queue)
                .enqueue(eq(handler.handlerType()), any());

        UUID runId = scope.runIn(ACME, jiraSync::requestRun);

        assertThat(runId).isNotNull();
        assertThat(acme.queryForList("SELECT jira_sync_run_id FROM jira_sync_run", UUID.class))
                .containsExactly(runId);
        assertThat(acme.queryForObject(
                        "SELECT status FROM jira_sync_run WHERE jira_sync_run_id = ?", String.class, runId))
                .isEqualTo("QUEUED");
        assertThat(acme.queryForObject(
                        "SELECT enqueued FROM jira_sync_run WHERE jira_sync_run_id = ?", Boolean.class, runId))
                .isFalse();
        assertThat(enqueued).isEmpty();

        doAnswer(call -> {
                    enqueued.add(
                            new TenantJobRequest(scope.currentWorkspaceId(), call.getArgument(0), call.getArgument(1)));
                    return UUID.randomUUID();
                })
                .when(queue)
                .enqueue(eq(handler.handlerType()), eq(runId));
        recur();
        assertThat(enqueued).containsExactly(new TenantJobRequest(ACME, handler.handlerType(), runId));
        assertThat(acme.queryForObject(
                        "SELECT enqueued FROM jira_sync_run WHERE jira_sync_run_id = ?", Boolean.class, runId))
                .isTrue();
    }

    @Test
    void requestRunUsesOnlyTheBoundWorkspace_AC_015_9() {
        assertThatThrownBy(jiraSync::requestRun).isInstanceOf(IllegalStateException.class);
        assertThat(acme.queryForList("SELECT jira_sync_run_id FROM jira_sync_run", UUID.class))
                .isEmpty();
        assertThat(beta.queryForList("SELECT jira_sync_run_id FROM jira_sync_run", UUID.class))
                .isEmpty();
        assertThat(enqueued).isEmpty();

        UUID acmeRun = scope.runIn(ACME, jiraSync::requestRun);
        assertThat(acme.queryForList("SELECT jira_sync_run_id FROM jira_sync_run", UUID.class))
                .containsExactly(acmeRun);
        assertThat(beta.queryForList("SELECT jira_sync_run_id FROM jira_sync_run", UUID.class))
                .isEmpty();

        UUID betaRun = scope.runIn(BETA, jiraSync::requestRun);
        assertThat(betaRun).isNotNull().isNotEqualTo(acmeRun);
        assertThat(acme.queryForList("SELECT jira_sync_run_id FROM jira_sync_run", UUID.class))
                .containsExactly(acmeRun);
        assertThat(beta.queryForList("SELECT jira_sync_run_id FROM jira_sync_run", UUID.class))
                .containsExactly(betaRun);
        assertThat(scope.runIn(ACME, jiraSync::requestRun)).isEqualTo(acmeRun);
        assertThat(scope.runIn(BETA, jiraSync::requestRun)).isEqualTo(betaRun);
        assertThat(enqueued)
                .containsExactly(
                        new TenantJobRequest(ACME, handler.handlerType(), acmeRun),
                        new TenantJobRequest(BETA, handler.handlerType(), betaRun));
    }

    @Test
    void publishesJiraSyncFinishedOnceAfterTheSucceededRunCommits_AC_015_10() {
        stubUsers(users("alice", "Alice"), Map.of("alice", "alice@acme.example"));
        UUID firstRun = scope.runIn(ACME, jiraSync::requestRun);
        assertThat(finishedListener.recorded).isEmpty();

        execute(enqueued.getLast());

        assertThat(finishedListener.recorded)
                .containsExactly(new RecordedFinished(new JiraSyncFinished(ACME, firstRun), "SUCCEEDED", false, ACME));

        UUID aliceId = acme.queryForObject("SELECT id FROM app_user WHERE email = ?", UUID.class, "alice@acme.example");
        acme.update("INSERT INTO user_role(user_id, role, assigned_at) VALUES (?, 'ADMIN', now())", aliceId);
        stub((path, request) -> reply(200, "[]"));

        UUID warningRun = scope.runIn(ACME, jiraSync::requestRun);
        execute(enqueued.getLast());

        var latest = scope.runIn(ACME, service::getLatestRun);
        assertThat(latest.status()).isEqualTo(Status.SUCCEEDED);
        assertThat(List.of(latest.created(), latest.updated(), latest.deactivated(), latest.reactivated()))
                .containsOnly(0);
        assertThat(latest.warnings()).containsExactly("LAST_ADMIN_REMOVED_FROM_JIRA");
        assertThat(finishedListener.recorded)
                .containsExactly(
                        new RecordedFinished(new JiraSyncFinished(ACME, firstRun), "SUCCEEDED", false, ACME),
                        new RecordedFinished(new JiraSyncFinished(ACME, warningRun), "SUCCEEDED", false, ACME));
        verify(trackerProjects, times(2)).listProjects();
    }

    @Test
    void publishesNothingForAFailedJiraRead_AC_015_10() {
        stub((path, request) -> reply(429, "[]"));
        UUID failedReadRun = scope.runIn(ACME, jiraSync::requestRun);
        execute(enqueued.getLast());

        assertThat(acme.queryForObject(
                        "SELECT status FROM jira_sync_run WHERE jira_sync_run_id = ?", String.class, failedReadRun))
                .isEqualTo("FAILED");
        assertThat(finishedListener.recorded).isEmpty();

        doReturn(Optional.empty()).when(directoryAccess).current();
        UUID missingTokenRun = scope.runIn(ACME, jiraSync::requestRun);
        execute(enqueued.getLast());

        assertThat(acme.queryForObject(
                        "SELECT status FROM jira_sync_run WHERE jira_sync_run_id = ?", String.class, missingTokenRun))
                .isEqualTo("FAILED");
        assertThat(finishedListener.recorded).isEmpty();
        assertThat(acme.queryForObject("SELECT count(*) FROM project_sync_outcome", Integer.class))
                .isZero();
        verifyNoInteractions(trackerProjects);
    }

    @Test
    void publishesNothingWhenReconciliationRollsBack_AC_015_10() {
        stubUsers(users("new", "New"), Map.of("new", "new@acme.example"));
        doThrow(new IllegalStateException("Audit interrupted")).when(audit).recordRoleChange(any(), any());

        UUID runId = scope.runIn(ACME, jiraSync::requestRun);
        execute(enqueued.getLast());

        assertThat(acme.queryForObject(
                        "SELECT status FROM jira_sync_run WHERE jira_sync_run_id = ?", String.class, runId))
                .isEqualTo("FAILED");
        assertThat(acme.queryForList("SELECT id FROM app_user")).isEmpty();
        assertThat(finishedListener.recorded).isEmpty();
        assertThat(acme.queryForObject("SELECT count(*) FROM project_sync_outcome", Integer.class))
                .isZero();
        verifyNoInteractions(trackerProjects);
    }

    @Test
    void publishesTheEventOfEachWorkspaceWithItsOwnId_AC_015_10() throws Exception {
        UUID acmeRun = scope.runIn(ACME, jiraSync::requestRun);
        UUID betaRun = scope.runIn(BETA, jiraSync::requestRun);
        var acmeJob = new TenantJobRequest(ACME, handler.handlerType(), acmeRun);
        var betaJob = new TenantJobRequest(BETA, handler.handlerType(), betaRun);

        HttpResponse<String> emptyReply = reply(200, "[]");
        var bothReading = new CountDownLatch(2);
        stub((path, request) -> {
            if (path.startsWith(USERS + "0&")) {
                bothReading.countDown();
                try {
                    assertThat(bothReading.await(5, TimeUnit.SECONDS)).isTrue();
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new AssertionError(interrupted);
                }
            }
            return emptyReply;
        });

        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var first = executor.submit(() -> {
                execute(acmeJob);
                return null;
            });
            var second = executor.submit(() -> {
                execute(betaJob);
                return null;
            });
            first.get(10, TimeUnit.SECONDS);
            second.get(10, TimeUnit.SECONDS);
        }

        assertThat(finishedListener.recorded)
                .containsExactlyInAnyOrder(
                        new RecordedFinished(new JiraSyncFinished(ACME, acmeRun), "SUCCEEDED", false, ACME),
                        new RecordedFinished(new JiraSyncFinished(BETA, betaRun), "SUCCEEDED", false, BETA));
        assertThat(acme.queryForObject(
                        "SELECT count(*) FROM project_sync_outcome WHERE last_success_at IS NOT NULL", Integer.class))
                .isEqualTo(1);
        assertThat(beta.queryForObject(
                        "SELECT count(*) FROM project_sync_outcome WHERE last_success_at IS NOT NULL", Integer.class))
                .isEqualTo(1);
    }

    @Test
    void publishesAfterScheduledAndSyncNowRuns_AC_015_10_AC_013_1_AC_013_2() {
        when(tenants.activeWorkspaceIds()).thenReturn(Set.of(ACME));
        recur();
        TenantJobRequest scheduledJob = enqueued.getLast();
        execute(scheduledJob);

        assertThat(finishedListener.recorded)
                .containsExactly(new RecordedFinished(
                        new JiraSyncFinished(ACME, scheduledJob.recordId()), "SUCCEEDED", false, ACME));

        queue(ACME);
        TenantJobRequest manualJob = enqueued.getLast();
        assertThat(manualJob.recordId()).isNotEqualTo(scheduledJob.recordId());
        execute(manualJob);

        assertThat(finishedListener.recorded)
                .containsExactly(
                        new RecordedFinished(
                                new JiraSyncFinished(ACME, scheduledJob.recordId()), "SUCCEEDED", false, ACME),
                        new RecordedFinished(
                                new JiraSyncFinished(ACME, manualJob.recordId()), "SUCCEEDED", false, ACME));
    }

    private static String readStatusFromNewConnection(UUID workspaceId, UUID runId) {
        DataSource source = ACME.equals(workspaceId) ? Fixtures.A : Fixtures.B;
        try (var connection = source.getConnection();
                var statement =
                        connection.prepareStatement("SELECT status FROM jira_sync_run WHERE jira_sync_run_id = ?")) {
            statement.setObject(1, runId);
            try (var rows = statement.executeQuery()) {
                return rows.next() ? rows.getString(1) : null;
            }
        } catch (SQLException failure) {
            throw new IllegalStateException(failure);
        }
    }

    private static void finishInNewConnection(UUID runId) {
        try (var connection = Fixtures.A.getConnection();
                var statement = connection.prepareStatement("""
                        UPDATE jira_sync_run
                        SET status = 'SUCCEEDED', started_at = now(), finished_at = now()
                        WHERE jira_sync_run_id = ?
                        """)) {
            statement.setObject(1, runId);
            statement.executeUpdate();
        } catch (SQLException failure) {
            throw new IllegalStateException(failure);
        }
    }

    private void queue(UUID workspace) {
        scope.runIn(workspace, () -> {
            service.queueRun();
            return null;
        });
    }

    private void recur() {
        new JiraSyncRegistration(mock(JobRunrRuntime.class), tenants, service, properties)
                .run(new JiraSyncRegistration.Dispatch());
    }

    private void run(UUID workspace) {
        queue(workspace);
        execute(enqueued.getLast());
    }

    private void execute(TenantJobRequest job) {
        new TenantJobRequestHandler(new TenantExecutionServiceImpl(tenants), List.of(handler)).run(job);
    }

    private UUID addAccount(String email, String name, String source) {
        UUID id = UUID.randomUUID();
        acme.update("""
                INSERT INTO app_user(id, email, full_name, source, status, created_at)
                VALUES (?, ?, ?, ?, 'ACTIVE', now())
                """, id, email, name, source);
        return id;
    }

    private String users(String... pairs) {
        var users = mapper.createArrayNode();
        for (int index = 0; index < pairs.length; index += 2) {
            users.addObject()
                    .put("accountId", pairs[index])
                    .put("displayName", pairs[index + 1])
                    .put("active", true)
                    .put("accountType", "atlassian");
        }
        return users.toString();
    }

    private void stubUsers(String users, Map<String, String> addresses) {
        var emails = mapper.createArrayNode();
        addresses.forEach((id, email) -> emails.addObject().put("accountId", id).put("email", email));
        stub((path, request) -> {
            if (path.startsWith(USERS + "0&")) {
                return reply(200, users);
            }
            return reply(200, path.startsWith("/user/email/bulk?") ? emails.toString() : "[]");
        });
    }

    private void stub(java.util.function.BiFunction<String, HttpRequest, HttpResponse<String>> response) {
        doAnswer(call -> {
                    assertThat(TransactionSynchronizationManager.isActualTransactionActive())
                            .isFalse();
                    HttpRequest request = call.getArgument(0);
                    String path = request.uri().toString().split("/rest/api/3", 2)[1];
                    requests.add(path);
                    return CompletableFuture.completedFuture(response.apply(path, request));
                })
                .when(http)
                .sendAsync(any(HttpRequest.class), any(HttpResponse.BodyHandler.class));
    }

    @SuppressWarnings("unchecked")
    private static HttpResponse<String> reply(int status, String json) {
        HttpResponse<String> response = mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(status);
        when(response.body()).thenReturn(json);
        return response;
    }

    record RecordedFinished(
            JiraSyncFinished event, String committedStatus, boolean transactionActive, UUID boundWorkspaceId) {}

    static class RecordingFinishedListener {
        private final TenantScope scope;
        final List<RecordedFinished> recorded = new CopyOnWriteArrayList<>();

        RecordingFinishedListener(TenantScope scope) {
            this.scope = scope;
        }

        @EventListener
        @Order(Ordered.HIGHEST_PRECEDENCE)
        public void onFinished(JiraSyncFinished event) {
            recorded.add(new RecordedFinished(
                    event,
                    readStatusFromNewConnection(event.workspaceId(), event.runId()),
                    TransactionSynchronizationManager.isActualTransactionActive(),
                    scope.currentWorkspaceId()));
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class Fixtures {
        static final DataSource A = TwoTenantDatabases.emptyDatabase("jira_sync_a");
        static final DataSource B = TwoTenantDatabases.emptyDatabase("jira_sync_b");

        @Bean
        @Primary
        WorkspaceLookup syncWorkspaces() {
            return new InMemoryWorkspaceLookup();
        }

        @Bean
        @Primary
        TwoTenantDatabases.RoutingTenantScope syncScope() {
            return new TwoTenantDatabases.RoutingTenantScope();
        }

        @Bean
        static BeanFactoryPostProcessor preferRoutingTestContext() {
            return factory ->
                    factory.getBeanDefinition("threadLocalTenantContext").setPrimary(false);
        }

        @Bean
        @Primary
        TenantContext syncTenantContext(TwoTenantDatabases.RoutingTenantScope scope) {
            return new TenantContext() {
                @Override
                public Optional<UUID> currentWorkspaceId() {
                    try {
                        return Optional.of(scope.currentWorkspaceId());
                    } catch (IllegalStateException unbound) {
                        return Optional.empty();
                    }
                }

                @Override
                public UUID requireWorkspaceId() {
                    return scope.currentWorkspaceId();
                }

                @Override
                public <T> T runIn(UUID workspaceId, Supplier<T> action) {
                    return scope.runIn(workspaceId, action);
                }

                @Override
                public void runIn(UUID workspaceId, Runnable action) {
                    scope.runIn(workspaceId, () -> {
                        action.run();
                        return null;
                    });
                }
            };
        }

        @Bean
        RecordingFinishedListener finishedListener(TenantScope scope) {
            return new RecordingFinishedListener(scope);
        }

        @Bean
        @Primary
        DataSource syncDataSource(TwoTenantDatabases.RoutingTenantScope scope) throws Exception {
            var migration = new SpringLiquibase();
            migration.setDataSource(B);
            migration.setResourceLoader(new DefaultResourceLoader());
            migration.setChangeLog("classpath:db/changelog/db.changelog-master.xml");
            migration.afterPropertiesSet();
            var router = new AbstractRoutingDataSource() {
                @Override
                protected Object determineCurrentLookupKey() {
                    return scope.peek();
                }
            };
            router.setTargetDataSources(Map.of(ACME, A, BETA, B));
            router.setDefaultTargetDataSource(A);
            router.setLenientFallback(false);
            return router;
        }
    }
}
