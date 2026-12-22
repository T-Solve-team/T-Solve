package vn.tsolve.platform.metrics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.Meter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Tag;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.io.ByteArrayInputStream;
import java.net.ServerSocket;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import javax.sql.DataSource;
import org.jobrunr.jobs.mappers.JobMapper;
import org.jobrunr.scheduling.JobRequestScheduler;
import org.jobrunr.storage.StorageProvider;
import org.jobrunr.storage.sql.postgres.PostgresStorageProvider;
import org.jobrunr.utils.mapper.jackson.JacksonJsonMapper;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.boot.test.context.assertj.AssertableApplicationContext;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.ScheduledAnnotationBeanPostProcessor;
import org.springframework.scheduling.config.IntervalTask;
import org.springframework.scheduling.config.ScheduledTask;
import org.springframework.scheduling.support.ScheduledMethodRunnable;
import vn.tsolve.common.tenant.RoutingRunner;
import vn.tsolve.common.tenant.ThreadLocalTenantContext;
import vn.tsolve.common.tenant.TwoWorkspaceDatabases;
import vn.tsolve.platform.config.StorageConfig;
import vn.tsolve.platform.dto.WorkspaceStatus;
import vn.tsolve.platform.registry.RegistryRepository;
import vn.tsolve.platform.service.impl.ObjectFileStorage;
import vn.tsolve.review.dto.ReviewExpiryJobRequest;
import vn.tsolve.support.GarageTestBase;
import vn.tsolve.support.PostgresTestBase;

/**
 * The five {@code tsolve.workspace.*} gauges of {@link WorkspaceGaugeCollector} (KAN-523 Task 32; AC-016.4 to
 * AC-016.7) over two real Workspaces: the shared PostgreSQL server (real Registry user from the init script), the
 * shared Garage and a Jobs database whose {@code jobrunr_jobs} table JobRunr creates itself. The context is an
 * {@code ApplicationContextRunner} over the production Registry and storage configuration (as {@code TenantRoutingIT}
 * does), so the shared Spring test context is not split and no container is added.
 */
@ExtendWith(OutputCaptureExtension.class)
class WorkspaceGaugeCollectorIT {

    private static final String INFO = "tsolve_workspace_info";
    private static final String DATABASE_BYTES = "tsolve_workspace_database_bytes";
    private static final String OBJECT_BYTES = "tsolve_workspace_object_storage_bytes";
    private static final String JOBS_WAITING = "tsolve_workspace_jobs_waiting";
    private static final String JOBS_FAILED = "tsolve_workspace_jobs_failed_24h";
    private static final List<String> ALL_FIVE = List.of(INFO, DATABASE_BYTES, OBJECT_BYTES, JOBS_WAITING, JOBS_FAILED);
    private static final Pattern UUID_SHAPE =
            Pattern.compile("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");

    /** For the tests that change nothing in the Registry. */
    private static TwoWorkspaceDatabases shared;

    /** An empty Jobs database (table created by JobRunr) for the tests that do not look at jobs. */
    private static JobsDatabase sharedJobs;

    @BeforeAll
    static void createSharedFixtures() throws Exception {
        shared = TwoWorkspaceDatabases.create("wgc");
        sharedJobs = JobsDatabase.create();
    }

    @AfterAll
    static void closeSharedFixtures() {
        sharedJobs.close();
    }

    // ---- A. the gauges ----

    @Test
    @DisplayName("AC-016.4 AC-016.7 one info gauge per Workspace = 1, labelled by site name and status only")
    void publishesInfoPerWorkspaceWithItsStatus_AC_016_4_AC_016_7() {
        run(shared, sharedJobs.dataSource(), GarageTestBase.endpoint(), harness -> {
            harness.collector.refresh();

            List<Gauge> info = gauges(harness.meters, INFO);
            assertThat(info).hasSize(2);
            for (UUID id : List.of(shared.a(), shared.b())) {
                Gauge gauge = single(harness.meters, INFO, shared.siteName(id));
                assertThat(gauge.value()).isEqualTo(1.0);
                assertThat(tags(gauge))
                        .containsExactlyInAnyOrderEntriesOf(
                                Map.of("workspace", shared.siteName(id), "status", "ACTIVE"));
            }
            assertNoUuidOrEmailInTags(harness.meters);
        });
    }

    @Test
    @DisplayName("AC-016.4 edge 108 a Suspended Workspace keeps its gauges with status SUSPENDED and no stale ACTIVE")
    void keepsASuspendedWorkspacesGaugesWithStatusSuspended_AC_016_4_edge_108() throws Exception {
        TwoWorkspaceDatabases databases = TwoWorkspaceDatabases.create("wgs");
        run(databases, sharedJobs.dataSource(), GarageTestBase.endpoint(), harness -> {
            harness.collector.refresh();
            String site = databases.siteName(databases.b());
            assertThat(tags(single(harness.meters, INFO, site))).containsEntry("status", "ACTIVE");

            databases.setStatus(databases.b(), WorkspaceStatus.SUSPENDED);
            harness.collector.refresh();

            List<Gauge> infoOfB = gaugesOf(harness.meters, INFO, site);
            assertThat(infoOfB).hasSize(1);
            assertThat(tags(infoOfB.get(0))).containsEntry("status", "SUSPENDED");
            assertThat(infoOfB.get(0).value()).isEqualTo(1.0);
            for (String name : List.of(DATABASE_BYTES, OBJECT_BYTES, JOBS_WAITING, JOBS_FAILED)) {
                assertThat(gaugesOf(harness.meters, name, site))
                        .as("%s of the suspended Workspace", name)
                        .hasSize(1);
            }
        });
    }

    @Test
    @DisplayName("AC-016.5 AC-016.7 BUG-544 the exact database size is read by the Registry user (pg_read_all_stats) "
            + "per Workspace")
    void publishesEachDatabaseSizeReadByTheRegistryUser_AC_016_5_AC_016_7_BUG_544() throws Exception {
        // Autovacuum grows and shrinks a database that was ever connected to, between any two readings (BUG-544). It
        // skips one that never was: nobody may connect to these two, so their sizes are exact.
        TwoWorkspaceDatabases databases = TwoWorkspaceDatabases.create("wgz");
        String copyOfA = databases.databaseName(databases.a()) + "_copy";
        try (Connection superuser = PostgresTestBase.superuserConnection("postgres");
                Statement statement = superuser.createStatement()) {
            statement.execute("CREATE DATABASE \"" + copyOfA + "\" TEMPLATE \"" + databases.databaseName(databases.a())
                    + "\" ALLOW_CONNECTIONS false");
        }
        databases.setDbName(databases.a(), copyOfA);
        databases.setDbName(databases.b(), "template0");
        long sizeOfA = databaseSize(copyOfA);
        long sizeOfB = databaseSize("template0");
        assertThat(sizeOfA).as("different sizes, so a swap is seen").isNotEqualTo(sizeOfB);

        run(databases, sharedJobs.dataSource(), GarageTestBase.endpoint(), harness -> {
            harness.collector.refresh();

            Gauge gaugeOfA = single(harness.meters, DATABASE_BYTES, databases.siteName(databases.a()));
            Gauge gaugeOfB = single(harness.meters, DATABASE_BYTES, databases.siteName(databases.b()));
            assertThat(gaugeOfA.value()).isEqualTo(sizeOfA);
            assertThat(gaugeOfB.value()).isEqualTo(sizeOfB);
            assertThat(tags(gaugeOfA)).containsOnlyKeys("workspace");
            assertThat(tags(gaugeOfB)).containsOnlyKeys("workspace");
        });
    }

    @Test
    @DisplayName("AC-016.5 AC-016.7 object bytes are the fresh sum of the sizes under each Workspace prefix")
    void sumsObjectBytesUnderEachWorkspacePrefix_AC_016_5_AC_016_7() {
        run(shared, sharedJobs.dataSource(), GarageTestBase.endpoint(), harness -> {
            String siteA = shared.siteName(shared.a());
            String siteB = shared.siteName(shared.b());

            harness.collector.refresh();
            assertThat(single(harness.meters, OBJECT_BYTES, siteA).value()).isZero();
            assertThat(single(harness.meters, OBJECT_BYTES, siteB).value()).isZero();

            harness.store(shared.a(), 3);
            harness.store(shared.a(), 5);
            harness.store(shared.b(), 7);
            harness.collector.refresh();
            assertThat(single(harness.meters, OBJECT_BYTES, siteA).value()).isEqualTo(8.0);
            assertThat(single(harness.meters, OBJECT_BYTES, siteB).value()).isEqualTo(7.0);
            assertThat(tags(single(harness.meters, OBJECT_BYTES, siteA))).containsOnlyKeys("workspace");

            harness.store(shared.a(), 10);
            harness.collector.refresh();
            assertThat(single(harness.meters, OBJECT_BYTES, siteA).value()).isEqualTo(18.0);
            assertThat(single(harness.meters, OBJECT_BYTES, siteB).value()).isEqualTo(7.0);
        });
    }

    @Test
    @DisplayName("AC-016.5 AC-016.7 edge 107 jobs waiting and failed in 24 h per Workspace, in UTC, "
            + "a job naming two Workspaces counts for each")
    void countsJobsWaitingAndFailedIn24HoursPerWorkspace_AC_016_5_AC_016_7_edge_107() throws Exception {
        JobsDatabase jobs = JobsDatabase.create();
        TimeZone previous = TimeZone.getDefault();
        try {
            jobs.enqueueFor(shared.a(), "ENQUEUED", 0);
            jobs.enqueueFor(shared.a(), "ENQUEUED", 0);
            jobs.enqueueFor(shared.a(), "FAILED", 20);
            jobs.enqueueFor(shared.a(), "FAILED", 26);
            jobs.enqueueFor(shared.a(), "SUCCEEDED", 0);
            jobs.enqueueFor(shared.a(), "PROCESSING", 0);
            jobs.enqueueFor(shared.b(), "ENQUEUED", 0);
            jobs.enqueueFor(UUID.randomUUID(), "ENQUEUED", 0); // names neither Workspace: counted for none
            jobs.enqueueNaming(shared.a(), shared.b(), "ENQUEUED"); // edge 107: counted for each

            // the session zone is 7 h ahead of the UTC that JobRunr writes: a naive window is 7 h off
            TimeZone.setDefault(TimeZone.getTimeZone("Asia/Ho_Chi_Minh"));
            run(shared, jobs.dataSource(), GarageTestBase.endpoint(), harness -> {
                harness.collector.refresh();

                String siteA = shared.siteName(shared.a());
                String siteB = shared.siteName(shared.b());
                assertThat(single(harness.meters, JOBS_WAITING, siteA).value()).isEqualTo(3.0);
                assertThat(single(harness.meters, JOBS_FAILED, siteA).value()).isEqualTo(1.0);
                assertThat(single(harness.meters, JOBS_WAITING, siteB).value()).isEqualTo(2.0);
                assertThat(single(harness.meters, JOBS_FAILED, siteB).value()).isZero();
                for (String name : List.of(JOBS_WAITING, JOBS_FAILED)) {
                    assertThat(tags(single(harness.meters, name, siteA))).containsOnlyKeys("workspace");
                }
            });
        } finally {
            TimeZone.setDefault(previous);
            jobs.close();
        }
    }

    @Test
    @DisplayName("AC-016.5 edge 124 edge 125 the gauges are measured at start-up and every interval in the web "
            + "process only; an empty interval means 15, zero or less refuses start-up naming the variable")
    void measuresAtStartUpThenEveryIntervalInTheWebProcessOnly_AC_016_5_edge_124_edge_125() {
        Map<String, String> variables = variables(shared, GarageTestBase.endpoint());
        // (a) once at start-up, with no refresh() call; (b) the interval of the scheduled task, default 15
        wired(variables, Map.of()).run(context -> {
            assertThat(context).hasNotFailed();
            MeterRegistry meters = context.getBean(MeterRegistry.class);
            await().atMost(Duration.ofSeconds(60)).untilAsserted(() -> {
                for (UUID id : List.of(shared.a(), shared.b())) {
                    for (String name : ALL_FIVE) {
                        assertThat(gaugesOf(meters, name, shared.siteName(id)))
                                .as("%s of %s after start-up", name, shared.siteName(id))
                                .hasSize(1);
                    }
                }
            });
            assertThat(collectorInterval(context)).isEqualTo(Duration.ofMinutes(15));
        });
        wired(variables, Map.of("TENANT_METRICS_INTERVAL_MINUTES", "5")).run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(collectorInterval(context)).isEqualTo(Duration.ofMinutes(5));
        });
        wired(variables, Map.of("TENANT_METRICS_INTERVAL_MINUTES", "")).run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(collectorInterval(context)).isEqualTo(Duration.ofMinutes(15));
        });
        wired(variables, Map.of("TENANT_METRICS_INTERVAL_MINUTES", "0")).run(context -> {
            assertThat(context).hasFailed();
            assertThat(context.getStartupFailure()).hasStackTraceContaining("TENANT_METRICS_INTERVAL_MINUTES");
        });

        // (c) the worker process (same image) runs no collector and publishes no Workspace gauge
        wired(variables, Map.of())
                .withPropertyValues("spring.profiles.active=worker")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).doesNotHaveBean(WorkspaceGaugeCollector.class);
                    assertThat(workspaceMeters(context.getBean(MeterRegistry.class)))
                            .isEmpty();
                });

        // (d) the value rules of TENANT_METRICS_INTERVAL_MINUTES
        assertThat(new MetricsIntervalProperties(null).interval()).isEqualTo(Duration.ofMinutes(15));
        assertThat(new MetricsIntervalProperties(5).interval()).isEqualTo(Duration.ofMinutes(5));
        for (int invalid : new int[] {0, -1}) {
            assertThatThrownBy(() -> new MetricsIntervalProperties(invalid).interval())
                    .hasMessageContaining("TENANT_METRICS_INTERVAL_MINUTES");
        }
    }

    // ---- B. one failing reading drops only its own gauge ----

    @Test
    @DisplayName("AC-016.6 edge 105 a database that cannot be read drops only its gauge until the next good reading")
    void dropsOnlyTheUnreadableDatabaseGaugeUntilTheNextGoodReading_AC_016_6_edge_105(CapturedOutput output)
            throws Exception {
        TwoWorkspaceDatabases databases = TwoWorkspaceDatabases.create("wgd");
        String siteA = databases.siteName(databases.a());
        String siteB = databases.siteName(databases.b());
        run(databases, sharedJobs.dataSource(), GarageTestBase.endpoint(), harness -> {
            databases.setDbName(databases.b(), "no_such_database_" + System.nanoTime());
            harness.collector.refresh();

            assertThat(gaugesOf(harness.meters, DATABASE_BYTES, siteB)).isEmpty();
            for (String name : List.of(INFO, OBJECT_BYTES, JOBS_WAITING, JOBS_FAILED)) {
                assertThat(gaugesOf(harness.meters, name, siteB))
                        .as("%s of the Workspace with the unreadable database", name)
                        .hasSize(1);
            }
            for (String name : ALL_FIVE) {
                assertThat(gaugesOf(harness.meters, name, siteA))
                        .as("%s of the healthy Workspace", name)
                        .hasSize(1);
            }
            assertLoggedWithoutSecrets(output, databases, siteB, "database[._]bytes");

            databases.setDbName(databases.b(), databases.databaseName(databases.b()));
            harness.collector.refresh();
            assertThat(gaugesOf(harness.meters, DATABASE_BYTES, siteB)).hasSize(1);
        });
    }

    @Test
    @DisplayName("AC-016.6 edge 106 Garage down drops only the storage gauges; the others stay")
    void dropsOnlyStorageGaugesWhenGarageIsDown_AC_016_6_edge_106(CapturedOutput output) throws Exception {
        String closedEndpoint;
        try (ServerSocket socket = new ServerSocket(0)) {
            closedEndpoint = "http://127.0.0.1:" + socket.getLocalPort();
        }
        run(shared, sharedJobs.dataSource(), closedEndpoint, harness -> {
            harness.collector.refresh();

            for (UUID id : List.of(shared.a(), shared.b())) {
                String site = shared.siteName(id);
                assertThat(gaugesOf(harness.meters, OBJECT_BYTES, site)).isEmpty();
                for (String name : List.of(INFO, DATABASE_BYTES, JOBS_WAITING, JOBS_FAILED)) {
                    assertThat(gaugesOf(harness.meters, name, site))
                            .as("%s of %s with Garage down", name, site)
                            .hasSize(1);
                }
                assertLoggedWithoutSecrets(output, shared, site, "object[._]storage");
            }
        });
    }

    @Test
    @DisplayName("AC-016.6 the Jobs database down drops only the job gauges; the others stay")
    void dropsOnlyJobGaugesWhenTheJobsDatabaseIsDown_AC_016_6(CapturedOutput output) throws Exception {
        JobsDatabase jobs = JobsDatabase.create();
        try {
            jobs.allowConnections(false);
            run(shared, jobs.dataSource(), GarageTestBase.endpoint(), harness -> {
                harness.collector.refresh();

                for (UUID id : List.of(shared.a(), shared.b())) {
                    String site = shared.siteName(id);
                    assertThat(gaugesOf(harness.meters, JOBS_WAITING, site)).isEmpty();
                    assertThat(gaugesOf(harness.meters, JOBS_FAILED, site)).isEmpty();
                    for (String name : List.of(INFO, DATABASE_BYTES, OBJECT_BYTES)) {
                        assertThat(gaugesOf(harness.meters, name, site))
                                .as("%s of %s with the Jobs database down", name, site)
                                .hasSize(1);
                    }
                    assertLoggedWithoutSecrets(output, shared, site, "jobs[._](waiting|failed)");
                }
                assertThat(output.getAll()).doesNotContain(PostgresTestBase.JOBS_PASSWORD);
            });
        } finally {
            jobs.allowConnections(true);
            jobs.close();
        }
    }

    @Test
    @DisplayName("AC-016.6 edge 151 a Jobs database that stalls is given up and drops only the job gauges")
    void dropsOnlyJobGaugesWhenTheJobsDatabaseStalls_AC_016_6_edge_151() throws Exception {
        JobsDatabase jobs = JobsDatabase.create();
        try {
            run(shared, jobs.dataSource(), GarageTestBase.endpoint(), harness -> {
                SimpleMeterRegistry meters = new SimpleMeterRegistry();
                WorkspaceGaugeCollector collector = new WorkspaceGaugeCollector(
                        harness.context().getBean(RegistryRepository.class),
                        harness.storage(),
                        new JobCountReader(
                                PostgresTestBase.url(jobs.name),
                                PostgresTestBase.JOBS_USER,
                                PostgresTestBase.JOBS_PASSWORD,
                                Duration.ofSeconds(1)),
                        meters,
                        new MetricsIntervalProperties(null));

                // the server accepts the connection, then the count query waits on this lock for ever
                try (Connection holder = jobs.dataSource().getConnection();
                        Statement lock = holder.createStatement()) {
                    holder.setAutoCommit(false);
                    lock.execute("LOCK TABLE jobrunr_jobs IN ACCESS EXCLUSIVE MODE");

                    CompletableFuture<Void> refresh = CompletableFuture.runAsync(collector::refresh);

                    assertThat(refresh).succeedsWithin(Duration.ofSeconds(20));
                    for (UUID id : List.of(shared.a(), shared.b())) {
                        String site = shared.siteName(id);
                        assertThat(gaugesOf(meters, JOBS_WAITING, site)).isEmpty();
                        assertThat(gaugesOf(meters, JOBS_FAILED, site)).isEmpty();
                        for (String name : List.of(INFO, DATABASE_BYTES, OBJECT_BYTES)) {
                            assertThat(gaugesOf(meters, name, site))
                                    .as("%s of %s with the Jobs database stalled", name, site)
                                    .hasSize(1);
                        }
                    }
                }
            });
        } finally {
            jobs.close();
        }
    }

    // ---- C. rows that disappear, many pages ----

    @Test
    @DisplayName("AC-016.4 edge 126 a Workspace deleted from the Registry has no gauge at the next run")
    void removesAWorkspaceDeletedFromTheRegistryAtTheNextRun_AC_016_4_edge_126() throws Exception {
        TwoWorkspaceDatabases databases = TwoWorkspaceDatabases.create("wgr");
        run(databases, sharedJobs.dataSource(), GarageTestBase.endpoint(), harness -> {
            harness.collector.refresh();
            String siteA = databases.siteName(databases.a());
            String siteB = databases.siteName(databases.b());
            for (String name : ALL_FIVE) {
                assertThat(gaugesOf(harness.meters, name, siteB)).hasSize(1);
            }

            databases.deleteRow(databases.b());
            harness.collector.refresh();

            assertThat(workspaceMeters(harness.meters))
                    .noneMatch(meter -> siteB.equals(meter.getId().getTag("workspace")));
            for (String name : ALL_FIVE) {
                assertThat(gaugesOf(harness.meters, name, siteA))
                        .as("%s of the Workspace that stays", name)
                        .hasSize(1);
            }
        });
    }

    @Test
    @DisplayName("AC-016.5 edge 122 object sizes are summed across list pages, not only the first")
    void sumsObjectSizesAcrossListPages_AC_016_5_edge_122() {
        run(shared, sharedJobs.dataSource(), GarageTestBase.endpoint(), harness -> {
            UUID workspace = UUID.randomUUID();
            harness.store(workspace, 3);
            harness.store(workspace, 4);
            harness.store(workspace, 5);

            assertThat(harness.storage().prefixBytes(workspace + "/", 2)).isEqualTo(12L);
        });
    }

    // ---- helpers ----

    private interface Body {
        void run(Harness harness) throws Exception;
    }

    /** The collector built with {@code new} over the production Registry and storage beans of a started context. */
    private static void run(
            TwoWorkspaceDatabases databases, DataSource jobsDataSource, String storageEndpoint, Body body) {
        RoutingRunner.routing(variables(databases, storageEndpoint))
                .withUserConfiguration(StorageConfig.class)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    SimpleMeterRegistry meters = new SimpleMeterRegistry();
                    WorkspaceGaugeCollector collector = new WorkspaceGaugeCollector(
                            context.getBean(RegistryRepository.class),
                            context.getBean(ObjectFileStorage.class),
                            new JobCountReader(jobsDataSource),
                            meters,
                            new MetricsIntervalProperties(null));
                    body.run(new Harness(context, meters, collector));
                });
    }

    /**
     * The production wiring of the collector in a plain context: it must be a bean of its own (registered by class,
     * so its own annotations decide the profile and the schedule), its dependencies come from the Registry and storage
     * configuration, a Jobs reader and a meter registry given here, and {@link MetricsIntervalProperties} comes from
     * the {@code @ConfigurationProperties} scan of its package, bound from {@code TENANT_METRICS_INTERVAL_MINUTES}.
     */
    private static ApplicationContextRunner wired(Map<String, String> variables, Map<String, String> extra) {
        Map<String, String> all = new HashMap<>(variables);
        all.putAll(extra);
        return RoutingRunner.routing(all)
                .withUserConfiguration(StorageConfig.class, Wiring.class, WorkspaceGaugeCollector.class)
                .withBean(MeterRegistry.class, SimpleMeterRegistry::new)
                .withBean(JobCountReader.class, () -> new JobCountReader(sharedJobs.dataSource()));
    }

    @Configuration(proxyBeanMethods = false)
    @EnableScheduling
    @ConfigurationPropertiesScan(basePackageClasses = WorkspaceGaugeCollector.class)
    static class Wiring {}

    private static Map<String, String> variables(TwoWorkspaceDatabases databases, String storageEndpoint) {
        Map<String, String> variables = new HashMap<>(databases.routingVariables());
        variables.put("FILE_STORAGE_ENDPOINT", storageEndpoint);
        variables.put("FILE_STORAGE_ACCESS_KEY", GarageTestBase.accessKey());
        variables.put("FILE_STORAGE_SECRET_KEY", GarageTestBase.secretKey());
        variables.put("FILE_STORAGE_BUCKET", GarageTestBase.bucket());
        variables.put("FILE_STORAGE_PUBLIC_URL_PATTERN", "http://{site}.localhost:" + GarageTestBase.s3Port());
        return variables;
    }

    private record Harness(
            AssertableApplicationContext context, SimpleMeterRegistry meters, WorkspaceGaugeCollector collector) {

        ObjectFileStorage storage() {
            return context.getBean(ObjectFileStorage.class);
        }

        /** Stores one file of {@code size} bytes under the Workspace's prefix, bound as a request would be. */
        void store(UUID workspaceId, int size) {
            context.getBean(ThreadLocalTenantContext.class)
                    .runIn(workspaceId, (Runnable) () -> storage().store(new ByteArrayInputStream(new byte[size])));
        }
    }

    /** The interval of the one task scheduled on the collector, as the scheduler sees it. */
    private static Duration collectorInterval(AssertableApplicationContext context) {
        List<Duration> intervals =
                context.getBean(ScheduledAnnotationBeanPostProcessor.class).getScheduledTasks().stream()
                        .map(ScheduledTask::getTask)
                        .filter(task -> task instanceof IntervalTask)
                        .filter(task -> task.getRunnable() instanceof ScheduledMethodRunnable method
                                && method.getTarget() instanceof WorkspaceGaugeCollector)
                        .map(task -> ((IntervalTask) task).getIntervalDuration())
                        .toList();
        assertThat(intervals).as("tasks scheduled on the collector").hasSize(1);
        return intervals.get(0);
    }

    private static String prometheusName(Meter.Id id) {
        String name = id.getName().replace('.', '_').replace('-', '_');
        String unit = id.getBaseUnit();
        return unit != null && !name.endsWith("_" + unit) ? name + "_" + unit : name;
    }

    private static List<Gauge> gauges(MeterRegistry meters, String prometheusName) {
        return meters.getMeters().stream()
                .filter(Gauge.class::isInstance)
                .map(Gauge.class::cast)
                .filter(gauge -> prometheusName(gauge.getId()).equals(prometheusName))
                .toList();
    }

    private static List<Gauge> gaugesOf(MeterRegistry meters, String prometheusName, String site) {
        return gauges(meters, prometheusName).stream()
                .filter(gauge -> site.equals(gauge.getId().getTag("workspace")))
                .toList();
    }

    private static Gauge single(MeterRegistry meters, String prometheusName, String site) {
        List<Gauge> found = gaugesOf(meters, prometheusName, site);
        assertThat(found).as("%s for %s", prometheusName, site).hasSize(1);
        return found.get(0);
    }

    private static List<Meter> workspaceMeters(MeterRegistry meters) {
        return meters.getMeters().stream()
                .filter(meter -> meter.getId().getName().startsWith("tsolve.workspace."))
                .toList();
    }

    private static Map<String, String> tags(Meter meter) {
        return meter.getId().getTags().stream().collect(Collectors.toMap(Tag::getKey, Tag::getValue));
    }

    private static void assertNoUuidOrEmailInTags(MeterRegistry meters) {
        for (Meter meter : workspaceMeters(meters)) {
            for (Tag tag : meter.getId().getTags()) {
                assertThat(tag.getValue())
                        .as("tag %s of %s", tag.getKey(), meter.getId().getName())
                        .doesNotMatch(UUID_SHAPE)
                        .doesNotContain("@");
            }
        }
    }

    /** A log line names the site and the gauge; no secret, key, password or JDBC URL is in the output. */
    private static void assertLoggedWithoutSecrets(
            CapturedOutput output, TwoWorkspaceDatabases databases, String site, String gaugePattern) {
        List<String> lines =
                output.getAll().lines().filter(line -> line.contains(site)).toList();
        assertThat(lines).as("log lines naming %s", site).anySatisfy(line -> assertThat(line)
                .containsPattern(gaugePattern));
        assertThat(String.join("\n", lines)).doesNotContain("jdbc:");
        assertThat(output.getAll())
                .doesNotContain(databases.secrets())
                .doesNotContain(GarageTestBase.accessKey())
                .doesNotContain(GarageTestBase.secretKey());
    }

    private static long databaseSize(String database) throws SQLException {
        try (Connection superuser = PostgresTestBase.superuserConnection("postgres");
                PreparedStatement select = superuser.prepareStatement("SELECT pg_database_size(?)")) {
            select.setString(1, database);
            try (ResultSet rows = select.executeQuery()) {
                rows.next();
                return rows.getLong(1);
            }
        }
    }

    /** A Jobs database of its own whose {@code jobrunr_jobs} table JobRunr creates; rows are real serialised jobs. */
    private static final class JobsDatabase {

        private static final AtomicInteger COUNTER = new AtomicInteger();
        private static final ObjectMapper JSON = new ObjectMapper();

        private final String name;
        private final DataSource dataSource;
        private final StorageProvider storage;
        private final JobRequestScheduler scheduler;

        private JobsDatabase(String name) {
            this.name = name;
            this.dataSource = new DriverManagerDataSource(
                    PostgresTestBase.url(name), PostgresTestBase.JOBS_USER, PostgresTestBase.JOBS_PASSWORD);
            this.storage = new PostgresStorageProvider(dataSource);
            this.storage.setJobMapper(new JobMapper(new JacksonJsonMapper()));
            this.scheduler = new JobRequestScheduler(storage);
        }

        static JobsDatabase create() throws SQLException {
            String name =
                    "gauge_jobs_" + COUNTER.incrementAndGet() + "_" + Long.toString(System.nanoTime() % 100000, 36);
            try (Connection superuser = PostgresTestBase.superuserConnection("postgres");
                    Statement statement = superuser.createStatement()) {
                statement.execute("CREATE DATABASE \"" + name + "\" OWNER \"" + PostgresTestBase.JOBS_USER + "\"");
            }
            return new JobsDatabase(name);
        }

        DataSource dataSource() {
            return dataSource;
        }

        /** A real enqueued job of a request that carries the Workspace id, then forced to the state and age. */
        void enqueueFor(UUID workspaceId, String state, int hoursOld) throws SQLException {
            UUID job = scheduler
                    .enqueue(new ReviewExpiryJobRequest(workspaceId, 1))
                    .asUUID();
            update(
                    "UPDATE jobrunr_jobs SET state = ?, updatedat = (now() AT TIME ZONE 'UTC') - make_interval(hours => ?) "
                            + "WHERE id::text = ?",
                    state,
                    hoursOld,
                    job.toString());
        }

        /** One job whose JSON names two Workspaces (edge 107). */
        void enqueueNaming(UUID first, UUID second, String state) throws Exception {
            UUID job = scheduler.enqueue(new ReviewExpiryJobRequest(first, 1)).asUUID();
            String json;
            try (Connection connection = dataSource.getConnection();
                    PreparedStatement select =
                            connection.prepareStatement("SELECT jobasjson FROM jobrunr_jobs WHERE id::text = ?")) {
                select.setString(1, job.toString());
                try (ResultSet rows = select.executeQuery()) {
                    rows.next();
                    json = rows.getString(1);
                }
            }
            ObjectNode root = (ObjectNode) JSON.readTree(json);
            root.put("alsoNamesWorkspace", second.toString());
            update(
                    "UPDATE jobrunr_jobs SET jobasjson = ?, state = ? WHERE id::text = ?",
                    JSON.writeValueAsString(root),
                    state,
                    job.toString());
        }

        void allowConnections(boolean allowed) throws SQLException {
            try (Connection superuser = PostgresTestBase.superuserConnection("postgres");
                    Statement statement = superuser.createStatement()) {
                statement.execute("ALTER DATABASE \"" + name + "\" ALLOW_CONNECTIONS " + allowed);
                if (!allowed) {
                    statement.execute("SELECT pg_terminate_backend(pid) FROM pg_stat_activity WHERE datname = '" + name
                            + "' AND pid <> pg_backend_pid()");
                }
            }
        }

        private void update(String sql, Object... parameters) throws SQLException {
            try (Connection connection = dataSource.getConnection();
                    PreparedStatement statement = connection.prepareStatement(sql)) {
                for (int i = 0; i < parameters.length; i++) {
                    statement.setObject(i + 1, parameters[i]);
                }
                statement.executeUpdate();
            }
        }

        void close() {
            storage.close();
        }
    }
}
