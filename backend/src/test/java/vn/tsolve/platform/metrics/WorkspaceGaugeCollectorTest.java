package vn.tsolve.platform.metrics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.AppenderBase;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.net.ServerSocket;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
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

    @Configuration(proxyBeanMethods = false)
    @EnableScheduling
    @EnableConfigurationProperties(MetricsIntervalProperties.class)
    static class Scheduling {}

    /** Stands for the other jobs of the web process, e.g. the session-expiry sweep. */
    static class OtherJob {

        final AtomicInteger runs = new AtomicInteger();

        @Scheduled(fixedDelay = 20)
        void tick() {
            runs.incrementAndGet();
        }
    }
}
