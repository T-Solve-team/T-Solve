package vn.tsolve.platform.metrics;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.MultiGauge;
import io.micrometer.core.instrument.MultiGauge.Row;
import io.micrometer.core.instrument.Tags;
import jakarta.annotation.PreDestroy;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import vn.tsolve.identity.dto.JiraSyncOutcomes;
import vn.tsolve.identity.service.AccountActivityReader;
import vn.tsolve.identity.service.JiraConnectionReader;
import vn.tsolve.identity.service.JiraSyncOutcomeReader;
import vn.tsolve.platform.registry.RegistryRepository;
import vn.tsolve.platform.registry.RegistryRepository.WorkspaceDatabase;
import vn.tsolve.platform.service.impl.ObjectFileStorage;
import vn.tsolve.project.dto.ProjectSyncOutcomes;
import vn.tsolve.project.service.ProjectSyncOutcomeReader;

/**
 * Publishes the five {@code tsolve.workspace.*} gauges of every Workspace in the Registry (STORY-016, AC-016.4 to
 * AC-016.7): at start-up and then every {@code TENANT_METRICS_INTERVAL_MINUTES}, in the web process only. Labels are
 * the site name (and the status on {@code info}); one failing reading drops only that gauge until the next good one.
 * The two Jira sync gauges carry {@code sync="users"} (identity) and {@code sync="projects"} (project-integration,
 * AC-015.9 to AC-015.11). {@code tsolve.jira.connected} is 1 or 0 per Workspace (AC-016.7).
 */
@Component
@Profile("!worker & !console")
@ConditionalOnExpression("!'${tsolve.registry.url:}'.isBlank() and !'${tsolve.storage.endpoint:}'.isBlank()")
public class WorkspaceGaugeCollector {

    private static final Logger log = LoggerFactory.getLogger(WorkspaceGaugeCollector.class);
    private static final String PREFIX = "tsolve.workspace.";
    private static final String DATABASE_BYTES = PREFIX + "database.bytes";
    private static final String OBJECT_BYTES = PREFIX + "object.storage.bytes";
    private static final String JOBS_WAITING = PREFIX + "jobs.waiting";
    private static final String JOBS_FAILED = PREFIX + "jobs.failed.24h";
    private static final String ACTIVE_USERS = "tsolve.active.users.24h";
    private static final String SYNC_SUCCESS = "tsolve.jira.sync.last.success.timestamp.seconds";
    private static final String SYNC_FAILURE = "tsolve.jira.sync.last.failure.timestamp.seconds";
    private static final String CONNECTED = "tsolve.jira.connected";
    private static final String USERS_SYNC = "users";
    private static final String PROJECTS_SYNC = "projects";
    private static final int LIST_PAGE_SIZE = 1000;
    private static final Duration CALL_TIMEOUT = Duration.ofSeconds(10);

    private interface Reading {
        long read() throws Exception;
    }

    private final RegistryRepository registry;
    private final ObjectFileStorage storage;
    private final JobCountReader jobs;
    private final AccountActivityReader activity;
    private final MultiGauge activeUsers;
    private final JiraSyncOutcomeReader outcomes;
    private final ProjectSyncOutcomeReader projectOutcomes;
    private final MultiGauge syncSuccess;
    private final MultiGauge syncFailure;
    private final JiraConnectionReader connections;
    private final MultiGauge connected;
    private final MultiGauge info;
    private final MultiGauge databaseBytes;
    private final MultiGauge objectBytes;
    private final MultiGauge jobsWaiting;
    private final MultiGauge jobsFailed;
    private final Duration callTimeout;
    // Its own thread: a slow run must not hold the shared scheduler thread of the other @Scheduled jobs. Not a bean on
    // purpose, an executor or TaskScheduler bean makes Boot's shared scheduler back off.
    private final ExecutorService runner = Executors.newSingleThreadExecutor(
            Thread.ofPlatform().daemon().name("workspace-gauges").factory());
    private Future<?> run = CompletableFuture.completedFuture(null);

    // The identity readers are optional beans: a context without identity publishes the platform gauges only.
    @Autowired
    WorkspaceGaugeCollector(
            RegistryRepository registry,
            ObjectFileStorage storage,
            JobCountReader jobs,
            MeterRegistry meters,
            MetricsIntervalProperties interval,
            ObjectProvider<AccountActivityReader> activity,
            ObjectProvider<JiraSyncOutcomeReader> outcomes,
            ObjectProvider<ProjectSyncOutcomeReader> projectOutcomes,
            ObjectProvider<JiraConnectionReader> connections) {
        this(
                registry,
                storage,
                jobs,
                meters,
                interval,
                activity.getIfAvailable(),
                outcomes.getIfAvailable(),
                projectOutcomes.getIfAvailable(),
                connections.getIfAvailable(),
                CALL_TIMEOUT);
    }

    public WorkspaceGaugeCollector(
            RegistryRepository registry,
            ObjectFileStorage storage,
            JobCountReader jobs,
            MeterRegistry meters,
            MetricsIntervalProperties interval) {
        this(registry, storage, jobs, meters, interval, null, null, null, null, CALL_TIMEOUT);
    }

    WorkspaceGaugeCollector(
            RegistryRepository registry,
            ObjectFileStorage storage,
            JobCountReader jobs,
            MeterRegistry meters,
            MetricsIntervalProperties interval,
            Duration callTimeout) {
        this(registry, storage, jobs, meters, interval, null, null, null, null, callTimeout);
    }

    /** The identity readers may be null: their gauges are then not published. */
    public WorkspaceGaugeCollector(
            RegistryRepository registry,
            ObjectFileStorage storage,
            JobCountReader jobs,
            MeterRegistry meters,
            MetricsIntervalProperties interval,
            AccountActivityReader activity,
            JiraSyncOutcomeReader outcomes) {
        this(registry, storage, jobs, meters, interval, activity, outcomes, null, null, CALL_TIMEOUT);
    }

    /** Any reader may be null: its gauges are then not published. */
    public WorkspaceGaugeCollector(
            RegistryRepository registry,
            ObjectFileStorage storage,
            JobCountReader jobs,
            MeterRegistry meters,
            MetricsIntervalProperties interval,
            AccountActivityReader activity,
            JiraSyncOutcomeReader outcomes,
            ProjectSyncOutcomeReader projectOutcomes) {
        this(registry, storage, jobs, meters, interval, activity, outcomes, projectOutcomes, null, CALL_TIMEOUT);
    }

    private WorkspaceGaugeCollector(
            RegistryRepository registry,
            ObjectFileStorage storage,
            JobCountReader jobs,
            MeterRegistry meters,
            MetricsIntervalProperties interval,
            AccountActivityReader activity,
            JiraSyncOutcomeReader outcomes,
            ProjectSyncOutcomeReader projectOutcomes,
            JiraConnectionReader connections,
            Duration callTimeout) {
        this.registry = registry;
        this.storage = storage;
        this.jobs = jobs;
        this.activity = activity;
        this.outcomes = outcomes;
        this.projectOutcomes = projectOutcomes;
        this.callTimeout = callTimeout;
        this.connections = connections;
        this.connected =
                connections == null ? null : MultiGauge.builder(CONNECTED).register(meters);
        boolean anySync = outcomes != null || projectOutcomes != null;
        this.syncSuccess = anySync ? MultiGauge.builder(SYNC_SUCCESS).register(meters) : null;
        this.syncFailure = anySync ? MultiGauge.builder(SYNC_FAILURE).register(meters) : null;
        this.activeUsers =
                activity == null ? null : MultiGauge.builder(ACTIVE_USERS).register(meters);
        this.info = MultiGauge.builder(PREFIX + "info").register(meters);
        this.databaseBytes =
                MultiGauge.builder(DATABASE_BYTES).baseUnit("bytes").register(meters);
        this.objectBytes = MultiGauge.builder(OBJECT_BYTES).baseUnit("bytes").register(meters);
        this.jobsWaiting = MultiGauge.builder(JOBS_WAITING).register(meters);
        this.jobsFailed = MultiGauge.builder(JOBS_FAILED).register(meters);
    }

    // Fixed delay with no initial delay: the first run is at start-up (once the scheduler starts), then every interval.
    // The interval comes from the @ConfigurationProperties bean, whose name is "<prefix>-<class name>".
    @Scheduled(
            fixedDelayString =
                    "#{@'tsolve.metrics-vn.tsolve.platform.metrics.MetricsIntervalProperties'.interval().toMillis()}")
    void scheduledRefresh() {
        // A run still going is not doubled or queued; the next interval tries again.
        if (run.isDone()) {
            run = runner.submit(this::refreshOrKeep);
        }
    }

    @PreDestroy
    void stop() {
        runner.shutdownNow();
    }

    private void refreshOrKeep() {
        try {
            refresh();
        } catch (RuntimeException e) {
            // The Registry could not be read: keep the last gauges. Type only, a message can hold a URL.
            log.warn("Workspace gauges not refreshed; cause={}", e.getClass().getSimpleName());
        }
    }

    public void refresh() {
        List<Row<?>> infoRows = new ArrayList<>();
        List<Row<?>> databaseRows = new ArrayList<>();
        List<Row<?>> objectRows = new ArrayList<>();
        List<Row<?>> waitingRows = new ArrayList<>();
        List<Row<?>> failedRows = new ArrayList<>();
        List<Row<?>> activeRows = new ArrayList<>();
        List<Row<?>> successRows = new ArrayList<>();
        List<Row<?>> failureRows = new ArrayList<>();
        List<Row<?>> connectedRows = new ArrayList<>();
        for (WorkspaceDatabase workspace : registry.findAllConnections()) {
            String site = workspace.siteName();
            Tags tags = Tags.of("workspace", site);
            infoRows.add(Row.of(tags.and("status", workspace.status().name()), 1));
            read(databaseRows, tags, site, DATABASE_BYTES, () -> registry.databaseSize(workspace.dbName()));
            read(
                    objectRows,
                    tags,
                    site,
                    OBJECT_BYTES,
                    () -> storage.prefixBytes(workspace.workspaceId() + "/", LIST_PAGE_SIZE, callTimeout));
            read(waitingRows, tags, site, JOBS_WAITING, () -> jobs.waiting(workspace.workspaceId()));
            read(failedRows, tags, site, JOBS_FAILED, () -> jobs.failedLast24h(workspace.workspaceId()));
            if (activity != null) {
                read(
                        activeRows,
                        tags,
                        site,
                        ACTIVE_USERS,
                        () -> activity.activeAccountsInLast24Hours(workspace.workspaceId()));
            }
            if (connections != null) {
                read(
                        connectedRows,
                        tags,
                        site,
                        CONNECTED,
                        () -> connections.isConnected(workspace.workspaceId()) ? 1 : 0);
            }
            if (outcomes != null) {
                readSync(successRows, failureRows, tags, USERS_SYNC, workspace, () -> {
                    JiraSyncOutcomes latest = outcomes.latestOutcomes(workspace.workspaceId());
                    return new SyncTimes(latest.lastSuccessAt(), latest.lastFailureAt());
                });
            }
            if (projectOutcomes != null) {
                readSync(successRows, failureRows, tags, PROJECTS_SYNC, workspace, () -> {
                    ProjectSyncOutcomes latest = projectOutcomes.latestOutcomes(workspace.workspaceId());
                    return new SyncTimes(latest.lastSuccessAt(), latest.lastFailureAt());
                });
            }
        }
        info.register(infoRows, true);
        databaseBytes.register(databaseRows, true);
        objectBytes.register(objectRows, true);
        jobsWaiting.register(waitingRows, true);
        jobsFailed.register(failedRows, true);
        if (activeUsers != null) {
            activeUsers.register(activeRows, true);
        }
        if (connected != null) {
            connected.register(connectedRows, true);
        }
        if (syncSuccess != null) {
            syncSuccess.register(successRows, true);
            syncFailure.register(failureRows, true);
        }
    }

    private record SyncTimes(Instant lastSuccessAt, Instant lastFailureAt) {}

    private interface SyncReading {
        SyncTimes read() throws Exception;
    }

    /**
     * One read per Workspace and sync: a missing outcome gets no series, a failed read drops both series of that
     * Workspace and sync only (AC-013.24, AC-015.11).
     */
    private void readSync(
            List<Row<?>> successRows,
            List<Row<?>> failureRows,
            Tags workspaceTags,
            String sync,
            WorkspaceDatabase workspace,
            SyncReading reading) {
        Tags tags = workspaceTags.and("sync", sync);
        try {
            SyncTimes latest = reading.read();
            if (latest.lastSuccessAt() != null) {
                successRows.add(Row.of(tags, latest.lastSuccessAt().getEpochSecond()));
            }
            if (latest.lastFailureAt() != null) {
                failureRows.add(Row.of(tags, latest.lastFailureAt().getEpochSecond()));
            }
        } catch (Exception e) {
            log.warn(
                    "Workspace gauge dropped; workspace={}, gauge={}, sync={}, cause={}",
                    workspace.siteName(),
                    "tsolve_jira_sync_*_timestamp_seconds",
                    sync,
                    e.getClass().getSimpleName());
        }
    }

    /** Adds the reading, or logs the site name and the gauge name only (no URL, no message: they can hold a secret). */
    private static void read(List<Row<?>> rows, Tags tags, String site, String gauge, Reading reading) {
        try {
            rows.add(Row.of(tags, reading.read()));
        } catch (Exception e) {
            log.warn(
                    "Workspace gauge dropped; workspace={}, gauge={}, cause={}",
                    site,
                    gauge,
                    e.getClass().getSimpleName());
        }
    }
}
