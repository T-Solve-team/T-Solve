package vn.tsolve.console.service.impl;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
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

    private final RestClient client;
    private final boolean configured;

    public PrometheusLoadReader(RestClient.Builder builder, ConsoleProperties properties) {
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
            Long storageBytes,
            Instant lastSyncAt,
            SyncResult lastSyncResult) {

        static final Figures NONE = new Figures(null, null, null, null, null, null, null, null, null);
    }

    private record Sample(String workspace, String sync, double value) {}

    /** Figures by site name; empty when Prometheus is not configured, cannot be reached or fails a query. */
    Optional<Map<String, Figures>> read(Instant now) {
        if (!configured) {
            return Optional.empty();
        }
        try {
            return Optional.of(readAll(now));
        } catch (RuntimeException e) {
            // Type only: a message can hold the Prometheus URL or its error text.
            log.warn("Load figures unavailable; cause={}", e.getClass().getSimpleName());
            return Optional.empty();
        }
    }

    private Map<String, Figures> readAll(Instant now) {
        long sinceMidnight = Math.max(
                1,
                Duration.between(now.atZone(LOCAL_ZONE).truncatedTo(ChronoUnit.DAYS), now.atZone(LOCAL_ZONE))
                        .toSeconds());
        Map<String, Double> requests = byWorkspace(REQUESTS + " * 60");
        Map<String, Double> errorRates = byWorkspace(ERROR_RATE);
        Map<String, Double> activeUsers = byWorkspace("max by (workspace) (tsolve_active_users_24h)");
        Map<String, Double> waiting = byWorkspace("max by (workspace) (tsolve_workspace_jobs_waiting)");
        Map<String, Double> failed = byWorkspace("max by (workspace) (tsolve_workspace_jobs_failed_24h)");
        Map<String, Double> aiCalls =
                byWorkspace("sum by (workspace) (increase(tsolve_ai_calls_total[" + sinceMidnight + "s]))");
        Map<String, Double> storage = byWorkspace("max by (workspace) (tsolve_workspace_database_bytes)"
                + " + max by (workspace) (tsolve_workspace_object_storage_bytes)");
        List<Sample> successes = query(SYNC_SUCCESS);
        List<Sample> failures = query(SYNC_FAILURE);

        Map<String, Instant> lastSync = new HashMap<>();
        Map<String, Double> lastSuccess = new HashMap<>();
        for (Sample sample : successes) {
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
        for (Map<String, ?> column :
                List.of(requests, errorRates, activeUsers, waiting, failed, aiCalls, storage, lastSync)) {
            for (String site : column.keySet()) {
                figures.computeIfAbsent(
                        site,
                        key -> new Figures(
                                requests.get(key),
                                errorRates.get(key),
                                count(activeUsers.get(key)),
                                count(waiting.get(key)),
                                count(failed.get(key)),
                                count(aiCalls.get(key)),
                                count(storage.get(key)),
                                lastSync.get(key),
                                !lastSync.containsKey(key)
                                        ? null
                                        : syncFailed.containsKey(key) ? SyncResult.FAILED : SyncResult.SUCCEEDED));
            }
        }
        return figures;
    }

    private Map<String, Double> byWorkspace(String promql) {
        Map<String, Double> values = new HashMap<>();
        query(promql).forEach(sample -> values.put(sample.workspace(), sample.value()));
        return values;
    }

    private List<Sample> query(String promql) {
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
                    labels.path("workspace").asText(), labels.path("sync").asText(), Double.parseDouble(text)));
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
