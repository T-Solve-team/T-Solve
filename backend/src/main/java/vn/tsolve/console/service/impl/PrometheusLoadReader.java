package vn.tsolve.console.service.impl;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestClient;
import vn.tsolve.console.config.ConsoleProperties;
import vn.tsolve.console.dto.WorkspaceLoadRow.SyncResult;

/**
 * The load columns from Prometheus, the source Grafana uses (AC-007.2): one query per column for all Workspaces at
 * once, keyed by the {@code workspace} label (the site name). No query holds catalog or user text.
 */
public class PrometheusLoadReader {

    private static final Logger log = LoggerFactory.getLogger(PrometheusLoadReader.class);

    private static final ZoneId LOCAL_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    private static final String REQUESTS = "sum by (workspace) (rate(http_server_requests_seconds_count[5m]))";
    private static final String SERVER_ERRORS =
            "sum by (workspace) (rate(http_server_requests_seconds_count{status=~\"5..\"}[5m]))";
    // "or all * 0": a Workspace with traffic and no 5xx has an error rate of 0, not an empty answer.
    private static final String ERROR_RATE = "(" + SERVER_ERRORS + " or " + REQUESTS + " * 0) / " + REQUESTS;
    private static final String SYNC_SUCCESS =
            "max by (workspace, sync) (tsolve_jira_sync_last_success_timestamp_seconds)";
    private static final String SYNC_FAILURE =
            "max by (workspace, sync) (tsolve_jira_sync_last_failure_timestamp_seconds)";

    /** For all the queries together (E10); each one alone is bounded by the client. */
    private static final Duration TOTAL_LIMIT = Duration.ofSeconds(5);

    private final RestClient client;
    private final boolean configured;
    private final Duration limit;

    public PrometheusLoadReader(RestClient.Builder builder, ConsoleProperties properties) {
        this(builder, properties, TOTAL_LIMIT);
    }

    PrometheusLoadReader(RestClient.Builder builder, ConsoleProperties properties, Duration limit) {
        this.limit = limit;
        this.client = builder.build();
        this.configured = properties.prometheusUrl() != null
                && !properties.prometheusUrl().isBlank();
    }

    /** The figures of one Workspace; null where Prometheus has none. */
    record Figures(
            Double requestsPerMinute,
            Double errorRate,
            Long activeUsers24h,
            Long jobsWaiting,
            Long jobsFailed24h,
            Long aiCallsToday,
            Long aiCallsFailedToday,
            Long storageBytes,
            Instant lastSyncAt,
            SyncResult lastSyncResult,
            Boolean jiraConnected,
            // Whether the people synchronisation has worked at least once, connected or not (AC-007.13).
            boolean peopleSynced) {

        static final Figures NONE =
                new Figures(null, null, null, null, null, null, null, null, null, null, null, false);
    }

    private record Sample(String workspace, String sync, String status, double value) {}

    /** Figures by site name; empty when Prometheus is not configured, cannot be reached or fails a query. */
    Optional<Map<String, Figures>> read(Instant now) {
        if (!configured) {
            return Optional.empty();
        }
        var task = new FutureTask<>(() -> readAll(now));
        Thread.ofVirtual().start(task);
        try {
            return Optional.of(task.get(limit.toMillis(), TimeUnit.MILLISECONDS));
        } catch (ExecutionException e) {
            unavailable(e.getCause());
        } catch (TimeoutException e) {
            unavailable(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            unavailable(e);
        }
        task.cancel(true);
        return Optional.empty();
    }

    // Type only: a message can hold the Prometheus URL or its error text.
    private static void unavailable(Throwable cause) {
        log.warn("Load figures unavailable; cause={}", cause.getClass().getSimpleName());
    }

    private Map<String, Figures> readAll(Instant now) {
        Map<String, Double> requests = byWorkspace(REQUESTS + " * 60");
        Map<String, Double> errorRates = byWorkspace(ERROR_RATE);
        Map<String, Double> activeUsers = byWorkspace("max by (workspace) (tsolve_active_users_24h)");
        Map<String, Double> waiting = byWorkspace("max by (workspace) (tsolve_workspace_jobs_waiting)");
        Map<String, Double> failed = byWorkspace("max by (workspace) (tsolve_workspace_jobs_failed_24h)");
        Map<String, Double> aiSucceeded = new HashMap<>();
        Map<String, Double> aiFailed = new HashMap<>();
        query(aiCalls(now)).forEach(sample -> ("failure".equals(sample.status()) ? aiFailed : aiSucceeded)
                .put(sample.workspace(), sample.value()));
        Map<String, Double> storage = byWorkspace("max by (workspace) (tsolve_workspace_database_bytes)"
                + " + max by (workspace) (tsolve_workspace_object_storage_bytes)");
        List<Sample> successes = query(SYNC_SUCCESS);
        List<Sample> failures = query(SYNC_FAILURE);
        Map<String, Double> connected = byWorkspace("max by (workspace) (tsolve_jira_connected)");

        Map<String, Instant> lastSync = new HashMap<>();
        Map<String, Double> lastSuccess = new HashMap<>();
        Set<String> peopleSynced = new HashSet<>();
        for (Sample sample : successes) {
            if ("users".equals(sample.sync())) {
                peopleSynced.add(sample.workspace());
            }
            lastSuccess.put(sample.workspace() + "/" + sample.sync(), sample.value());
            lastSync.merge(sample.workspace(), instant(sample), PrometheusLoadReader::later);
        }
        // One failing sync marks the Workspace, however well the other one went.
        Map<String, Boolean> syncFailed = new HashMap<>();
        for (Sample sample : failures) {
            lastSync.merge(sample.workspace(), instant(sample), PrometheusLoadReader::later);
            Double success = lastSuccess.get(sample.workspace() + "/" + sample.sync());
            if (success == null || sample.value() > success) {
                syncFailed.put(sample.workspace(), true);
            }
        }

        Map<String, Figures> figures = new HashMap<>();
        for (Map<String, ?> column : List.of(
                requests,
                errorRates,
                activeUsers,
                waiting,
                failed,
                aiSucceeded,
                aiFailed,
                storage,
                lastSync,
                connected)) {
            for (String site : column.keySet()) {
                figures.computeIfAbsent(site, key -> {
                    Boolean jira = connected.containsKey(key) ? connected.get(key) > 0 : null;
                    // A company that is not connected shows no synchronisation and cannot fail one (AC-007.12).
                    Instant syncedAt = Boolean.FALSE.equals(jira) ? null : lastSync.get(key);
                    // A company with calls of one result only has 0 of the other; with none, neither is known.
                    boolean aiUsed = aiSucceeded.containsKey(key) || aiFailed.containsKey(key);
                    return new Figures(
                            requests.get(key),
                            errorRates.get(key),
                            count(activeUsers.get(key)),
                            count(waiting.get(key)),
                            count(failed.get(key)),
                            aiUsed ? count(aiSucceeded.getOrDefault(key, 0.0)) : null,
                            aiUsed ? count(aiFailed.getOrDefault(key, 0.0)) : null,
                            count(storage.get(key)),
                            syncedAt,
                            syncedAt == null
                                    ? null
                                    : syncFailed.containsKey(key) ? SyncResult.FAILED : SyncResult.SUCCEEDED,
                            jira,
                            peopleSynced.contains(key));
                });
            }
        }
        return figures;
    }

    private static String aiCalls(Instant now) {
        long sinceMidnight = Math.max(
                1,
                Duration.between(now.atZone(LOCAL_ZONE).truncatedTo(ChronoUnit.DAYS), now.atZone(LOCAL_ZONE))
                        .toSeconds());
        // Micrometer starts at the first call. Add the minimum only for new series. The zero fallbacks
        // keep both sides of the sum present for single samples and existing series.
        // ponytail: Restarts can lower the minimum. A monitoring gap over 1h across midnight can mask old series.
        return """
                sum by (workspace, status) (
                  increase(tsolve_ai_calls_total[%1$ds]) or min_over_time(tsolve_ai_calls_total[%1$ds]) * 0
                ) + sum by (workspace, status) (
                  (min_over_time(tsolve_ai_calls_total[%1$ds])
                    unless last_over_time(tsolve_ai_calls_total[1h] offset %1$ds))
                  or min_over_time(tsolve_ai_calls_total[%1$ds]) * 0
                )""".formatted(sinceMidnight);
    }

    private Map<String, Double> byWorkspace(String promql) {
        Map<String, Double> values = new HashMap<>();
        query(promql).forEach(sample -> values.put(sample.workspace(), sample.value()));
        return values;
    }

    private List<Sample> query(String promql) {
        // The HTTP client ignores interrupts, so a read given up on stops before its next query.
        if (Thread.currentThread().isInterrupted()) {
            throw new IllegalStateException("The load read was given up");
        }
        var form = new LinkedMultiValueMap<String, String>();
        form.add("query", promql);
        JsonNode body = client.post()
                .uri("/api/v1/query")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(form)
                .retrieve()
                .body(JsonNode.class);
        if (body == null || !"success".equals(body.path("status").asText())) {
            throw new IllegalStateException("Prometheus did not answer the query");
        }
        List<Sample> samples = new ArrayList<>();
        for (JsonNode series : body.path("data").path("result")) {
            String text = series.path("value").path(1).asText();
            // NaN is 0/0 (no traffic): no figure. Prometheus writes infinities as +Inf, -Inf.
            if (text.equals("NaN") || text.endsWith("Inf")) {
                continue;
            }
            JsonNode labels = series.path("metric");
            samples.add(new Sample(
                    labels.path("workspace").asText(),
                    labels.path("sync").asText(),
                    labels.path("status").asText(),
                    Double.parseDouble(text)));
        }
        return samples;
    }

    private static Long count(Double value) {
        return value == null ? null : Math.round(value);
    }

    private static Instant instant(Sample sample) {
        return Instant.ofEpochSecond((long) sample.value());
    }

    private static Instant later(Instant first, Instant second) {
        return first.isAfter(second) ? first : second;
    }
}
