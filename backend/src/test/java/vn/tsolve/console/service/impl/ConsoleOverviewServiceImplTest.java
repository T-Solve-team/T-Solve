package vn.tsolve.console.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import vn.tsolve.console.config.ConsoleConfig;
import vn.tsolve.console.config.ConsoleProperties;
import vn.tsolve.console.dto.ConsoleOverview;
import vn.tsolve.console.dto.WorkspaceLoadList;
import vn.tsolve.console.dto.WorkspaceLoadRow;
import vn.tsolve.console.repository.WorkspaceSignupRepository;
import vn.tsolve.console.service.ConsoleOverviewService;
import vn.tsolve.console.service.WorkspaceLoadService;
import vn.tsolve.platform.dto.WorkspaceStatus;
import vn.tsolve.platform.service.WorkspaceCatalog;

class ConsoleOverviewServiceImplTest {

    private final WorkspaceCatalog catalog = mock(WorkspaceCatalog.class);
    private final WorkspaceLoadService load = mock(WorkspaceLoadService.class);
    private final WorkspaceSignupRepository signups = mock(WorkspaceSignupRepository.class);

    @SuppressWarnings("unchecked")
    private final ObjectProvider<Clock> clocks = mock(ObjectProvider.class);

    private ConsoleOverviewServiceImpl service;

    @BeforeEach
    void catalogCounts() {
        when(catalog.countByStatus()).thenReturn(Map.of(WorkspaceStatus.ACTIVE, 3L, WorkspaceStatus.SUSPENDED, 1L));
        when(signups.countByStatus("PENDING_APPROVAL")).thenReturn(4L);
        when(clocks.getIfAvailable(any())).thenReturn(Clock.systemUTC());
        service = new ConsoleOverviewServiceImpl(catalog, load, signups, mock(ConsoleProperties.class), clocks);
    }

    @Test
    void countsActiveSuspendedFailingAndWaitingSignups_AC_006_1() {
        when(load.list(List.of(), List.of("FAILING"), null, null)).thenReturn(loadList(true));

        assertThat(service.overview()).isEqualTo(new ConsoleOverview(3, 1, 2L, 4, 0, null, null, 0));
        verify(load).list(List.of(), List.of("FAILING"), null, null);
    }

    @Test
    void keepsCatalogCountsAndNullFailingWhenLoadIsUnavailable_AC_006_2() {
        // rows are ignored when the load could not be read
        when(load.list(List.of(), List.of("FAILING"), null, null)).thenReturn(loadList(false));

        assertThat(service.overview()).isEqualTo(new ConsoleOverview(3, 1, null, 4, 0, null, null, 0));

        when(load.list(List.of(), List.of("FAILING"), null, null)).thenThrow(new IllegalStateException());

        assertThat(service.overview()).isEqualTo(new ConsoleOverview(3, 1, null, 4, 0, null, null, 0));
    }

    @ParameterizedTest
    @CsvSource({
        "https://grafana.tsolve.io.vn/d/tenant-load?var-workspace={siteName}, https://grafana.tsolve.io.vn",
        "http://localhost:3000/d/tenant-load?var-workspace={siteName}, http://localhost:3000"
    })
    void givesPlatformStatusAndAlertsOnTheGrafanaHost_AC_011_10(String dashboard, String host) {
        JsonNode overview = overviewWithGrafana(dashboard);

        assertThat(overview.path("platformStatusUrl").asText()).isEqualTo(host + "/d/tsolve-platform");
        assertThat(overview.path("alertsUrl").asText()).isEqualTo(host + "/alerting/list");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(
            strings = {
                "   ",
                "https://grafana.tsolve.io.vn/d/tenant-load",
                "grafana.tsolve.io.vn/d/tenant-load?var-workspace={siteName}",
                "https://bad host/d/tenant-load?var-workspace={siteName}"
            })
    void givesNoAddressWithoutAUsableGrafanaUrl_AC_011_11_E27(String dashboard) {
        JsonNode overview = overviewWithGrafana(dashboard);

        for (String field : List.of("platformStatusUrl", "alertsUrl")) {
            assertThat(overview.has(field)).as("%s is present", field).isTrue();
            assertThat(overview.path(field).isNull()).as("%s is null", field).isTrue();
        }
        assertThat(overview.path("active").asLong()).isEqualTo(3);
        assertThat(overview.path("pendingSignups").asLong()).isEqualTo(4);
    }

    /** The service as Spring builds it, so that it takes whatever settings it asks for. */
    private JsonNode overviewWithGrafana(String dashboard) {
        when(load.list(List.of(), List.of("FAILING"), null, null)).thenReturn(loadList(true));
        var runner = new ApplicationContextRunner()
                .withBean(WorkspaceCatalog.class, () -> catalog)
                .withBean(WorkspaceLoadService.class, () -> load)
                .withBean(WorkspaceSignupRepository.class, () -> signups)
                .withBean(Clock.class, Clock::systemUTC)
                .withUserConfiguration(ConsoleConfig.class, ConsoleOverviewServiceImpl.class)
                .withPropertyValues("tsolve.registry.url=jdbc:test");
        if (dashboard != null) {
            runner = runner.withPropertyValues("tsolve.console.grafana-tenant-dashboard-url=" + dashboard);
        }
        var overview = new AtomicReference<JsonNode>();
        runner.run(context -> {
            assertThat(context).hasNotFailed();
            overview.set(new ObjectMapper()
                    .findAndRegisterModules()
                    .valueToTree(context.getBean(ConsoleOverviewService.class).overview()));
        });
        return overview.get();
    }

    private static WorkspaceLoadList loadList(boolean available) {
        return new WorkspaceLoadList(
                available,
                Instant.parse("2026-12-17T03:30:00Z"),
                30,
                List.of(mock(WorkspaceLoadRow.class), mock(WorkspaceLoadRow.class)));
    }
}
