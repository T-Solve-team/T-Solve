package vn.tsolve.project.metrics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Tag;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import vn.tsolve.identity.dto.JiraSyncOutcomes;
import vn.tsolve.identity.service.JiraSyncOutcomeReader;
import vn.tsolve.platform.dto.WorkspaceStatus;
import vn.tsolve.platform.metrics.JobCountReader;
import vn.tsolve.platform.metrics.MetricsIntervalProperties;
import vn.tsolve.platform.metrics.WorkspaceGaugeCollector;
import vn.tsolve.platform.registry.RegistryRepository;
import vn.tsolve.platform.registry.RegistryRepository.WorkspaceDatabase;
import vn.tsolve.platform.service.impl.ObjectFileStorage;
import vn.tsolve.project.dto.ProjectSyncOutcomes;
import vn.tsolve.project.service.ProjectSyncOutcomeReader;

/** The projects sync gauges, published through the platform collector's public refresh (AC-015.9, AC-015.11). */
@ExtendWith(OutputCaptureExtension.class)
class ProjectSyncGaugesTest {

    // The names in the registry; Prometheus renders them as tsolve_jira_sync_last_*_timestamp_seconds.
    private static final String SUCCESS = "tsolve.jira.sync.last.success.timestamp.seconds";
    private static final String FAILURE = "tsolve.jira.sync.last.failure.timestamp.seconds";
    private static final UUID ALPHA_ID = new UUID(533, 1);
    private static final UUID BRAVO_ID = new UUID(533, 2);
    private static final Instant SUCCESS_AT = Instant.parse("2026-12-14T08:00:00Z");
    private static final Instant FAILURE_AT = Instant.parse("2026-12-14T09:00:00Z");

    private final RegistryRepository registry = mock(RegistryRepository.class);
    private final JiraSyncOutcomeReader users = mock(JiraSyncOutcomeReader.class);
    private final ProjectSyncOutcomeReader projects = mock(ProjectSyncOutcomeReader.class);
    private final MeterRegistry meters = new SimpleMeterRegistry();

    private WorkspaceGaugeCollector collector(JiraSyncOutcomeReader usersReader) {
        return new WorkspaceGaugeCollector(
                registry,
                mock(ObjectFileStorage.class),
                mock(JobCountReader.class),
                meters,
                new MetricsIntervalProperties(null),
                null,
                usersReader,
                projects);
    }

    private void catalog() {
        when(users.latestOutcomes(any())).thenReturn(new JiraSyncOutcomes(SUCCESS_AT, null));
        when(registry.findAllConnections())
                .thenReturn(List.of(
                        new WorkspaceDatabase(ALPHA_ID, "alpha", WorkspaceStatus.ACTIVE, "db_alpha", "u", "p"),
                        new WorkspaceDatabase(BRAVO_ID, "bravo", WorkspaceStatus.ACTIVE, "db_bravo", "u", "p")));
    }

    private Gauge sync(String name, String site, String sync) {
        return meters.find(name).tag("workspace", site).tag("sync", sync).gauge();
    }

    @Test
    void publishesProjectsSeriesInUnixSecondsAndOmitsMissingOnes_AC_015_9() {
        catalog();
        when(projects.latestOutcomes(ALPHA_ID)).thenReturn(new ProjectSyncOutcomes(SUCCESS_AT, FAILURE_AT));
        when(projects.latestOutcomes(BRAVO_ID)).thenReturn(new ProjectSyncOutcomes(null, null));

        collector(users).refresh();

        assertThat(sync(SUCCESS, "alpha", "projects").value()).isEqualTo((double) SUCCESS_AT.getEpochSecond());
        assertThat(sync(FAILURE, "alpha", "projects").value()).isEqualTo((double) FAILURE_AT.getEpochSecond());
        assertThat(sync(SUCCESS, "bravo", "projects")).isNull();
        assertThat(sync(FAILURE, "bravo", "projects")).isNull();
        assertThat(sync(SUCCESS, "bravo", "users")).isNotNull();
        Set<String> tagKeys = meters.getMeters().stream()
                .filter(meter -> meter.getId().getName().startsWith("tsolve.jira.sync."))
                .flatMap(meter -> meter.getId().getTags().stream())
                .map(Tag::getKey)
                .collect(Collectors.toSet());
        assertThat(tagKeys).containsExactlyInAnyOrder("workspace", "sync");
    }

    @Test
    void publishesProjectsSeriesWithoutTheUsersReader_AC_015_9() {
        catalog();
        when(projects.latestOutcomes(any())).thenReturn(new ProjectSyncOutcomes(SUCCESS_AT, null));

        collector(null).refresh();

        assertThat(sync(SUCCESS, "alpha", "projects")).isNotNull();
        assertThat(meters.find(SUCCESS).tag("sync", "users").gauges()).isEmpty();
    }

    @Test
    void dropsOnlyTheFailingWorkspacesProjectsSeriesWithoutPii_AC_015_11(CapturedOutput output) {
        catalog();
        when(projects.latestOutcomes(ALPHA_ID)).thenReturn(new ProjectSyncOutcomes(SUCCESS_AT, FAILURE_AT));
        when(projects.latestOutcomes(BRAVO_ID)).thenReturn(new ProjectSyncOutcomes(SUCCESS_AT, FAILURE_AT));
        WorkspaceGaugeCollector collector = collector(users);
        collector.refresh();
        assertThat(sync(SUCCESS, "bravo", "projects")).isNotNull();

        when(projects.latestOutcomes(BRAVO_ID))
                .thenThrow(new IllegalStateException("cannot read lan.tran@acme.example " + BRAVO_ID));
        collector.refresh();

        assertThat(sync(SUCCESS, "alpha", "projects")).isNotNull();
        assertThat(sync(FAILURE, "alpha", "projects")).isNotNull();
        assertThat(sync(SUCCESS, "bravo", "projects")).isNull();
        assertThat(sync(FAILURE, "bravo", "projects")).isNull();
        assertThat(sync(SUCCESS, "bravo", "users")).isNotNull();
        assertThat(output.getAll())
                .contains("bravo", "tsolve_jira_sync_*_timestamp_seconds", "projects")
                .doesNotContain("lan.tran@acme.example", ALPHA_ID.toString(), BRAVO_ID.toString());

        doReturn(new ProjectSyncOutcomes(SUCCESS_AT, null)).when(projects).latestOutcomes(BRAVO_ID);
        collector.refresh();
        assertThat(sync(SUCCESS, "bravo", "projects")).isNotNull();
        assertThat(sync(FAILURE, "bravo", "projects")).isNull();
    }
}
