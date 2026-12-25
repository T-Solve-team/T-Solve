package vn.tsolve.platform.metrics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.entry;
import static org.awaitility.Awaitility.await;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.ThrowableProxyUtil;
import ch.qos.logback.core.AppenderBase;
import ch.qos.logback.core.read.ListAppender;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Tag;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.net.ServerSocket;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiConsumer;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.task.TaskSchedulingAutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.test.util.ReflectionTestUtils;
import software.amazon.awssdk.services.s3.S3Client;
import vn.tsolve.identity.service.JiraConnectionReader;
import vn.tsolve.platform.config.StorageConfig;
import vn.tsolve.platform.dto.WorkspaceStatus;
import vn.tsolve.platform.registry.RegistryRepository;
import vn.tsolve.platform.registry.RegistryRepository.WorkspaceDatabase;
import vn.tsolve.platform.service.impl.ObjectFileStorage;
import vn.tsolve.project.dto.ProjectSyncOutcomes;
import vn.tsolve.project.service.ProjectSyncOutcomeReader;

/**
 * A hung dependency of {@link WorkspaceGaugeCollector} (KAN-523 review finding 1): it must not stop the other
 * {@code @Scheduled} jobs of the web process, and a reading that never answers is given up.
 */
class WorkspaceGaugeCollectorTest {

    @Test
    @Timeout(15)
    @DisplayName("AC-016.6 edge 149 a gauge run that hangs does not stop the other scheduled jobs")
    void aHungGaugeRunDoesNotStopTheOtherScheduledJobs_AC_016_6_edge_149() {
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        RegistryRepository registry = mock(RegistryRepository.class);
        when(registry.findAllConnections()).thenAnswer(invocation -> {
            entered.countDown();
            release.await();
            return List.of();
        });

        // Spring Boot's own scheduler (one thread), as in the web process
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(TaskSchedulingAutoConfiguration.class))
                .withUserConfiguration(Scheduling.class, WorkspaceGaugeCollector.class)
                .withPropertyValues("tsolve.registry.url=unused", "tsolve.storage.endpoint=unused")
                .withBean(RegistryRepository.class, () -> registry)
                .withBean(ObjectFileStorage.class, () -> mock(ObjectFileStorage.class))
                .withBean(JobCountReader.class, () -> mock(JobCountReader.class))
                .withBean(MeterRegistry.class, SimpleMeterRegistry::new)
                .withBean(OtherJob.class)
                .run(context -> {
                    try {
                        assertThat(context).hasNotFailed();
                        assertThat(entered.await(10, TimeUnit.SECONDS))
                                .as("the gauge run started")
                                .isTrue();
                        AtomicInteger runs = context.getBean(OtherJob.class).runs;
                        int before = runs.get();

                        await().alias("another scheduled job keeps running while the gauge run hangs")
                                .atMost(Duration.ofSeconds(5))
                                .until(() -> runs.get() >= before + 3);
                    } finally {
                        release.countDown();
                    }
                });
    }

    @Test
    @DisplayName("AC-016.6 edge 150 a storage that never answers is given up and drops only the storage gauge")
    void aSilentStorageDropsOnlyTheStorageGauge_AC_016_6_edge_150() throws Exception {
        UUID workspaceId = UUID.randomUUID();
        RegistryRepository registry = mock(RegistryRepository.class);
        when(registry.findAllConnections())
                .thenReturn(List.of(new WorkspaceDatabase(
                        workspaceId, "bluefin", WorkspaceStatus.ACTIVE, "db_bluefin", "user", "secret")));
        when(registry.databaseSize("db_bluefin")).thenReturn(42L);

        // never accepts and never answers: the OS completes the TCP handshake, then nothing comes back
        try (ServerSocket silent = new ServerSocket(0)) {
            StorageConfig.StorageProperties properties = new StorageConfig.StorageProperties(
                    "http://127.0.0.1:" + silent.getLocalPort(),
                    "access",
                    "secret",
                    "bucket",
                    "http://{site}.localhost",
                    null,
                    null);
            try (S3Client s3 = StorageConfig.newS3Client(properties)) {
                SimpleMeterRegistry meters = new SimpleMeterRegistry();
                WorkspaceGaugeCollector collector = new WorkspaceGaugeCollector(
                        registry,
                        new ObjectFileStorage(s3, properties, null, null),
                        mock(JobCountReader.class),
                        meters,
                        new MetricsIntervalProperties(null),
                        Duration.ofSeconds(1));
                try {
                    CompletableFuture<Void> refresh = CompletableFuture.runAsync(collector::refresh);

                    assertThat(refresh).succeedsWithin(Duration.ofSeconds(15));
                    assertThat(meters.find("tsolve.workspace.object.storage.bytes")
                                    .gauges())
                            .isEmpty();
                    for (String name : List.of("info", "database.bytes", "jobs.waiting", "jobs.failed.24h")) {
                        assertThat(meters.find("tsolve.workspace." + name).gauges())
                                .as("%s with a silent storage", name)
                                .hasSize(1);
                    }
                } finally {
                    collector.stop();
                }
            }
        }
    }

    @Test
    @Timeout(10)
    @DisplayName("AC-016.6 skips overlapping scheduled refreshes and keeps existing gauges when the Registry fails")
    void skipsOverlappingScheduledRefreshAndKeepsGaugesOnRegistryFailure_AC_016_6() throws Exception {
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        CountDownLatch warned = new CountDownLatch(1);
        RegistryRepository registry = mock(RegistryRepository.class);
        when(registry.findAllConnections()).thenAnswer(invocation -> {
            entered.countDown();
            release.await();
            throw new IllegalStateException("registry unreachable");
        });

        Logger logger = (Logger) LoggerFactory.getLogger(WorkspaceGaugeCollector.class);
        AppenderBase<ILoggingEvent> watcher = new AppenderBase<>() {
            @Override
            protected void append(ILoggingEvent event) {
                if (event.getFormattedMessage().contains("Workspace gauges not refreshed")) {
                    warned.countDown();
                }
            }
        };
        watcher.start();
        logger.addAppender(watcher);

        WorkspaceGaugeCollector collector = new WorkspaceGaugeCollector(
                registry,
                mock(ObjectFileStorage.class),
                mock(JobCountReader.class),
                new SimpleMeterRegistry(),
                new MetricsIntervalProperties(null));
        try {
            collector.scheduledRefresh();
            assertThat(entered.await(5, TimeUnit.SECONDS)).isTrue();

            collector.scheduledRefresh();

            release.countDown();
            assertThat(warned.await(5, TimeUnit.SECONDS)).isTrue();
            // a second run would wait in the one-thread runner: let the queue run dry first
            ((ExecutorService) ReflectionTestUtils.getField(collector, "runner"))
                    .submit(() -> {})
                    .get(5, TimeUnit.SECONDS);
            verify(registry, times(1)).findAllConnections();
        } finally {
            release.countDown();
            collector.stop();
            logger.detachAppender(watcher);
        }
    }

    @Test
    @DisplayName("AC-015.9 AC-015.10 publishes project sync gauges even when the users sync reader is absent")
    void publishesProjectSyncGaugesWithoutUserSyncReader_AC_015_9_AC_015_10() {
        UUID workspaceId = UUID.randomUUID();
        RegistryRepository registry = mock(RegistryRepository.class);
        when(registry.findAllConnections())
                .thenReturn(List.of(new WorkspaceDatabase(
                        workspaceId, "bluefin", WorkspaceStatus.ACTIVE, "db_bluefin", "user", "secret")));
        ProjectSyncOutcomeReader projectOutcomes = mock(ProjectSyncOutcomeReader.class);
        when(projectOutcomes.latestOutcomes(workspaceId))
                .thenReturn(new ProjectSyncOutcomes(
                        Instant.ofEpochSecond(1_700_000_000L), Instant.ofEpochSecond(1_700_000_500L)));
        SimpleMeterRegistry meters = new SimpleMeterRegistry();

        WorkspaceGaugeCollector collector = new WorkspaceGaugeCollector(
                registry,
                mock(ObjectFileStorage.class),
                mock(JobCountReader.class),
                meters,
                new MetricsIntervalProperties(null),
                null,
                null,
                projectOutcomes);
        try {
            collector.refresh();

            assertThat(meters.get("tsolve.jira.sync.last.success.timestamp.seconds")
                            .tags("workspace", "bluefin", "sync", "projects")
                            .gauge()
                            .value())
                    .isEqualTo(1_700_000_000.0);
            assertThat(meters.get("tsolve.jira.sync.last.failure.timestamp.seconds")
                            .tags("workspace", "bluefin", "sync", "projects")
                            .gauge()
                            .value())
                    .isEqualTo(1_700_000_500.0);
        } finally {
            collector.stop();
        }
    }

    @Test
    @DisplayName("AC-016.7 publishes one connected series per Workspace, 1 or 0, each with its own Workspace's answer")
    void publishesOneConnectedSeriesPerWorkspace_AC_016_7() {
        WorkspaceDatabase bluefin = workspace("bluefin", WorkspaceStatus.ACTIVE);
        WorkspaceDatabase marlin = workspace("marlin", WorkspaceStatus.ACTIVE);
        JiraConnectionReader jira = mock(JiraConnectionReader.class);
        when(jira.isConnected(bluefin.workspaceId())).thenReturn(true);
        when(jira.isConnected(marlin.workspaceId())).thenReturn(false);

        withJira(registryOf(bluefin, marlin), jira, (collector, meters) -> {
            collector.refresh();

            assertThat(meters.find(CONNECTED).gauges()).hasSize(2);
            assertThat(connected(meters)).containsOnly(entry("bluefin", 1.0), entry("marlin", 0.0));
        });
    }

    @Test
    @DisplayName("AC-016.7 a failed read leaves out only that Workspace's connected series, never 0")
    void aFailedReadLeavesOutOnlyThatConnectedSeries_AC_016_7() {
        WorkspaceDatabase bluefin = workspace("bluefin", WorkspaceStatus.ACTIVE);
        WorkspaceDatabase marlin = workspace("marlin", WorkspaceStatus.ACTIVE);
        JiraConnectionReader jira = mock(JiraConnectionReader.class);
        when(jira.isConnected(bluefin.workspaceId())).thenThrow(new IllegalStateException("database down"));
        when(jira.isConnected(marlin.workspaceId())).thenReturn(true);

        withJira(registryOf(bluefin, marlin), jira, (collector, meters) -> {
            collector.refresh();

            assertThat(connected(meters)).containsOnly(entry("marlin", 1.0));
            for (String name : List.of("info", "database.bytes", "object.storage.bytes", "jobs.waiting")) {
                assertThat(meters.find("tsolve.workspace." + name)
                                .tag("workspace", "bluefin")
                                .gauges())
                        .as(name)
                        .hasSize(1);
            }
            assertThat(meters.find("tsolve.workspace.jobs.failed.24h")
                            .tag("workspace", "bluefin")
                            .gauges())
                    .hasSize(1);
        });
    }

    @Test
    @DisplayName("AC-016.7 a failed read drops the last connected value until the next good read")
    void aFailedReadAfterAGoodOneDropsTheSeriesUntilTheNextGoodRead_AC_016_7() {
        WorkspaceDatabase bluefin = workspace("bluefin", WorkspaceStatus.ACTIVE);
        JiraConnectionReader jira = mock(JiraConnectionReader.class);
        when(jira.isConnected(bluefin.workspaceId()))
                .thenReturn(true)
                .thenThrow(new IllegalStateException("database down"))
                .thenReturn(true);

        withJira(registryOf(bluefin), jira, (collector, meters) -> {
            collector.refresh();
            assertThat(connected(meters)).containsOnly(entry("bluefin", 1.0));

            collector.refresh();
            assertThat(meters.find(CONNECTED).gauges()).isEmpty();

            collector.refresh();
            assertThat(connected(meters)).containsOnly(entry("bluefin", 1.0));
        });
    }

    @Test
    @DisplayName("AC-016.7 the next refresh replaces the connected value")
    void theNextRefreshReplacesTheConnectedValue_AC_016_7() {
        WorkspaceDatabase bluefin = workspace("bluefin", WorkspaceStatus.ACTIVE);
        JiraConnectionReader jira = mock(JiraConnectionReader.class);
        when(jira.isConnected(bluefin.workspaceId())).thenReturn(true, false, true);

        withJira(registryOf(bluefin), jira, (collector, meters) -> {
            for (double expected : new double[] {1.0, 0.0, 1.0}) {
                collector.refresh();

                assertThat(meters.find(CONNECTED).gauges()).hasSize(1);
                assertThat(connected(meters)).containsOnly(entry("bluefin", expected));
            }
        });
    }

    @Test
    @DisplayName("AC-016.7 a Workspace removed from the Registry loses its connected series")
    void aWorkspaceRemovedFromTheRegistryLosesItsConnectedSeries_AC_016_7() {
        WorkspaceDatabase bluefin = workspace("bluefin", WorkspaceStatus.ACTIVE);
        WorkspaceDatabase marlin = workspace("marlin", WorkspaceStatus.ACTIVE);
        RegistryRepository registry = mock(RegistryRepository.class);
        when(registry.findAllConnections()).thenReturn(List.of(bluefin, marlin)).thenReturn(List.of(bluefin));
        JiraConnectionReader jira = mock(JiraConnectionReader.class);
        when(jira.isConnected(bluefin.workspaceId())).thenReturn(true);
        when(jira.isConnected(marlin.workspaceId())).thenReturn(true);

        withJira(registry, jira, (collector, meters) -> {
            collector.refresh();
            assertThat(connected(meters)).containsOnly(entry("bluefin", 1.0), entry("marlin", 1.0));

            collector.refresh();
            assertThat(connected(meters)).containsOnly(entry("bluefin", 1.0));
        });
    }

    @Test
    @DisplayName("AC-016.7 a Suspended Workspace keeps its connected series, without a status label")
    void aSuspendedWorkspaceKeepsItsConnectedSeries_AC_016_7() {
        WorkspaceDatabase bluefin = workspace("bluefin", WorkspaceStatus.SUSPENDED);
        JiraConnectionReader jira = mock(JiraConnectionReader.class);
        when(jira.isConnected(bluefin.workspaceId())).thenReturn(true);

        withJira(registryOf(bluefin), jira, (collector, meters) -> {
            collector.refresh();

            assertThat(connected(meters)).containsOnly(entry("bluefin", 1.0));
            assertThat(meters.get(CONNECTED).gauge().getId().getTags())
                    .extracting(Tag::getKey)
                    .containsExactly("workspace");
        });
    }

    @Test
    @DisplayName("AC-016.7 publishes no connected gauge without the reader")
    void publishesNoConnectedGaugeWithoutTheReader_AC_016_7() {
        WorkspaceDatabase bluefin = workspace("bluefin", WorkspaceStatus.ACTIVE);

        collectorContext(registryOf(bluefin)).run(context -> {
            assertThat(context).hasNotFailed();
            context.getBean(WorkspaceGaugeCollector.class).refresh();
            MeterRegistry meters = context.getBean(MeterRegistry.class);

            assertThat(meters.find("tsolve.workspace.info").gauges()).hasSize(1);
            assertThat(meters.find(CONNECTED).gauges()).isEmpty();
        });

        // control: with the reader the gauge is there
        JiraConnectionReader jira = mock(JiraConnectionReader.class);
        when(jira.isConnected(bluefin.workspaceId())).thenReturn(true);
        withJira(registryOf(bluefin), jira, (collector, meters) -> {
            collector.refresh();

            assertThat(meters.find(CONNECTED).gauges()).hasSize(1);
        });
    }

    @Test
    @DisplayName("AC-016.7 the connected gauge carries only the workspace label with the site name")
    void connectedGaugeCarriesOnlyTheWorkspaceLabel_AC_016_7() {
        WorkspaceDatabase bluefin = workspace("bluefin", WorkspaceStatus.ACTIVE);
        JiraConnectionReader jira = mock(JiraConnectionReader.class);
        when(jira.isConnected(bluefin.workspaceId())).thenReturn(true);

        withJira(registryOf(bluefin), jira, (collector, meters) -> {
            collector.refresh();

            assertThat(meters.find(CONNECTED).gauges()).singleElement().satisfies(gauge -> {
                assertThat(gauge.getId().getTags()).containsExactly(Tag.of("workspace", "bluefin"));
                // no base unit, so that Prometheus shows tsolve_jira_connected
                assertThat(gauge.getId().getBaseUnit()).isNull();
            });
        });
    }

    @Test
    @DisplayName("AC-016.7 a failed connected read is logged with the site and the gauge only")
    void aFailedConnectedReadIsLoggedWithoutItsMessage_AC_016_7() {
        WorkspaceDatabase bluefin = workspace("bluefin", WorkspaceStatus.ACTIVE);
        JiraConnectionReader jira = mock(JiraConnectionReader.class);
        when(jira.isConnected(bluefin.workspaceId()))
                .thenThrow(new IllegalStateException(
                        "jdbc:postgresql://db.internal:5432/ws password=hunter2 admin@bluefin.example"));
        Logger logger = (Logger) LoggerFactory.getLogger(WorkspaceGaugeCollector.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            withJira(registryOf(bluefin), jira, (collector, meters) -> collector.refresh());
        } finally {
            logger.detachAppender(appender);
        }

        assertThat(appender.list)
                .filteredOn(event -> event.getLevel() == Level.WARN
                        && event.getFormattedMessage().contains("bluefin")
                        && event.getFormattedMessage().matches(".*jira[._]connected.*"))
                .hasSize(1);
        assertThat(appender.list)
                .extracting(event -> event.getFormattedMessage()
                        + (event.getThrowableProxy() == null
                                ? ""
                                : ThrowableProxyUtil.asString(event.getThrowableProxy())))
                .allSatisfy(line -> assertThat(line).doesNotContain("jdbc:", "hunter2", "admin@bluefin.example"));
    }

    @Test
    @DisplayName("AC-016.7 publishes no connected gauge in the console or worker process")
    void publishesNoConnectedGaugeInTheConsoleOrWorkerProcess_AC_016_7() {
        WorkspaceDatabase bluefin = workspace("bluefin", WorkspaceStatus.ACTIVE);
        JiraConnectionReader jira = mock(JiraConnectionReader.class);
        when(jira.isConnected(bluefin.workspaceId())).thenReturn(true);
        ApplicationContextRunner runner =
                collectorContext(registryOf(bluefin)).withBean(JiraConnectionReader.class, () -> jira);

        for (String profile : List.of("console", "worker")) {
            runner.withPropertyValues("spring.profiles.active=" + profile).run(context -> {
                assertThat(context).hasNotFailed();
                assertThat(context).doesNotHaveBean(WorkspaceGaugeCollector.class);
                assertThat(context.getBean(MeterRegistry.class).find(CONNECTED).gauges())
                        .isEmpty();
            });
        }

        // control: the web process publishes it
        runner.run(context -> {
            context.getBean(WorkspaceGaugeCollector.class).refresh();

            assertThat(context.getBean(MeterRegistry.class).find(CONNECTED).gauges())
                    .hasSize(1);
        });
    }

    private static final String CONNECTED = "tsolve.jira.connected";

    private static WorkspaceDatabase workspace(String site, WorkspaceStatus status) {
        return new WorkspaceDatabase(UUID.randomUUID(), site, status, "db_" + site, "user", "secret");
    }

    private static RegistryRepository registryOf(WorkspaceDatabase... workspaces) {
        RegistryRepository registry = mock(RegistryRepository.class);
        when(registry.findAllConnections()).thenReturn(List.of(workspaces));
        return registry;
    }

    /** No {@code @EnableScheduling}: only the test calls {@code refresh()}. */
    private static ApplicationContextRunner collectorContext(RegistryRepository registry) {
        return new ApplicationContextRunner()
                .withUserConfiguration(NoScheduling.class, WorkspaceGaugeCollector.class)
                .withPropertyValues("tsolve.registry.url=unused", "tsolve.storage.endpoint=unused")
                .withBean(RegistryRepository.class, () -> registry)
                .withBean(ObjectFileStorage.class, () -> mock(ObjectFileStorage.class))
                .withBean(JobCountReader.class, () -> mock(JobCountReader.class))
                .withBean(MeterRegistry.class, SimpleMeterRegistry::new);
    }

    private static void withJira(
            RegistryRepository registry,
            JiraConnectionReader jira,
            BiConsumer<WorkspaceGaugeCollector, MeterRegistry> test) {
        collectorContext(registry)
                .withBean(JiraConnectionReader.class, () -> jira)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    test.accept(context.getBean(WorkspaceGaugeCollector.class), context.getBean(MeterRegistry.class));
                });
    }

    /** Value of each connected series by its workspace label. */
    private static Map<String, Double> connected(MeterRegistry meters) {
        return meters.find(CONNECTED).gauges().stream()
                .collect(Collectors.toMap(gauge -> gauge.getId().getTag("workspace"), Gauge::value));
    }

    @Configuration(proxyBeanMethods = false)
    @EnableScheduling
    @EnableConfigurationProperties(MetricsIntervalProperties.class)
    static class Scheduling {}

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(MetricsIntervalProperties.class)
    static class NoScheduling {}

    /** Stands for the other jobs of the web process, e.g. the session-expiry sweep. */
    static class OtherJob {

        final AtomicInteger runs = new AtomicInteger();

        @Scheduled(fixedDelay = 20)
        void tick() {
            runs.incrementAndGet();
        }
    }
}
