package vn.tsolve.identity.metrics;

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
import vn.tsolve.identity.service.AccountActivityReader;
import vn.tsolve.identity.service.JiraSyncOutcomeReader;
import vn.tsolve.platform.dto.WorkspaceStatus;
import vn.tsolve.platform.metrics.JobCountReader;
import vn.tsolve.platform.metrics.MetricsIntervalProperties;
import vn.tsolve.platform.metrics.WorkspaceGaugeCollector;
import vn.tsolve.platform.registry.RegistryRepository;
import vn.tsolve.platform.registry.RegistryRepository.WorkspaceDatabase;
import vn.tsolve.platform.service.impl.ObjectFileStorage;

/** The identity gauges, published through the platform collector's public refresh (AC-001.81, AC-001.82). */
@ExtendWith(OutputCaptureExtension.class)
class IdentityWorkspaceGaugesTest {

    // The name in the registry; Prometheus renders it as tsolve_active_users_24h.
    private static final String ACTIVE = "tsolve.active.users.24h";
    private static final String SUCCESS = "tsolve.jira.sync.last.success.timestamp.seconds";
    private static final String FAILURE = "tsolve.jira.sync.last.failure.timestamp.seconds";
    private static final UUID ALPHA_ID = new UUID(529, 58);
    private static final UUID BRAVO_ID = new UUID(529, 59);

    private final RegistryRepository registry = mock(RegistryRepository.class);
    private final AccountActivityReader activity = mock(AccountActivityReader.class);
    private final JiraSyncOutcomeReader outcomes = mock(JiraSyncOutcomeReader.class);
    private final MeterRegistry meters = new SimpleMeterRegistry();
    private final WorkspaceGaugeCollector collector = new WorkspaceGaugeCollector(
            registry,
            mock(ObjectFileStorage.class),
            mock(JobCountReader.class),
            meters,
            new MetricsIntervalProperties(null),
            activity,
            outcomes);

    private void catalog() {
        when(outcomes.latestOutcomes(any())).thenReturn(new JiraSyncOutcomes(null, null));
        when(registry.findAllConnections())
                .thenReturn(List.of(
                        new WorkspaceDatabase(ALPHA_ID, "alpha", WorkspaceStatus.ACTIVE, "db_alpha", "u", "p"),
                        new WorkspaceDatabase(BRAVO_ID, "bravo", WorkspaceStatus.ACTIVE, "db_bravo", "u", "p")));
    }

    private Gauge gauge(String site) {
        return meters.find(ACTIVE).tag("workspace", site).gauge();
    }

    private Gauge sync(String name, String site) {
        return meters.find(name).tag("workspace", site).tag("sync", "users").gauge();
    }

    @Test
    void omitsMissingOutcomesAndPublishesUnixSeconds_AC_013_23() {
        catalog();
        Instant success = Instant.parse("2026-12-07T10:15:30Z");
        Instant failure = Instant.parse("2026-12-07T11:00:00Z");
        when(outcomes.latestOutcomes(ALPHA_ID)).thenReturn(new JiraSyncOutcomes(success, failure));
        when(outcomes.latestOutcomes(BRAVO_ID)).thenReturn(new JiraSyncOutcomes(null, failure));

        collector.refresh();

        assertThat(sync(SUCCESS, "alpha").value()).isEqualTo((double) success.getEpochSecond());
        assertThat(sync(FAILURE, "alpha").value()).isEqualTo((double) failure.getEpochSecond());
        assertThat(sync(SUCCESS, "bravo")).isNull();
        assertThat(sync(FAILURE, "bravo").value()).isEqualTo((double) failure.getEpochSecond());
        Set<String> tagKeys = meters.getMeters().stream()
                .filter(meter -> meter.getId().getName().startsWith("tsolve.jira.sync."))
                .flatMap(meter -> meter.getId().getTags().stream())
                .map(Tag::getKey)
                .collect(Collectors.toSet());
        assertThat(tagKeys).containsExactlyInAnyOrder("workspace", "sync");
    }

    @Test
    void dropsOnlyFailingWorkspaceSyncSeries_AC_013_24(CapturedOutput output) {
        catalog();
        Instant at = Instant.parse("2026-12-07T10:15:30Z");
        when(outcomes.latestOutcomes(ALPHA_ID)).thenReturn(new JiraSyncOutcomes(at, at));
        when(outcomes.latestOutcomes(BRAVO_ID)).thenReturn(new JiraSyncOutcomes(at, at));
        collector.refresh();
        assertThat(sync(SUCCESS, "bravo")).isNotNull();

        when(outcomes.latestOutcomes(BRAVO_ID))
                .thenThrow(new IllegalStateException("cannot read lan.tran@acme.example " + BRAVO_ID));
        collector.refresh();

        assertThat(sync(SUCCESS, "alpha")).isNotNull();
        assertThat(sync(FAILURE, "alpha")).isNotNull();
        assertThat(sync(SUCCESS, "bravo")).isNull();
        assertThat(sync(FAILURE, "bravo")).isNull();
        assertThat(output.getAll())
                .contains("bravo")
                .doesNotContain("lan.tran@acme.example", ALPHA_ID.toString(), BRAVO_ID.toString());

        doReturn(new JiraSyncOutcomes(at, null)).when(outcomes).latestOutcomes(BRAVO_ID);
        collector.refresh();
        assertThat(sync(SUCCESS, "bravo")).isNotNull();
        assertThat(sync(FAILURE, "bravo")).isNull();
    }

    @Test
    void publishesActiveUsersForEveryCatalogWorkspace_AC_001_81() {
        catalog();
        when(activity.activeAccountsInLast24Hours(ALPHA_ID)).thenReturn(7L);
        when(activity.activeAccountsInLast24Hours(BRAVO_ID)).thenReturn(0L);

        collector.refresh();

        assertThat(gauge("alpha").value()).isEqualTo(7.0);
        assertThat(gauge("bravo")).isNotNull();
        assertThat(gauge("bravo").value()).isZero();
        Set<String> tagKeys = meters.find(ACTIVE).gauges().stream()
                .flatMap(g -> g.getId().getTags().stream())
                .map(Tag::getKey)
                .collect(Collectors.toSet());
        assertThat(tagKeys).containsExactly("workspace");
    }

    @Test
    void removesOnlyFailedSiteGaugeWithoutPii_AC_001_82(CapturedOutput output) {
        catalog();
        when(activity.activeAccountsInLast24Hours(ALPHA_ID)).thenReturn(3L);
        when(activity.activeAccountsInLast24Hours(BRAVO_ID)).thenReturn(5L);
        collector.refresh();
        assertThat(gauge("bravo").value()).isEqualTo(5.0);

        when(activity.activeAccountsInLast24Hours(BRAVO_ID))
                .thenThrow(new IllegalStateException("cannot read lan.tran@acme.example " + ALPHA_ID));
        collector.refresh();

        assertThat(gauge("alpha").value()).isEqualTo(3.0);
        assertThat(gauge("bravo")).isNull();
        assertThat(output.getAll())
                .contains("bravo", "tsolve.active.users.24h")
                .doesNotContain("lan.tran@acme.example", ALPHA_ID.toString(), BRAVO_ID.toString());

        doReturn(6L).when(activity).activeAccountsInLast24Hours(BRAVO_ID);
        collector.refresh();
        assertThat(gauge("bravo").value()).isEqualTo(6.0);
    }
}
