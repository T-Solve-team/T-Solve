package vn.tsolve.platform.metrics;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.MultiGauge;
import io.micrometer.core.instrument.MultiGauge.Row;
import io.micrometer.core.instrument.Tags;
import jakarta.annotation.PreDestroy;
import java.time.Duration;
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
import vn.tsolve.identity.service.JiraSyncOutcomeReader;
import vn.tsolve.platform.registry.RegistryRepository;
import vn.tsolve.platform.registry.RegistryRepository.WorkspaceDatabase;
import vn.tsolve.platform.service.impl.ObjectFileStorage;

/**
 * Publishes the five {@code tsolve.workspace.*} gauges of every Workspace in the Registry (STORY-016, AC-016.4 to
 * AC-016.7): at start-up and then every {@code TENANT_METRICS_INTERVAL_MINUTES}, in the web process only. Labels are
 * the site name (and the status on {@code info}); one failing reading drops only that gauge until the next good one.
 */
@Component
@Profile("!worker")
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
    private static final String USERS_SYNC = "users";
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
    private final MultiGauge syncSuccess;
    private final MultiGauge syncFailure;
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
            ObjectProvider<JiraSyncOutcomeReader> outcomes) {
        this(
                registry,
                storage,
                jobs,
                meters,
                interval,
                activity.getIfAvailable(),
                outcomes.getIfAvailable(),
                CALL_TIMEOUT);
    }

    public WorkspaceGaugeCollector(
            RegistryRepository registry,
            ObjectFileStorage storage,
            JobCountReader jobs,
            MeterRegistry meters,
            MetricsIntervalProperties interval) {
        this(registry, storage, jobs, meters, interval, null, null, CALL_TIMEOUT);
    }

    WorkspaceGaugeCollector(
            RegistryRepository registry,
            ObjectFileStorage storage,
            JobCountReader jobs,
            MeterRegistry meters,
            MetricsIntervalProperties interval,
            Duration callTimeout) {
        this(registry, storage, jobs, meters, interval, null, null, callTimeout);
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
        this(registry, storage, jobs, meters, interval, activity, outcomes, CALL_TIMEOUT);
    }

    private WorkspaceGaugeCollector(
            RegistryRepository registry,
            ObjectFileStorage storage,
            JobCountReader jobs,
            MeterRegistry meters,
            MetricsIntervalProperties interval,
            AccountActivityReader activity,
            JiraSyncOutcomeReader outcomes,
            Duration callTimeout) {
        this.registry = registry;
        this.storage = storage;
        this.jobs = jobs;
        this.activity = activity;
        this.outcomes = outcomes;
        this.callTimeout = callTimeout;
        this.syncSuccess =
                outcomes == null ? null : MultiGauge.builder(SYNC_SUCCESS).register(meters);
        this.syncFailure =
                outcomes == null ? null : MultiGauge.builder(SYNC_FAILURE).register(meters);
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
            if (outcomes != null) {
                readSync(successRows, failureRows, tags.and("sync", USERS_SYNC), workspace);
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
        if (outcomes != null) {
            syncSuccess.register(successRows, true);
            syncFailure.register(failureRows, true);
        }
    }

    /** One read per Workspace: a missing outcome gets no series, a failed read drops both of that Workspace. */
    private void readSync(List<Row<?>> successRows, List<Row<?>> failureRows, Tags tags, WorkspaceDatabase workspace) {
        try {
            JiraSyncOutcomes latest = outcomes.latestOutcomes(workspace.workspaceId());
            if (latest.lastSuccessAt() != null) {
                successRows.add(Row.of(tags, latest.lastSuccessAt().getEpochSecond()));
            }
            if (latest.lastFailureAt() != null) {
                failureRows.add(Row.of(tags, latest.lastFailureAt().getEpochSecond()));
            }
        } catch (Exception e) {
            log.warn(
                    "Workspace gauge dropped; workspace={}, gauge={}, cause={}",
                    workspace.siteName(),
                    "tsolve_jira_sync_*_timestamp_seconds",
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
