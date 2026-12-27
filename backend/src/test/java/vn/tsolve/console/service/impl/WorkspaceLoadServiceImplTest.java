package vn.tsolve.console.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import java.io.IOException;
import java.net.SocketTimeoutException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.LockSupport;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.ClientHttpRequest;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.mock.http.client.MockClientHttpRequest;
import org.springframework.test.web.client.ExpectedCount;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.client.ResponseCreator;
import org.springframework.test.web.client.response.MockRestResponseCreators;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriUtils;
import vn.tsolve.console.config.ConsoleProperties;
import vn.tsolve.console.config.ConsoleRestClients;
import vn.tsolve.console.service.WorkspaceLoadService;
import vn.tsolve.identity.dto.SignInActivity;
import vn.tsolve.identity.service.WorkspaceAccountReader;
import vn.tsolve.platform.dto.WorkspaceStatus;
import vn.tsolve.platform.dto.WorkspaceSummary;
import vn.tsolve.platform.service.WorkspaceCatalog;

/** STORY-007: the Workspace load table, with a fake Prometheus behind the real RestClient of the Console. */
class WorkspaceLoadServiceImplTest {

    /** 10:30 on 17/12 in Asia/Ho_Chi_Minh. */
    private static final Instant NOW = Instant.parse("2026-12-17T03:30:00Z");

    private static final String PROMETHEUS = "http://prometheus.test";
    private static final String GRAFANA = "https://grafana.tsolve.io.vn/d/tenant-load?var-workspace={siteName}";

    private static final List<String> LOAD_FIELDS = List.of(
            "requestsPerMinute",
            "errorRate",
            "activeUsers24h",
            "jobsWaiting",
            "jobsFailed24h",
            "aiCallsToday",
            "aiCallsFailedToday",
            "storageBytes",
            "lastSyncAt",
            "lastSyncResult");

    private static final Instant CREATED = Instant.parse("2026-12-01T02:00:00Z");

    private static final WorkspaceStatus ACTIVE = WorkspaceStatus.ACTIVE;

    private static final ObjectMapper JSON = Jackson2ObjectMapperBuilder.json()
            .featuresToDisable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
            .build();

    private final MutableClock clock = new MutableClock(NOW);
    private final FakePrometheus prometheus = new FakePrometheus();
    private final List<WorkspaceSummary> workspaces = new ArrayList<>();
    private final Map<UUID, Long> users = new LinkedHashMap<>();
    private final AtomicInteger userReads = new AtomicInteger();

    private ConsoleProperties properties = properties(0.05, 24, 300, 100, 30, PROMETHEUS);
    private WorkspaceAccountReader accounts = mock(WorkspaceAccountReader.class);

    WorkspaceLoadServiceImplTest() {
        when(accounts.countActiveAccounts(any())).thenAnswer(invocation -> {
            userReads.incrementAndGet();
            return users.getOrDefault(invocation.getArgument(0), 1L);
        });
        when(accounts.signInActivity(any(), any())).thenReturn(new SignInActivity(Optional.empty(), 0));
    }

    @Test
    void listsEveryWorkspaceWithCatalogUsersAndLoadColumns_AC_007_1_AC_007_2() {
        properties = properties(0.05, 24, 300, 100, 45, PROMETHEUS);
        WorkspaceSummary bluefin = workspace("Bluefin Co", "bluefin", WorkspaceStatus.ACTIVE);
        WorkspaceSummary kestrel = workspace("Kestrel Ltd", "kestrel", WorkspaceStatus.SUSPENDED);
        users.put(bluefin.id(), 12L);
        users.put(kestrel.id(), 4L);
        Load first = prometheus.load("bluefin");
        first.requestsPerMinute = 90.0;
        first.errorRate = "0.02";
        first.activeUsers = 7L;
        first.jobsWaiting = 3L;
        first.jobsFailed = 0L;
        first.aiCalls = 41L;
        first.storageBytes = 5_000_000_000L;
        first.usersSuccess = NOW.minus(Duration.ofHours(3));
        first.projectsFailure = NOW.minus(Duration.ofHours(2));
        first.projectsSuccess = NOW.minus(Duration.ofHours(1));
        Load second = prometheus.load("kestrel");
        second.requestsPerMinute = 6.0;
        second.errorRate = "0";
        second.activeUsers = 0L;
        second.jobsWaiting = 0L;
        second.jobsFailed = 0L;
        second.aiCalls = 0L;
        second.storageBytes = 1024L;
        second.usersSuccess = NOW.minus(Duration.ofMinutes(10));
        second.projectsSuccess = NOW.minus(Duration.ofHours(3));
        second.projectsFailure = NOW.minus(Duration.ofHours(2));
        first.connected = 1;
        second.connected = 1;

        JsonNode list = list(service());

        assertThat(list.get("loadAvailable").asBoolean()).isTrue();
        assertThat(Instant.parse(list.get("updatedAt").asText())).isEqualTo(NOW);
        assertThat(list.get("refreshSeconds").asInt()).isEqualTo(45);
        assertThat(list.get("rows")).hasSize(2);

        JsonNode row = row(list, "bluefin");
        assertThat(row.get("workspaceId").asText()).isEqualTo(bluefin.id().toString());
        assertThat(row.get("companyName").asText()).isEqualTo("Bluefin Co");
        assertThat(row.get("googleDomain").asText()).isEqualTo("bluefin.example");
        assertThat(row.get("status").asText()).isEqualTo("ACTIVE");
        assertThat(row.get("users").asLong()).isEqualTo(12);
        assertThat(row.get("requestsPerMinute").asDouble()).isCloseTo(90.0, within(0.001));
        assertThat(row.get("errorRate").asDouble()).isCloseTo(0.02, within(0.00001));
        assertCount(row, "activeUsers24h", 7);
        assertCount(row, "jobsWaiting", 3);
        assertCount(row, "jobsFailed24h", 0);
        assertCount(row, "aiCallsToday", 41);
        assertCount(row, "storageBytes", 5_000_000_000L);
        assertThat(Instant.parse(row.get("lastSyncAt").asText())).isEqualTo(NOW.minus(Duration.ofHours(1)));
        assertThat(row.get("lastSyncResult").asText()).isEqualTo("SUCCEEDED");
        assertThat(row.get("flags")).isEmpty();
        assertThat(row.get("grafanaUrl").asText())
                .isEqualTo("https://grafana.tsolve.io.vn/d/tenant-load?var-workspace=bluefin");

        JsonNode suspended = row(list, "kestrel");
        assertThat(suspended.get("status").asText()).isEqualTo("SUSPENDED");
        assertThat(suspended.get("users").asLong()).isEqualTo(4);
        // the later good users sync does not hide the projects sync whose latest run failed
        assertThat(Instant.parse(suspended.get("lastSyncAt").asText())).isEqualTo(NOW.minus(Duration.ofMinutes(10)));
        assertThat(suspended.get("lastSyncResult").asText()).isEqualTo("FAILED");
        assertThat(suspended.get("grafanaUrl").asText())
                .isEqualTo("https://grafana.tsolve.io.vn/d/tenant-load?var-workspace=kestrel");

        assertThat(String.join("\n", prometheus.queries))
                .contains(
                        "http_server_requests_seconds_count",
                        "status=~\"5..\"",
                        "tsolve_active_users_24h",
                        "tsolve_workspace_jobs_waiting",
                        "tsolve_workspace_jobs_failed_24h",
                        "tsolve_ai_calls_total",
                        "tsolve_workspace_database_bytes",
                        "tsolve_workspace_object_storage_bytes",
                        "tsolve_jira_sync_last_success_timestamp_seconds",
                        "tsolve_jira_sync_last_failure_timestamp_seconds",
                        "tsolve_jira_connected")
                .doesNotContain("bluefin", "kestrel", "Bluefin", "Kestrel");
        assertThat(prometheus.queries).allSatisfy(query -> assertThat(query)
                .containsPattern("by\\s*\\(\\s*(workspace(\\s*,\\s*(sync|status))?|(sync|status)\\s*,\\s*workspace)"
                        + "\\s*\\)"));
        assertThat(prometheus.queries)
                .filteredOn(query -> query.contains("http_server_requests_seconds_count"))
                .allSatisfy(query -> assertThat(query).contains("[5m]"));
    }

    @Test
    void countsFirstAiSampleOnlyForSeriesNewSinceMidnight_BUG_669() {
        workspace("Bluefin Co", "bluefin", ACTIVE);
        list(service());

        // The fake records PromQL. At 10:30 local time, the lookback must end 37,800 seconds ago at midnight.
        assertThat(prometheus.queries(Column.AI_CALLS)).singleElement().satisfies(query -> assertThat(query)
                .isEqualToIgnoringWhitespace("""
                        sum by (workspace, status) (
                          increase(tsolve_ai_calls_total[37800s]) or min_over_time(tsolve_ai_calls_total[37800s]) * 0
                        ) + sum by (workspace, status) (
                          (min_over_time(tsolve_ai_calls_total[37800s])
                            unless last_over_time(tsolve_ai_calls_total[1h] offset 37800s))
                          or min_over_time(tsolve_ai_calls_total[37800s]) * 0
                        )"""));
    }

    @Test
    void countsAiCallsSinceMidnightInHoChiMinhNotUtc_edge_1() {
        workspace("Bluefin Co", "bluefin", WorkspaceStatus.ACTIVE);

        clock.set(Instant.parse("2026-12-16T18:30:00Z")); // 01:30 on 17/12 in Ho Chi Minh City
        list(service());
        assertThat(prometheus.queries(Column.AI_CALLS))
                .isNotEmpty()
                .allSatisfy(query -> assertThat(windowMinutes(query)).isEqualTo(90));

        prometheus.queries.clear();
        clock.set(NOW); // 10:30 on 17/12
        list(service());
        assertThat(prometheus.queries(Column.AI_CALLS))
                .isNotEmpty()
                .allSatisfy(query -> assertThat(windowMinutes(query)).isEqualTo(630));
    }

    @Test
    void flagsFailingAndHeavyWithEachReasonValueAndLimit_AC_007_3_AC_007_4() {
        properties = properties(0.2, 12, 120, 7, 30, PROMETHEUS);
        for (String site : List.of("errors", "jobs", "syncfail", "stale", "rpm", "waiting", "both", "atlimit")) {
            workspace(site + " company", site, WorkspaceStatus.ACTIVE);
        }
        prometheus.load("errors").errorRate = "0.25";
        prometheus.load("jobs").jobsFailed = 2L;
        Load syncFail = prometheus.load("syncfail");
        syncFail.usersSuccess = NOW.minus(Duration.ofMinutes(10));
        syncFail.projectsFailure = NOW.minus(Duration.ofHours(1));
        prometheus.load("stale").usersSuccess = NOW.minus(Duration.ofHours(30));
        prometheus.load("rpm").requestsPerMinute = 150.0;
        prometheus.load("waiting").jobsWaiting = 8L;
        Load both = prometheus.load("both");
        both.errorRate = "0.5";
        both.jobsWaiting = 9L;
        Load atLimit = prometheus.load("atlimit");
        atLimit.errorRate = "0.2";
        atLimit.requestsPerMinute = 120.0;
        atLimit.jobsWaiting = 7L;
        atLimit.jobsFailed = 0L;
        atLimit.usersSuccess = NOW.minus(Duration.ofHours(12));
        for (String site : List.of("errors", "jobs", "syncfail", "stale", "rpm", "waiting", "both", "atlimit")) {
            prometheus.load(site).connected = 1;
        }
        // enough traffic for the error rate to count (AC-007.3)
        prometheus.load("errors").requestsPerMinute = 10.0;
        both.requestsPerMinute = 10.0;

        JsonNode list = list(service());

        assertOneFlag(list, "errors", "FAILING", "ERROR_RATE", 0.25, 0.2);
        assertOneFlag(list, "jobs", "FAILING", "JOB_FAILED", 2, 0);
        assertOneFlag(list, "syncfail", "FAILING", "SYNC_FAILED", 0, 0);
        assertOneFlag(list, "stale", "FAILING", "SYNC_STALE", 30, 12);
        assertOneFlag(list, "rpm", "HEAVY", "REQUESTS_PER_MINUTE", 150, 120);
        assertOneFlag(list, "waiting", "HEAVY", "JOBS_WAITING", 8, 7);
        assertThat(row(list, "both").get("flags"))
                .extracting(flag -> flag.get("kind").asText())
                .containsExactlyInAnyOrder("FAILING", "HEAVY");
        assertThat(row(list, "atlimit").get("flags")).isEmpty();
    }

    @Test
    void givesASuspendedWorkspaceNoFlag_AC_007_3() {
        workspace("Kestrel Ltd", "kestrel", WorkspaceStatus.SUSPENDED);
        Load load = prometheus.load("kestrel");
        load.errorRate = "0.5";
        load.jobsFailed = 3L;
        load.requestsPerMinute = 500.0;

        WorkspaceLoadServiceImpl service = service();
        JsonNode row = row(list(service), "kestrel");

        assertThat(row.get("errorRate").asDouble()).isCloseTo(0.5, within(0.00001));
        assertCount(row, "jobsFailed24h", 3);
        assertThat(row.get("requestsPerMinute").asDouble()).isCloseTo(500.0, within(0.001));
        assertThat(row.get("flags")).isEmpty();
        assertThat(sites(json(service.list(List.of(), List.of("NONE"), null, null))))
                .isEmpty();
    }

    @Test
    void sortsFailingThenHeavyThenRequestsPerMinuteByDefaultAndByAChosenColumn_AC_007_5() {
        for (String site : List.of("alpha", "bravo", "charlie", "delta", "echo", "foxtrot")) {
            workspace(site + " company", site, WorkspaceStatus.ACTIVE);
        }
        sortLoad("alpha", 50, 0, 0, 300L);
        sortLoad("bravo", 10, 0, 1, 100L);
        sortLoad("charlie", 200, 200, 0, null);
        sortLoad("delta", 20, 0, 1, 500L);
        sortLoad("echo", 400, 0, 0, 200L);
        sortLoad("foxtrot", 90, 0, 0, null);
        WorkspaceLoadServiceImpl service = service();

        assertThat(sites(list(service))).containsExactly("delta", "bravo", "echo", "charlie", "foxtrot", "alpha");
        assertThat(sites(json(service.list(List.of(), List.of(), null, "  "))))
                .containsExactly("delta", "bravo", "echo", "charlie", "foxtrot", "alpha");

        List<String> ascending = sites(json(service.list(List.of(), List.of(), null, "storageBytes,asc")));
        assertThat(ascending).hasSize(6).startsWith("bravo", "echo", "alpha", "delta");
        assertThat(ascending.subList(4, 6)).containsExactlyInAnyOrder("charlie", "foxtrot");
        assertThat(sites(json(service.list(List.of(), List.of(), null, "storageBytes"))))
                .isEqualTo(ascending);

        List<String> descending = sites(json(service.list(List.of(), List.of(), null, "storageBytes,desc")));
        assertThat(descending).hasSize(6).startsWith("delta", "alpha", "echo", "bravo");
        assertThat(descending.subList(4, 6)).containsExactlyInAnyOrder("charlie", "foxtrot");

        assertThat(sites(json(service.list(List.of(), List.of(), null, "companyName,desc"))))
                .containsExactly("foxtrot", "echo", "delta", "charlie", "bravo", "alpha");
    }

    @Test
    void combinesStatusHealthAndSearchFilters_AC_007_6() {
        workspace("Acme Corp", "acme", WorkspaceStatus.ACTIVE);
        workspace("Beta Labs", "beta", WorkspaceStatus.ACTIVE);
        workspace("Gamma Heavy", "gamma", WorkspaceStatus.ACTIVE);
        workspace("Northwind", "nw-hanoi", WorkspaceStatus.SUSPENDED);
        prometheus.load("acme").jobsFailed = 1L;
        complete("beta");
        prometheus.load("gamma").requestsPerMinute = 400.0;
        WorkspaceLoadServiceImpl service = service();

        assertThat(sites(list(service))).containsExactlyInAnyOrder("acme", "beta", "gamma", "nw-hanoi");
        assertThat(filtered(service, List.of("ACTIVE"), List.of("FAILING", "NONE"), null))
                .containsExactlyInAnyOrder("acme", "beta");
        assertThat(filtered(service, List.of(), List.of("HEAVY"), null)).containsExactly("gamma");
        assertThat(filtered(service, List.of("ACTIVE", "SUSPENDED"), List.of(), null))
                .containsExactlyInAnyOrder("acme", "beta", "gamma", "nw-hanoi");
        assertThat(filtered(service, List.of("SUSPENDED"), List.of("FAILING"), null))
                .isEmpty();
        assertThat(filtered(service, List.of(), List.of(), "CORP")).containsExactly("acme");
        assertThat(filtered(service, List.of(), List.of(), "HANOI")).containsExactly("nw-hanoi");
        assertThat(filtered(service, List.of("ACTIVE"), List.of(), "hanoi")).isEmpty();
    }

    enum Outage {
        TIMEOUT,
        HTTP_503,
        ONE_QUERY_ERROR,
        EMPTY_BODY,
        NO_URL,
        NULL_URL
    }

    @ParameterizedTest
    @EnumSource(Outage.class)
    void showsCatalogColumnsAndNullLoadWhenPrometheusFails_AC_007_8_E10(Outage outage) {
        WorkspaceSummary bluefin = workspace("Bluefin Co", "bluefin", WorkspaceStatus.ACTIVE);
        users.put(bluefin.id(), 12L);
        Load load = prometheus.load("bluefin");
        load.requestsPerMinute = 900.0;
        load.jobsFailed = 5L;
        load.jobsWaiting = 500L;
        load.usersSuccess = NOW.minus(Duration.ofHours(1));
        prometheus.outage = outage;
        if (outage == Outage.NO_URL) {
            properties = properties(0.05, 24, 300, 100, 30, "");
        } else if (outage == Outage.NULL_URL) {
            properties = properties(0.05, 24, 300, 100, 30, null);
        }

        JsonNode list = list(service());

        assertThat(list.get("loadAvailable").asBoolean()).isFalse();
        JsonNode row = row(list, "bluefin");
        assertThat(row.get("companyName").asText()).isEqualTo("Bluefin Co");
        assertThat(row.get("googleDomain").asText()).isEqualTo("bluefin.example");
        assertThat(row.get("status").asText()).isEqualTo("ACTIVE");
        assertThat(row.get("users").asLong()).isEqualTo(12);
        assertThat(LOAD_FIELDS)
                .allSatisfy(field ->
                        assertThat(field(row, field).isNull()).as(field).isTrue());
        assertOneFlag(list, "bluefin", "UNKNOWN", "LOAD_UNAVAILABLE", 0, 0);
        assertThat(list.toString()).doesNotContain("SECRET-PROM-DETAIL");
        if (outage == Outage.NO_URL || outage == Outage.NULL_URL) {
            assertThat(prometheus.queries).isEmpty();
        }
    }

    @Test
    @Timeout(5)
    void returnsEmptyAndRestoresInterruptWhenInterrupted_E10() {
        var release = new CountDownLatch(1);
        RestClient.Builder builder = new ConsoleRestClients().prometheusRestClientBuilder(properties);
        MockRestServiceServer.bindTo(builder)
                .ignoreExpectOrder(true)
                .build()
                .expect(ExpectedCount.manyTimes(), request -> {})
                .andRespond(request -> {
                    try {
                        release.await();
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                    }
                    return prometheus.createResponse(request);
                });
        var reader = new PrometheusLoadReader(builder, properties, Duration.ofSeconds(5));
        Thread.currentThread().interrupt();
        try {
            assertThat(reader.read(NOW)).isEmpty();
            assertThat(Thread.currentThread().isInterrupted()).isTrue();
        } finally {
            release.countDown();
            Thread.interrupted();
        }
    }

    @Test
    void givesUpWhenTheQueriesTogetherPassTheLimit_E10() {
        prometheus.load("bluefin").requestsPerMinute = 1.0;
        RestClient.Builder builder = new ConsoleRestClients().prometheusRestClientBuilder(properties);
        MockRestServiceServer.bindTo(builder)
                .ignoreExpectOrder(true)
                .build()
                .expect(ExpectedCount.manyTimes(), request -> {})
                .andRespond(request -> {
                    // each query is well within the limit; the ten together are not
                    LockSupport.parkNanos(Duration.ofMillis(100).toNanos());
                    return prometheus.createResponse(request);
                });
        var reader = new PrometheusLoadReader(builder, properties, Duration.ofMillis(300));

        assertThat(reader.read(NOW)).isEmpty();
    }

    @Test
    void readsEachColumnOnceAndCachesUsersAndAdminSignInFor60Seconds_E18() {
        IntStream.range(0, 200).forEach(i -> workspace("Company " + i, "site-" + i, WorkspaceStatus.ACTIVE));
        WorkspaceLoadServiceImpl service = service();

        list(service);
        assertOneQueryPerColumn();
        assertThat(userReads).hasValue(200);
        verify(accounts, times(200)).signInActivity(any(), any());

        prometheus.queries.clear();
        userReads.set(0);
        clock.set(NOW.plusSeconds(59));
        list(service);
        assertOneQueryPerColumn();
        assertThat(userReads).hasValue(0);
        verify(accounts, times(200)).hasAdminSignedIn(any());
        verify(accounts, times(200)).signInActivity(any(), any());

        clock.set(NOW.plusSeconds(61));
        list(service);
        assertThat(userReads).hasValue(200);
        verify(accounts, times(400)).hasAdminSignedIn(any());
        verify(accounts, times(400)).signInActivity(any(), any());
    }

    @Test
    void leavesOnlyTheMissingFigureEmpty_edge_2() {
        WorkspaceSummary broken = workspace("Broken Users", "broken", WorkspaceStatus.ACTIVE);
        workspace("No Traffic", "idle", WorkspaceStatus.ACTIVE);
        workspace("Infinite Error", "inf", WorkspaceStatus.ACTIVE);
        workspace("No Series", "fresh", WorkspaceStatus.ACTIVE);
        accounts = mock(WorkspaceAccountReader.class);
        when(accounts.signInActivity(any(), any())).thenReturn(new SignInActivity(Optional.empty(), 0));
        when(accounts.countActiveAccounts(any())).thenReturn(3L);
        when(accounts.countActiveAccounts(broken.id()))
                .thenThrow(new IllegalStateException("tenant database unreachable"));
        prometheus.load("broken").requestsPerMinute = 30.0;
        Load idle = prometheus.load("idle");
        idle.requestsPerMinute = 0.0;
        idle.errorRate = "NaN";
        prometheus.load("inf").errorRate = "+Inf";
        complete("idle");
        complete("inf");
        prometheus.load("ghost").jobsFailed = 4L;
        prometheus.load("none").requestsPerMinute = 999.0;

        JsonNode list = list(service());

        assertThat(list.get("loadAvailable").asBoolean()).isTrue();
        assertThat(sites(list)).containsExactlyInAnyOrder("broken", "idle", "inf", "fresh");
        assertThat(row(list, "broken").get("users").isNull()).isTrue();
        assertThat(row(list, "broken").get("requestsPerMinute").asDouble()).isCloseTo(30.0, within(0.001));
        assertThat(row(list, "idle").get("users").asLong()).isEqualTo(3);
        assertThat(row(list, "idle").get("errorRate").isNull()).isTrue();
        assertThat(row(list, "idle").get("flags")).isEmpty();
        assertThat(row(list, "inf").get("errorRate").isNull()).isTrue();
        assertThat(row(list, "inf").get("flags")).isEmpty();
        JsonNode fresh = row(list, "fresh");
        assertThat(fresh.get("users").asLong()).isEqualTo(3);
        assertThat(LOAD_FIELDS)
                .allSatisfy(field ->
                        assertThat(field(fresh, field).isNull()).as(field).isTrue());
        assertOneFlag(list, "fresh", "UNKNOWN", "FIGURES_MISSING", 0, 0);
    }

    // --- honest health (task 20)

    @Test
    void unavailableLoadReadsUnknownNotNoProblem_BUG_594_AC_007_8() {
        workspace("Bluefin Co", "bluefin", WorkspaceStatus.ACTIVE);
        workspace("Kestrel Ltd", "kestrel", WorkspaceStatus.SUSPENDED);
        prometheus.outage = Outage.HTTP_503;
        WorkspaceLoadServiceImpl service = service();

        JsonNode list = list(service);

        assertOneFlag(list, "bluefin", "UNKNOWN", "LOAD_UNAVAILABLE", 0, 0);
        assertThat(row(list, "kestrel").get("flags")).isEmpty();
        assertThat(filtered(service, List.of(), List.of("NONE"), null)).isEmpty();
        assertThat(filtered(service, List.of(), List.of("UNKNOWN"), null)).containsExactly("bluefin");
    }

    @Test
    void missingJobsOrSignalReadsUnknown_AC_007_11() {
        List<String> sites = List.of("nofailed", "nowaiting", "nosignal", "noseries");
        sites.forEach(site -> workspace(site + " company", site, WorkspaceStatus.ACTIVE));
        complete("nofailed").jobsFailed = null;
        complete("nowaiting").jobsWaiting = null;
        complete("nosignal").connected = null;

        JsonNode list = list(service());

        assertThat(list.get("loadAvailable").asBoolean()).isTrue();
        sites.forEach(site -> assertOneFlag(list, site, "UNKNOWN", "FIGURES_MISSING", 0, 0));
    }

    @Test
    void knownProblemIsShownInsteadOfUnknown_AC_007_11() {
        for (String site : List.of("failed", "heavy", "syncfail", "gapwaiting", "gapjobs", "gapsignal")) {
            workspace(site + " company", site, WorkspaceStatus.ACTIVE);
        }
        Load failed = complete("failed");
        failed.jobsFailed = 2L;
        failed.jobsWaiting = null;
        Load heavy = complete("heavy");
        heavy.requestsPerMinute = 400.0;
        heavy.jobsFailed = null;
        heavy.jobsWaiting = null;
        Load syncFail = complete("syncfail");
        syncFail.usersSuccess = NOW.minus(Duration.ofMinutes(10));
        syncFail.projectsFailure = NOW.minus(Duration.ofHours(1));
        syncFail.connected = null;
        complete("gapwaiting").jobsWaiting = null;
        Load gapJobs = complete("gapjobs");
        gapJobs.jobsFailed = null;
        gapJobs.jobsWaiting = null;
        complete("gapsignal").connected = null;

        JsonNode list = list(service());

        assertOneFlag(list, "failed", "FAILING", "JOB_FAILED", 2, 0);
        assertOneFlag(list, "heavy", "HEAVY", "REQUESTS_PER_MINUTE", 400, 300);
        assertOneFlag(list, "syncfail", "FAILING", "SYNC_FAILED", 0, 0);
        for (String site : List.of("gapwaiting", "gapjobs", "gapsignal")) {
            assertOneFlag(list, site, "UNKNOWN", "FIGURES_MISSING", 0, 0);
        }
    }

    @Test
    void noTrafficAndNoFirstSyncAreNotUnknown_AC_007_11() {
        workspace("Quiet Co", "quiet", WorkspaceStatus.ACTIVE);
        workspace("Unsignalled Co", "unsignalled", WorkspaceStatus.ACTIVE);
        complete("quiet").errorRate = "NaN";
        Load unsignalled = complete("unsignalled");
        unsignalled.errorRate = "NaN";
        unsignalled.connected = null;
        WorkspaceLoadServiceImpl service = service();

        JsonNode list = list(service);

        assertThat(row(list, "quiet").get("flags")).isEmpty();
        assertThat(filtered(service, List.of(), List.of("NONE"), null)).containsExactly("quiet");
        assertOneFlag(list, "unsignalled", "UNKNOWN", "FIGURES_MISSING", 0, 0);
    }

    @Test
    void notConnectedIsNotFailingAndHidesTheSync_BUG_595_AC_007_12() {
        for (String site : List.of("failedsync", "stalesync", "linked")) {
            workspace(site + " company", site, WorkspaceStatus.ACTIVE);
        }
        for (String site : List.of("failedsync", "linked")) {
            Load load = complete(site);
            load.usersSuccess = NOW.minus(Duration.ofMinutes(10));
            load.projectsFailure = NOW.minus(Duration.ofHours(1));
        }
        complete("stalesync").usersSuccess = NOW.minus(Duration.ofHours(30));
        prometheus.load("failedsync").connected = 0;
        prometheus.load("stalesync").connected = 0;
        WorkspaceLoadServiceImpl service = service();

        JsonNode list = list(service);

        for (String site : List.of("failedsync", "stalesync")) {
            assertOneFlag(list, site, "JIRA_NOT_CONNECTED", "JIRA_NOT_CONNECTED", 0, 0);
            assertThat(row(list, site).get("lastSyncAt").isNull()).as(site).isTrue();
            assertThat(row(list, site).get("lastSyncResult").isNull()).as(site).isTrue();
        }
        assertThat(filtered(service, List.of(), List.of("FAILING"), null)).containsExactly("linked");
        assertOneFlag(list, "linked", "FAILING", "SYNC_FAILED", 0, 0);
        assertThat(row(list, "linked").get("lastSyncAt").isNull()).isFalse();
        assertThat(row(list, "linked").get("lastSyncResult").asText()).isEqualTo("FAILED");
    }

    @Test
    void notConnectedWithFailedJobIsBoth_AC_007_12() {
        workspace("Failing Co", "failing", WorkspaceStatus.ACTIVE);
        workspace("Heavy Co", "heavy", WorkspaceStatus.ACTIVE);
        Load failing = complete("failing");
        failing.connected = 0;
        failing.jobsFailed = 2L;
        failing.usersSuccess = NOW.minus(Duration.ofMinutes(10));
        failing.projectsFailure = NOW.minus(Duration.ofHours(1));
        Load heavy = complete("heavy");
        heavy.connected = 0;
        heavy.requestsPerMinute = 400.0;

        JsonNode list = list(service());

        assertThat(kinds(list, "failing")).containsExactly("FAILING", "JIRA_NOT_CONNECTED");
        JsonNode reasons = row(list, "failing").get("flags").get(0).get("reasons");
        assertThat(reasons).extracting(reason -> reason.get("code").asText()).containsExactly("JOB_FAILED");
        assertThat(reasons.get(0).get("value").asDouble()).isCloseTo(2, within(0.001));
        assertThat(kinds(list, "heavy")).containsExactly("HEAVY", "JIRA_NOT_CONNECTED");
    }

    @Test
    void errorRateCountsFromTwentyRequests_AC_007_3() {
        for (String site : List.of("nineteen", "twenty", "rounded", "atlimit")) {
            workspace(site + " company", site, WorkspaceStatus.ACTIVE);
        }
        errorLoad("nineteen", 3.8, "0.1");
        errorLoad("twenty", 4.0, "0.1");
        errorLoad("rounded", 3.92, "0.1");
        errorLoad("atlimit", 4.0, "0.05");

        JsonNode list = list(service());

        assertThat(row(list, "nineteen").get("flags")).isEmpty();
        assertThat(row(list, "nineteen").get("errorRate").asDouble()).isCloseTo(0.1, within(0.00001));
        assertOneFlag(list, "twenty", "FAILING", "ERROR_RATE", 0.1, 0.05);
        assertOneFlag(list, "rounded", "FAILING", "ERROR_RATE", 0.1, 0.05);
        assertThat(row(list, "atlimit").get("flags")).isEmpty();
    }

    @Test
    void suspendedGetsNoFlagAndIsNotNoProblem_AC_007_6() {
        List<String> sites = List.of("troubled", "silent", "unlinked");
        sites.forEach(site -> workspace(site + " company", site, WorkspaceStatus.SUSPENDED));
        Load troubled = complete("troubled");
        troubled.errorRate = "0.5";
        troubled.jobsFailed = 3L;
        troubled.jobsWaiting = 500L;
        troubled.requestsPerMinute = 500.0;
        Load unlinked = complete("unlinked");
        unlinked.connected = 0;
        unlinked.usersSuccess = NOW.minus(Duration.ofMinutes(10));
        unlinked.projectsFailure = NOW.minus(Duration.ofHours(1));
        WorkspaceLoadServiceImpl service = service();

        JsonNode list = list(service);

        assertThat(sites(list)).containsExactlyInAnyOrder("troubled", "silent", "unlinked");
        sites.forEach(site -> assertThat(row(list, site).get("flags")).as(site).isEmpty());
        for (String health : List.of("NONE", "UNKNOWN", "JIRA_NOT_CONNECTED", "FAILING")) {
            assertThat(filtered(service, List.of(), List.of(health), null))
                    .as(health)
                    .isEmpty();
            assertThat(filtered(service, List.of("SUSPENDED"), List.of(health), null))
                    .as(health)
                    .isEmpty();
        }
        assertThat(row(list, "unlinked").get("lastSyncAt").isNull()).isTrue();
        assertThat(row(list, "unlinked").get("lastSyncResult").isNull()).isTrue();
    }

    @Test
    void filtersByTheNewHealthValues_AC_007_6() {
        for (String site : List.of("failing", "heavy", "unknown", "unlinked", "both-bad", "fine")) {
            workspace(site + " company", site, WorkspaceStatus.ACTIVE);
        }
        workspace("paused company", "paused", WorkspaceStatus.SUSPENDED);
        complete("failing").jobsFailed = 1L;
        complete("heavy").requestsPerMinute = 400.0;
        complete("unlinked").connected = 0;
        Load bothBad = complete("both-bad");
        bothBad.jobsFailed = 1L;
        bothBad.connected = 0;
        complete("fine");
        complete("paused").connected = 0;
        WorkspaceLoadServiceImpl service = service();

        assertThat(filtered(service, List.of(), List.of("UNKNOWN"), null)).containsExactly("unknown");
        assertThat(filtered(service, List.of(), List.of("JIRA_NOT_CONNECTED"), null))
                .containsExactlyInAnyOrder("unlinked", "both-bad");
        assertThat(filtered(service, List.of(), List.of("UNKNOWN", "NONE"), null))
                .containsExactlyInAnyOrder("unknown", "fine");
        assertThat(filtered(service, List.of(), List.of("FAILING", "JIRA_NOT_CONNECTED"), null))
                .containsExactlyInAnyOrder("failing", "both-bad", "unlinked");
        assertThat(filtered(service, List.of("ACTIVE"), List.of("JIRA_NOT_CONNECTED"), "unlinked"))
                .containsExactly("unlinked");
    }

    @Test
    void ordersFailingHeavyUnknownNotConnectedThenRest_AC_007_5() {
        List<String> active = List.of(
                "failing-1",
                "failing-2",
                "failing-nc",
                "heavy-1",
                "heavy-2",
                "unknown-1",
                "unknown-2",
                "unlinked-1",
                "unlinked-2",
                "rest-1",
                "rest-2");
        active.forEach(site -> workspace(site + " company", site, WorkspaceStatus.ACTIVE));
        workspace("paused company", "paused", WorkspaceStatus.SUSPENDED);
        orderLoad("failing-1", 10).jobsFailed = 1L;
        orderLoad("failing-2", 20).jobsFailed = 1L;
        Load failingUnlinked = orderLoad("failing-nc", 15);
        failingUnlinked.jobsFailed = 1L;
        failingUnlinked.connected = 0;
        orderLoad("heavy-1", 30).jobsWaiting = 200L;
        orderLoad("heavy-2", 40).jobsWaiting = 200L;
        orderLoad("unknown-1", 50).jobsWaiting = null;
        orderLoad("unknown-2", 60).jobsWaiting = null;
        orderLoad("unlinked-1", 70).connected = 0;
        orderLoad("unlinked-2", 80).connected = 0;
        orderLoad("rest-1", 90);
        orderLoad("rest-2", 100);
        orderLoad("paused", 95).jobsFailed = 1L;

        assertThat(sites(list(service())))
                .containsExactly(
                        "failing-2",
                        "failing-nc",
                        "failing-1",
                        "heavy-2",
                        "heavy-1",
                        "unknown-2",
                        "unknown-1",
                        "unlinked-2",
                        "unlinked-1",
                        "rest-2",
                        "paused",
                        "rest-1");
    }

    @Test
    void readsTheConnectionSignalPerWorkspace_AC_007_2() {
        for (String site : List.of("signal-zero", "signal-one", "signal-none")) {
            workspace(site + " company", site, WorkspaceStatus.ACTIVE);
        }
        complete("signal-zero").connected = 0;
        complete("signal-one");
        complete("signal-none").connected = null;

        JsonNode list = list(service());

        assertThat(prometheus.queries)
                .filteredOn(query -> query.contains("tsolve_jira_connected"))
                .singleElement()
                .satisfies(query -> assertThat(query)
                        .containsPattern("by\\s*\\(\\s*workspace\\s*\\)")
                        .doesNotContain("signal-zero", "signal-one", "signal-none"));
        assertOneFlag(list, "signal-zero", "JIRA_NOT_CONNECTED", "JIRA_NOT_CONNECTED", 0, 0);
        assertThat(row(list, "signal-one").get("flags")).isEmpty();
        assertOneFlag(list, "signal-none", "UNKNOWN", "FIGURES_MISSING", 0, 0);
    }

    @Test
    void minimumTrafficIsReadFromItsSetting_AC_007_3() {
        workspace("Under Co", "under", WorkspaceStatus.ACTIVE);
        workspace("Reached Co", "reached", WorkspaceStatus.ACTIVE);

        properties = boundFromApplicationYml();
        errorLoad("under", 3.8, "0.1");
        errorLoad("reached", 4.0, "0.1");
        JsonNode byDefault = list(service());

        assertThat(row(byDefault, "under").get("flags")).isEmpty();
        assertOneFlag(byDefault, "reached", "FAILING", "ERROR_RATE", 0.1, 0.05);

        properties = boundFromApplicationYml("CONSOLE_FAILING_MIN_REQUESTS=50");
        errorLoad("under", 9.8, "0.1");
        errorLoad("reached", 10.0, "0.1");
        JsonNode set = list(service());

        assertThat(row(set, "under").get("flags")).isEmpty();
        assertOneFlag(set, "reached", "FAILING", "ERROR_RATE", 0.1, 0.05);
    }

    @Test
    void notConnectedWithMissingJobsIsBoth_edge_4() {
        workspace("Gap Co", "gap", WorkspaceStatus.ACTIVE);
        Load load = complete("gap");
        load.connected = 0;
        load.jobsFailed = null;
        WorkspaceLoadServiceImpl service = service();

        assertThat(kinds(list(service), "gap")).containsExactly("UNKNOWN", "JIRA_NOT_CONNECTED");
        assertThat(filtered(service, List.of(), List.of("UNKNOWN"), null)).containsExactly("gap");
        assertThat(filtered(service, List.of(), List.of("JIRA_NOT_CONNECTED"), null))
                .containsExactly("gap");
        assertThat(filtered(service, List.of(), List.of("NONE"), null)).isEmpty();
    }

    @Test
    void rowsTellWhetherAnAdminSignedIn_AC_009_1() {
        WorkspaceSummary waiting = workspace("Waiting Co", "waiting", WorkspaceStatus.ACTIVE);
        WorkspaceSummary signed = workspace("Signed Co", "signed", WorkspaceStatus.ACTIVE);
        when(accounts.hasAdminSignedIn(waiting.id())).thenReturn(false);
        when(accounts.hasAdminSignedIn(signed.id())).thenReturn(true);

        JsonNode list = list(service());

        assertThat(row(list, "waiting").get("adminSignedIn").asBoolean()).isFalse();
        assertThat(row(list, "signed").get("adminSignedIn").asBoolean()).isTrue();
    }

    @Test
    void hidesResendWhenTheAdminReadFails_edge_3() {
        WorkspaceSummary broken = workspace("Broken Co", "broken", WorkspaceStatus.ACTIVE);
        WorkspaceSummary waiting = workspace("Waiting Co", "waiting", WorkspaceStatus.ACTIVE);
        when(accounts.hasAdminSignedIn(broken.id()))
                .thenThrow(new IllegalStateException("cannot read ada@broken.example"));
        when(accounts.hasAdminSignedIn(waiting.id())).thenReturn(false);
        Logger logger = (Logger) LoggerFactory.getLogger(WorkspaceLoadServiceImpl.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);

        JsonNode list;
        try {
            list = list(service());
        } finally {
            logger.detachAppender(appender);
        }

        assertThat(row(list, "broken").get("adminSignedIn").asBoolean()).isTrue();
        assertThat(row(list, "waiting").get("adminSignedIn").asBoolean()).isFalse();
        assertThat(appender.list)
                .allSatisfy(event -> assertThat(event.getFormattedMessage()).doesNotContain("@"));
    }

    // --- setup stage, sign-ins and AI calls (task 25)

    @Test
    void stageIsTheLatestStepDone_AC_007_13() {
        WorkspaceSummary approved = created("approved", WorkspaceStatus.ACTIVE);
        WorkspaceSummary admin = created("admin", WorkspaceStatus.ACTIVE);
        WorkspaceSummary jira = created("jira", WorkspaceStatus.ACTIVE);
        WorkspaceSummary noAdmin = created("jira-no-admin", WorkspaceStatus.ACTIVE);
        complete("approved").connected = 0;
        complete("admin").connected = 0;
        complete("jira");
        complete("jira-no-admin");
        adminSignedIn(admin, jira);

        JsonNode list = list(service());

        assertThat(stage(list, "approved")).isEqualTo("APPROVED");
        assertThat(stage(list, "admin")).isEqualTo("ADMIN_SIGNED_IN");
        assertThat(stage(list, "jira")).isEqualTo("JIRA_CONNECTED");
        assertThat(stage(list, "jira-no-admin")).isEqualTo("JIRA_CONNECTED");
        for (WorkspaceSummary workspace : List.of(approved, admin, jira, noAdmin)) {
            assertThat(Instant.parse(
                            field(row(list, workspace.siteName()), "createdAt").asText()))
                    .as(workspace.siteName())
                    .isEqualTo(CREATED);
        }
    }

    @Test
    void aFullySetUpWorkspaceIsSetUp_AC_007_13() {
        adminSignedIn(
                created("done", WorkspaceStatus.ACTIVE),
                created("later-failure", WorkspaceStatus.ACTIVE),
                created("paused", WorkspaceStatus.SUSPENDED),
                created("unlinked", WorkspaceStatus.ACTIVE));
        setUpLoad("done");
        setUpLoad("later-failure").usersFailure = NOW.minus(Duration.ofMinutes(5));
        setUpLoad("paused");
        setUpLoad("unlinked").connected = 0;

        JsonNode list = list(service());

        assertThat(stage(list, "done")).isEqualTo("SET_UP");
        assertThat(stage(list, "later-failure")).isEqualTo("SET_UP");
        assertThat(row(list, "later-failure").get("lastSyncResult").asText()).isEqualTo("FAILED");
        assertThat(stage(list, "paused")).isEqualTo("SET_UP");
        // the signal says not connected, but the people synchronisation has worked: the latest step done
        assertThat(stage(list, "unlinked")).isEqualTo("SET_UP");
    }

    @Test
    void failedAdminReadMakesTheStageUnknown_AC_007_14_E29() {
        WorkspaceSummary full = created("full", WorkspaceStatus.ACTIVE);
        WorkspaceSummary unlinked = created("unlinked", WorkspaceStatus.ACTIVE);
        setUpLoad("full");
        complete("unlinked").connected = 0;
        for (WorkspaceSummary workspace : List.of(full, unlinked)) {
            when(accounts.hasAdminSignedIn(workspace.id())).thenThrow(new IllegalStateException("unreachable"));
        }
        WorkspaceLoadServiceImpl service = service();

        JsonNode failed = list(service);

        for (WorkspaceSummary workspace : List.of(full, unlinked)) {
            assertThat(stage(failed, workspace.siteName()))
                    .as(workspace.siteName())
                    .isNull();
            assertThat(row(failed, workspace.siteName()).get("adminSignedIn").asBoolean())
                    .isTrue();
            verify(accounts, times(1)).hasAdminSignedIn(workspace.id());
        }

        for (WorkspaceSummary workspace : List.of(full, unlinked)) {
            doReturn(true).when(accounts).hasAdminSignedIn(workspace.id());
        }
        JsonNode recovered = list(service);

        assertThat(stage(recovered, "full")).isEqualTo("SET_UP");
        assertThat(stage(recovered, "unlinked")).isEqualTo("ADMIN_SIGNED_IN");
        verify(accounts, times(2)).hasAdminSignedIn(full.id());
        verify(accounts, times(2)).hasAdminSignedIn(unlinked.id());

        for (WorkspaceSummary workspace : List.of(full, unlinked)) {
            doThrow(new IllegalStateException("unreachable")).when(accounts).hasAdminSignedIn(workspace.id());
        }
        clock.set(NOW.plusSeconds(61));
        JsonNode later = list(service);

        assertThat(stage(later, "full")).isNull();
        assertThat(stage(later, "unlinked")).isNull();
    }

    @Test
    void unavailableLoadMakesTheStageUnknown_AC_007_14() {
        WorkspaceSummary active = created("active", WorkspaceStatus.ACTIVE);
        WorkspaceSummary paused = created("paused", WorkspaceStatus.SUSPENDED);
        adminSignedIn(active, paused);
        Instant signedInAt = NOW.minus(Duration.ofDays(1));
        for (WorkspaceSummary workspace : List.of(active, paused)) {
            when(accounts.signInActivity(eq(workspace.id()), any()))
                    .thenReturn(new SignInActivity(Optional.of(signedInAt), 4));
        }
        setUpLoad("active");
        setUpLoad("paused");

        prometheus.outage = Outage.HTTP_503;
        JsonNode down = list(service());
        prometheus.outage = null;
        properties = properties(0.05, 24, 300, 100, 30, "");
        JsonNode unconfigured = list(service());

        for (JsonNode list : List.of(down, unconfigured)) {
            for (String site : List.of("active", "paused")) {
                JsonNode row = row(list, site);
                assertThat(stage(list, site)).as(site).isNull();
                assertThat(Instant.parse(field(row, "createdAt").asText())).isEqualTo(CREATED);
                assertThat(Instant.parse(field(row, "lastSignInAt").asText())).isEqualTo(signedInAt);
                assertCount(row, "activeUsers7d", 4);
            }
        }
    }

    @Test
    void missingSignalMakesTheStageUnknown_AC_007_14() {
        adminSignedIn(
                created("nosignal", WorkspaceStatus.ACTIVE),
                created("noseries", WorkspaceStatus.ACTIVE),
                created("paused", WorkspaceStatus.SUSPENDED),
                created("done", WorkspaceStatus.ACTIVE));
        setUpLoad("nosignal").connected = null;
        setUpLoad("paused").connected = null;
        setUpLoad("done");

        JsonNode list = list(service());

        assertThat(stage(list, "nosignal")).isNull();
        assertThat(stage(list, "noseries")).isNull();
        assertThat(stage(list, "paused")).isNull();
        assertThat(stage(list, "done")).isEqualTo("SET_UP");
    }

    @Test
    void missingCreationTimeMakesTheStageUnknown_AC_007_14() {
        adminSignedIn(workspace("Undated Co", "undated", WorkspaceStatus.ACTIVE), created("dated", ACTIVE));
        setUpLoad("undated");
        setUpLoad("dated");

        JsonNode list = list(service());

        assertThat(stage(list, "undated")).isNull();
        assertThat(field(row(list, "undated"), "createdAt").isNull()).isTrue();
        assertThat(stage(list, "dated")).isEqualTo("SET_UP");
    }

    @Test
    void lastSyncSuccessCountsOnlyThePeopleSync_AC_007_13() {
        adminSignedIn(created("projects", ACTIVE), created("people", ACTIVE), created("both", ACTIVE));
        complete("projects").projectsSuccess = NOW.minus(Duration.ofHours(1));
        setUpLoad("people");
        setUpLoad("both").projectsSuccess = NOW.minus(Duration.ofHours(1));

        JsonNode list = list(service());

        assertThat(stage(list, "projects")).isEqualTo("JIRA_CONNECTED");
        assertThat(row(list, "projects").get("lastSyncResult").asText()).isEqualTo("SUCCEEDED");
        assertThat(stage(list, "people")).isEqualTo("SET_UP");
        assertThat(stage(list, "both")).isEqualTo("SET_UP");
    }

    @Test
    void rowCarriesLastSignInAndSevenDayCount_AC_007_1() {
        WorkspaceSummary busy = created("busy", ACTIVE);
        WorkspaceSummary quiet = created("quiet", ACTIVE);
        WorkspaceSummary unused = created("unused", ACTIVE);
        Instant since = NOW.minus(Duration.ofDays(7));
        Instant busyAt = NOW.minus(Duration.ofHours(2));
        Instant quietAt = NOW.minus(Duration.ofDays(20));
        when(accounts.signInActivity(eq(busy.id()), any())).thenReturn(new SignInActivity(Optional.of(busyAt), 9));
        when(accounts.signInActivity(eq(quiet.id()), any())).thenReturn(new SignInActivity(Optional.of(quietAt), 0));

        JsonNode list = list(service());

        assertThat(Instant.parse(field(row(list, "busy"), "lastSignInAt").asText()))
                .isEqualTo(busyAt);
        assertCount(row(list, "busy"), "activeUsers7d", 9);
        assertThat(Instant.parse(field(row(list, "quiet"), "lastSignInAt").asText()))
                .isEqualTo(quietAt);
        assertCount(row(list, "quiet"), "activeUsers7d", 0);
        assertThat(field(row(list, "unused"), "lastSignInAt").isNull()).isTrue();
        assertCount(row(list, "unused"), "activeUsers7d", 0);
        for (WorkspaceSummary workspace : List.of(busy, quiet, unused)) {
            verify(accounts).signInActivity(workspace.id(), since);
        }
    }

    @Test
    void unreadableActivityLeavesTheTableStanding_AC_007_15() {
        WorkspaceSummary broken = created("broken", ACTIVE);
        WorkspaceSummary fine = created("fine", ACTIVE);
        adminSignedIn(broken, fine);
        setUpLoad("broken").requestsPerMinute = 30.0;
        setUpLoad("fine");
        Instant signedInAt = NOW.minus(Duration.ofHours(2));
        when(accounts.signInActivity(eq(broken.id()), any()))
                .thenThrow(new IllegalStateException("cannot read ada@broken.example"));
        when(accounts.signInActivity(eq(fine.id()), any())).thenReturn(new SignInActivity(Optional.of(signedInAt), 3));
        Logger logger = (Logger) LoggerFactory.getLogger(WorkspaceLoadServiceImpl.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        WorkspaceLoadServiceImpl service = service();

        JsonNode list;
        try {
            list = list(service);
        } finally {
            logger.detachAppender(appender);
        }

        JsonNode row = row(list, "broken");
        assertThat(field(row, "lastSignInAt").isNull()).isTrue();
        assertThat(field(row, "activeUsers7d").isNull()).isTrue();
        assertThat(row.get("users").asLong()).isEqualTo(1);
        assertThat(row.get("requestsPerMinute").asDouble()).isCloseTo(30.0, within(0.001));
        assertThat(stage(list, "broken")).isEqualTo("SET_UP");
        assertThat(row.get("flags")).isEmpty();
        assertThat(Instant.parse(field(row(list, "fine"), "lastSignInAt").asText()))
                .isEqualTo(signedInAt);
        assertCount(row(list, "fine"), "activeUsers7d", 3);
        assertThat(appender.list).anySatisfy(event -> assertThat(event.getFormattedMessage())
                .contains(broken.id().toString(), "IllegalStateException"));
        assertThat(appender.list).allSatisfy(event -> {
            assertThat(event.getFormattedMessage()).doesNotContain("@");
            assertThat(event.getThrowableProxy()).isNull();
        });

        doThrow(new IllegalStateException("unreachable")).when(accounts).signInActivity(eq(fine.id()), any());
        clock.set(NOW.plusSeconds(61));
        JsonNode later = list(service);

        assertThat(field(row(later, "fine"), "lastSignInAt").isNull()).isTrue();
        assertThat(field(row(later, "fine"), "activeUsers7d").isNull()).isTrue();
    }

    @Test
    void splitsAiCallsBySuccessAndFailure_AC_007_2() {
        for (String site : List.of("mixed", "good", "bad", "silent")) {
            workspace(site + " company", site, ACTIVE);
        }
        Load mixed = prometheus.load("mixed");
        mixed.aiCalls = 120L;
        mixed.aiCallsFailed = 3L;
        prometheus.load("good").aiCalls = 120L;
        prometheus.load("bad").aiCallsFailed = 2L;

        JsonNode list = list(service());

        assertThat(field(row(list, "mixed"), "aiCallsFailedToday").isNull()).isFalse();
        assertCount(row(list, "mixed"), "aiCallsToday", 120);
        assertCount(row(list, "mixed"), "aiCallsFailedToday", 3);
        assertCount(row(list, "good"), "aiCallsToday", 120);
        assertCount(row(list, "good"), "aiCallsFailedToday", 0);
        assertCount(row(list, "bad"), "aiCallsToday", 0);
        assertCount(row(list, "bad"), "aiCallsFailedToday", 2);
        assertThat(field(row(list, "silent"), "aiCallsToday").isNull()).isTrue();
        assertThat(field(row(list, "silent"), "aiCallsFailedToday").isNull()).isTrue();
    }

    @Test
    void rowHoldsNoNameOrEmailOfAUser_AC_011_4_E28() {
        adminSignedIn(created("bluefin", ACTIVE));
        setUpLoad("bluefin");
        when(accounts.activeAdminEmails(any())).thenReturn(List.of("ada@bluefin.example"));
        when(accounts.accountEmail(any(), any())).thenReturn("ada@bluefin.example");

        JsonNode list = list(service());

        List<String> names = new ArrayList<>();
        row(list, "bluefin").fieldNames().forEachRemaining(names::add);
        assertThat(names)
                .containsExactlyInAnyOrder(
                        "workspaceId",
                        "companyName",
                        "siteName",
                        "googleDomain",
                        "status",
                        "version",
                        "users",
                        "requestsPerMinute",
                        "errorRate",
                        "activeUsers24h",
                        "jobsWaiting",
                        "jobsFailed24h",
                        "aiCallsToday",
                        "storageBytes",
                        "lastSyncAt",
                        "lastSyncResult",
                        "flags",
                        "grafanaUrl",
                        "adminSignedIn",
                        "setupStage",
                        "createdAt",
                        "lastSignInAt",
                        "activeUsers7d",
                        "aiCallsFailedToday");
        assertThat(list.toString()).doesNotContain("@");
        verify(accounts, never()).activeAdminEmails(any());
        verify(accounts, never()).accountEmail(any(), any());
    }

    @Test
    void sortsBySetupStageInStepOrderUnknownLast_AC_007_13() {
        WorkspaceSummary unknown = created("unknown", ACTIVE);
        WorkspaceSummary done = created("done", ACTIVE);
        created("approved", ACTIVE);
        WorkspaceSummary jira = created("jira", ACTIVE);
        WorkspaceSummary admin = created("admin", ACTIVE);
        adminSignedIn(unknown, done, jira, admin);
        setUpLoad("unknown").connected = null;
        setUpLoad("done");
        complete("approved").connected = 0;
        complete("jira");
        complete("admin").connected = 0;
        assertThat(WorkspaceLoadService.SORT_COLUMNS).containsKey("setupStage");
        WorkspaceLoadServiceImpl service = service();

        for (String sort : List.of("setupStage", "setupStage,asc")) {
            assertThat(sites(json(service.list(List.of(), List.of(), null, sort))))
                    .as(sort)
                    .containsExactly("approved", "admin", "jira", "done", "unknown");
        }
        assertThat(sites(json(service.list(List.of(), List.of(), null, "setupStage,desc"))))
                .containsExactly("done", "jira", "admin", "approved", "unknown");
    }

    @Test
    void sortsByLastSignInAndSevenDayCount_AC_007_5() {
        WorkspaceSummary unreadable = created("unreadable", ACTIVE);
        WorkspaceSummary five = created("five", ACTIVE);
        created("zero", ACTIVE);
        WorkspaceSummary nine = created("nine", ACTIVE);
        when(accounts.signInActivity(eq(unreadable.id()), any())).thenThrow(new IllegalStateException("unreachable"));
        when(accounts.signInActivity(eq(five.id()), any()))
                .thenReturn(new SignInActivity(Optional.of(NOW.minus(Duration.ofHours(1))), 5));
        when(accounts.signInActivity(eq(nine.id()), any()))
                .thenReturn(new SignInActivity(Optional.of(NOW.minus(Duration.ofDays(2))), 9));
        assertThat(WorkspaceLoadService.SORT_COLUMNS)
                .containsKeys("lastSignInAt", "activeUsers7d")
                .doesNotContainKeys("createdAt", "aiCallsFailedToday");
        WorkspaceLoadServiceImpl service = service();

        List<String> oldestFirst = sites(json(service.list(List.of(), List.of(), null, "lastSignInAt,asc")));
        assertThat(oldestFirst).hasSize(4).startsWith("nine", "five");
        assertThat(oldestFirst.subList(2, 4)).containsExactlyInAnyOrder("zero", "unreadable");
        List<String> newestFirst = sites(json(service.list(List.of(), List.of(), null, "lastSignInAt,desc")));
        assertThat(newestFirst).hasSize(4).startsWith("five", "nine");
        assertThat(newestFirst.subList(2, 4)).containsExactlyInAnyOrder("zero", "unreadable");
        assertThat(sites(json(service.list(List.of(), List.of(), null, "activeUsers7d,asc"))))
                .containsExactly("zero", "five", "nine", "unreadable");
        assertThat(sites(json(service.list(List.of(), List.of(), null, "activeUsers7d,desc"))))
                .containsExactly("nine", "five", "zero", "unreadable");
    }

    // --- set-up

    private WorkspaceSummary created(String site, WorkspaceStatus status) {
        return workspace(site + " company", site, status, CREATED);
    }

    private void adminSignedIn(WorkspaceSummary... signed) {
        for (WorkspaceSummary workspace : signed) {
            when(accounts.hasAdminSignedIn(workspace.id())).thenReturn(true);
        }
    }

    /** A complete company whose people synchronisation worked an hour ago. */
    private Load setUpLoad(String site) {
        Load load = complete(site);
        load.usersSuccess = NOW.minus(Duration.ofHours(1));
        return load;
    }

    private WorkspaceLoadServiceImpl service() {
        WorkspaceCatalog catalog = mock(WorkspaceCatalog.class);
        when(catalog.findAll()).thenReturn(workspaces);
        RestClient.Builder builder = new ConsoleRestClients().prometheusRestClientBuilder(properties);
        MockRestServiceServer server =
                MockRestServiceServer.bindTo(builder).ignoreExpectOrder(true).build();
        server.expect(ExpectedCount.manyTimes(), request -> {}).andRespond(prometheus);
        return new WorkspaceLoadServiceImpl(
                catalog, accounts, new PrometheusLoadReader(builder, properties), properties, clock);
    }

    private static ConsoleProperties properties(
            double errorRate, int staleHours, int heavyRpm, int heavyWaiting, int refresh, String prometheusUrl) {
        // bound by name, so a new setting does not change this call
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("console.failing-error-rate", errorRate);
        values.put("console.failing-min-requests", 20);
        values.put("console.stale-sync-hours", staleHours);
        values.put("console.heavy-rpm", heavyRpm);
        values.put("console.heavy-jobs-waiting", heavyWaiting);
        values.put("console.refresh-seconds", refresh);
        values.put("console.grafana-tenant-dashboard-url", GRAFANA);
        if (prometheusUrl != null) {
            values.put("console.prometheus-url", prometheusUrl);
        }
        return new Binder(new MapConfigurationPropertySource(values))
                .bind("console", ConsoleProperties.class)
                .get();
    }

    @EnableConfigurationProperties(ConsoleProperties.class)
    static class BoundSettings {}

    /** The settings as the application reads them: application.yml with these variables. */
    private static ConsoleProperties boundFromApplicationYml(String... variables) {
        AtomicReference<ConsoleProperties> bound = new AtomicReference<>();
        new ApplicationContextRunner()
                .withInitializer(new ConfigDataApplicationContextInitializer())
                .withUserConfiguration(BoundSettings.class)
                .withPropertyValues("CONSOLE_PROMETHEUS_URL=" + PROMETHEUS)
                .withPropertyValues(variables)
                .run(context -> bound.set(context.getBean(ConsoleProperties.class)));
        return bound.get();
    }

    /** A company with no problem and no missing figure: no failed or waiting job, Jira connected. */
    private Load complete(String site) {
        Load load = prometheus.load(site);
        load.jobsFailed = 0L;
        load.jobsWaiting = 0L;
        load.connected = 1;
        return load;
    }

    private Load orderLoad(String site, double rpm) {
        Load load = complete(site);
        load.requestsPerMinute = rpm;
        return load;
    }

    private void errorLoad(String site, double rpm, String errorRate) {
        orderLoad(site, rpm).errorRate = errorRate;
    }

    private static List<String> kinds(JsonNode list, String site) {
        List<String> kinds = new ArrayList<>();
        row(list, site).get("flags").forEach(flag -> kinds.add(flag.get("kind").asText()));
        return kinds;
    }

    private WorkspaceSummary workspace(String company, String site, WorkspaceStatus status) {
        return workspace(company, site, status, null);
    }

    private WorkspaceSummary workspace(String company, String site, WorkspaceStatus status, Instant createdAt) {
        WorkspaceSummary summary = new WorkspaceSummary(
                UUID.randomUUID(),
                site,
                company,
                status,
                site + ".example",
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                0,
                createdAt);
        workspaces.add(summary);
        return summary;
    }

    private void sortLoad(String site, double rpm, long waiting, long failed, Long storage) {
        Load load = prometheus.load(site);
        load.requestsPerMinute = rpm;
        load.jobsWaiting = waiting;
        load.jobsFailed = failed;
        load.storageBytes = storage;
        load.connected = 1;
    }

    // --- reading the result by the field names of the contract

    private static JsonNode list(WorkspaceLoadServiceImpl service) {
        return json(service.list(List.of(), List.of(), null, null));
    }

    private static JsonNode json(Object value) {
        return JSON.valueToTree(value);
    }

    private static JsonNode row(JsonNode list, String site) {
        for (JsonNode row : list.get("rows")) {
            if (row.get("siteName").asText().equals(site)) {
                return row;
            }
        }
        throw new AssertionError("no row for " + site);
    }

    /** A field of the contract; asserted to be there, so a missing one fails as such. */
    private static JsonNode field(JsonNode row, String name) {
        assertThat(row.has(name)).as("row field %s", name).isTrue();
        return row.get(name);
    }

    /** The setup stage of a row; null stands for "Unknown". */
    private static String stage(JsonNode list, String site) {
        JsonNode stage = field(row(list, site), "setupStage");
        return stage.isNull() ? null : stage.asText();
    }

    private static List<String> sites(JsonNode list) {
        List<String> sites = new ArrayList<>();
        list.get("rows").forEach(row -> sites.add(row.get("siteName").asText()));
        return sites;
    }

    private static List<String> filtered(
            WorkspaceLoadServiceImpl service, List<String> status, List<String> health, String q) {
        return sites(json(service.list(status, health, q, null)));
    }

    private static void assertCount(JsonNode row, String field, long expected) {
        assertThat(field(row, field).isIntegralNumber()).as(field).isTrue();
        assertThat(row.get(field).asLong()).as(field).isEqualTo(expected);
    }

    private static void assertOneFlag(
            JsonNode list, String site, String kind, String code, double value, double limit) {
        JsonNode flags = row(list, site).get("flags");
        assertThat(flags).as(site).hasSize(1);
        assertThat(flags.get(0).get("kind").asText()).as(site).isEqualTo(kind);
        JsonNode reasons = flags.get(0).get("reasons");
        assertThat(reasons).as(site).hasSize(1);
        assertThat(reasons.get(0).get("code").asText()).as(site).isEqualTo(code);
        assertThat(reasons.get(0).get("value").asDouble()).as(site).isCloseTo(value, within(0.001));
        assertThat(reasons.get(0).get("limit").asDouble()).as(site).isCloseTo(limit, within(0.001));
    }

    private void assertOneQueryPerColumn() {
        assertThat(prometheus.queries.stream().collect(Collectors.groupingBy(Column::of, Collectors.counting())))
                .containsOnlyKeys(Column.values())
                // successful and failed AI calls may be read together or one by one
                .allSatisfy((column, count) ->
                        assertThat(count).as(column.name()).isBetween(1L, column == Column.AI_CALLS ? 2L : 1L));
    }

    /** The total of the PromQL range selector, such as [90m] or [1h30m], in minutes. */
    private static long windowMinutes(String query) {
        Matcher range = Pattern.compile("\\[((?:\\d+[hms])+)]").matcher(query);
        assertThat(range.find()).as("a range selector in %s", query).isTrue();
        Matcher part = Pattern.compile("(\\d+)([hms])").matcher(range.group(1));
        long seconds = 0;
        while (part.find()) {
            long unit =
                    switch (part.group(2)) {
                        case "h" -> 3600;
                        case "m" -> 60;
                        default -> 1;
                    };
            seconds += Long.parseLong(part.group(1)) * unit;
        }
        return seconds / 60;
    }

    // --- the fake Prometheus

    private enum Column {
        REQUESTS,
        ERRORS,
        ACTIVE_USERS,
        JOBS_WAITING,
        JOBS_FAILED,
        AI_CALLS,
        STORAGE,
        SYNC_SUCCESS,
        SYNC_FAILURE,
        JIRA_CONNECTED;

        static Column of(String query) {
            if (query.contains("http_server_requests_seconds_count")) {
                return query.contains("status=~\"5..\"") ? ERRORS : REQUESTS;
            }
            if (query.contains("tsolve_active_users_24h")) {
                return ACTIVE_USERS;
            }
            if (query.contains("tsolve_workspace_jobs_waiting")) {
                return JOBS_WAITING;
            }
            if (query.contains("tsolve_workspace_jobs_failed_24h")) {
                return JOBS_FAILED;
            }
            if (query.contains("tsolve_ai_calls_total")) {
                return AI_CALLS;
            }
            if (query.contains("tsolve_workspace_database_bytes")
                    || query.contains("tsolve_workspace_object_storage_bytes")) {
                return STORAGE;
            }
            if (query.contains("tsolve_jira_sync_last_success_timestamp_seconds")) {
                return SYNC_SUCCESS;
            }
            if (query.contains("tsolve_jira_sync_last_failure_timestamp_seconds")) {
                return SYNC_FAILURE;
            }
            if (query.contains("tsolve_jira_connected")) {
                return JIRA_CONNECTED;
            }
            throw new AssertionError("unknown query " + query);
        }
    }

    private static final class Load {
        Double requestsPerMinute;
        String errorRate;
        Long activeUsers;
        Long jobsWaiting;
        Long jobsFailed;
        /** Successful AI calls. */
        Long aiCalls;

        Long aiCallsFailed;
        Long storageBytes;
        Instant usersSuccess;
        Instant usersFailure;
        Instant projectsSuccess;
        Instant projectsFailure;
        Integer connected;
    }

    private static final class FakePrometheus implements ResponseCreator {

        private final Map<String, Load> loads = new LinkedHashMap<>();
        private final List<String> queries = Collections.synchronizedList(new ArrayList<>());
        private Outage outage;

        Load load(String site) {
            return loads.computeIfAbsent(site, key -> new Load());
        }

        List<String> queries(Column column) {
            return queries.stream().filter(query -> Column.of(query) == column).toList();
        }

        @Override
        public ClientHttpResponse createResponse(ClientHttpRequest request) throws IOException {
            String query = queryOf((MockClientHttpRequest) request);
            queries.add(query);
            if (outage == Outage.TIMEOUT) {
                return MockRestResponseCreators.withException(new SocketTimeoutException("SECRET-PROM-DETAIL"))
                        .createResponse(request);
            }
            if (outage == Outage.HTTP_503) {
                return MockRestResponseCreators.withStatus(HttpStatus.SERVICE_UNAVAILABLE)
                        .body("SECRET-PROM-DETAIL")
                        .createResponse(request);
            }
            Column column = Column.of(query);
            if (outage == Outage.ONE_QUERY_ERROR && column == Column.JOBS_WAITING) {
                return success("{\"status\":\"error\",\"errorType\":\"execution\",\"error\":\"SECRET-PROM-DETAIL\"}")
                        .createResponse(request);
            }
            if (outage == Outage.EMPTY_BODY && column == Column.JOBS_WAITING) {
                return MockRestResponseCreators.withSuccess().createResponse(request);
            }
            return success(vector(column, query)).createResponse(request);
        }

        private static ResponseCreator success(String body) {
            return MockRestResponseCreators.withSuccess(body, MediaType.APPLICATION_JSON);
        }

        /** The PromQL sent, whether as the query parameter of a GET or as the form field of a POST. */
        private static String queryOf(MockClientHttpRequest request) {
            assertThat(request.getURI().toString()).startsWith(PROMETHEUS + "/api/v1/query");
            String raw = request.getURI().getRawQuery();
            boolean form = raw == null;
            for (String pair : (form ? request.getBodyAsString() : raw).split("&")) {
                if (pair.startsWith("query=")) {
                    String value = pair.substring("query=".length());
                    return form
                            ? URLDecoder.decode(value, StandardCharsets.UTF_8)
                            : UriUtils.decode(value, StandardCharsets.UTF_8);
                }
            }
            throw new AssertionError("no query parameter in " + request.getURI());
        }

        private String vector(Column column, String query) {
            // the query may give requests per second, or already per minute
            boolean perMinute = query.matches("(?s).*(\\*\\s*60\\b|\\b60\\s*\\*|increase\\(.*/\\s*5\\b).*");
            boolean bySync = query.matches("(?s).*by\\s*\\([^)]*\\bsync\\b.*");
            List<String> series = new ArrayList<>();
            loads.forEach((site, load) -> {
                switch (column) {
                    case REQUESTS ->
                        add(
                                series,
                                site,
                                load.requestsPerMinute == null
                                        ? null
                                        : perMinute ? load.requestsPerMinute : load.requestsPerMinute / 60);
                    case ERRORS -> add(series, site, load.errorRate);
                    case ACTIVE_USERS -> add(series, site, load.activeUsers);
                    case JOBS_WAITING -> add(series, site, load.jobsWaiting);
                    case JOBS_FAILED -> add(series, site, load.jobsFailed);
                    case AI_CALLS -> addAiCalls(series, site, query, load);
                    case STORAGE -> add(series, site, load.storageBytes);
                    case SYNC_SUCCESS -> addSync(series, site, bySync, load.usersSuccess, load.projectsSuccess);
                    case SYNC_FAILURE -> addSync(series, site, bySync, load.usersFailure, load.projectsFailure);
                    case JIRA_CONNECTED -> add(series, site, load.connected);
                }
            });
            return "{\"status\":\"success\",\"data\":{\"resultType\":\"vector\",\"result\":[" + String.join(",", series)
                    + "]}}";
        }

        private static void add(List<String> series, String site, Object value) {
            if (value != null) {
                series.add(series("\"workspace\":\"" + site + "\"", value));
            }
        }

        /** A status selector picks its calls; grouping by status gives both series; neither gives their sum. */
        private static void addAiCalls(List<String> series, String site, String query, Load load) {
            boolean success = query.contains("status=\"success\"");
            boolean failure = query.contains("status=\"failure\"");
            if (query.matches("(?s).*by\\s*\\([^)]*\\bstatus\\b.*")) {
                String workspace = "\"workspace\":\"" + site + "\",\"status\":";
                if (load.aiCalls != null && (success || !failure)) {
                    series.add(series(workspace + "\"success\"", load.aiCalls));
                }
                if (load.aiCallsFailed != null && (failure || !success)) {
                    series.add(series(workspace + "\"failure\"", load.aiCallsFailed));
                }
            } else if (success) {
                add(series, site, load.aiCalls);
            } else if (failure) {
                add(series, site, load.aiCallsFailed);
            } else if (load.aiCalls != null || load.aiCallsFailed != null) {
                add(
                        series,
                        site,
                        (load.aiCalls == null ? 0 : load.aiCalls)
                                + (load.aiCallsFailed == null ? 0 : load.aiCallsFailed));
            }
        }

        private static void addSync(
                List<String> series, String site, boolean bySync, Instant usersAt, Instant projectsAt) {
            String workspace = "\"workspace\":\"" + site + "\"";
            if (bySync) {
                if (usersAt != null) {
                    series.add(series(workspace + ",\"sync\":\"users\"", usersAt.getEpochSecond()));
                }
                if (projectsAt != null) {
                    series.add(series(workspace + ",\"sync\":\"projects\"", projectsAt.getEpochSecond()));
                }
                return;
            }
            Instant latest =
                    usersAt == null || (projectsAt != null && projectsAt.isAfter(usersAt)) ? projectsAt : usersAt;
            if (latest != null) {
                series.add(series(workspace, latest.getEpochSecond()));
            }
        }

        private static String series(String labels, Object value) {
            return "{\"metric\":{" + labels + "},\"value\":[1797478200,\"" + value + "\"]}";
        }
    }

    private static final class MutableClock extends Clock {

        private Instant now;

        MutableClock(Instant now) {
            this.now = now;
        }

        void set(Instant instant) {
            now = instant;
        }

        @Override
        public Instant instant() {
            return now;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            MutableClock source = this;
            return new Clock() {
                @Override
                public Instant instant() {
                    return source.instant();
                }

                @Override
                public ZoneId getZone() {
                    return zone;
                }

                @Override
                public Clock withZone(ZoneId other) {
                    return source.withZone(other);
                }
            };
        }
    }
}
