package vn.tsolve.identity.repository;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import javax.sql.DataSource;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import vn.tsolve.identity.dto.JiraSyncRunResponse;
import vn.tsolve.identity.dto.JiraSyncRunResponse.Skipped;
import vn.tsolve.identity.dto.JiraSyncRunResponse.Status;
import vn.tsolve.identity.service.JiraUserReconciler.Result;

@Repository
public class JiraSyncRunRepository {
    private static final int LOCK_NAMESPACE = 539;
    private static final int RESERVE_ATTEMPTS = 3;

    private final JdbcTemplate jdbc;
    private final DataSource dataSource;
    private final ObjectMapper mapper;

    public JiraSyncRunRepository(JdbcTemplate jdbc, DataSource dataSource, ObjectMapper mapper) {
        this.jdbc = jdbc;
        this.dataSource = dataSource;
        this.mapper = mapper;
    }

    public UUID reserve() {
        for (int attempt = 0; attempt < RESERVE_ATTEMPTS; attempt++) {
            List<UUID> inserted = jdbc.queryForList("""
                    INSERT INTO jira_sync_run DEFAULT VALUES
                    ON CONFLICT ((true)) WHERE status IN ('QUEUED', 'RUNNING') DO NOTHING
                    RETURNING jira_sync_run_id
                    """, UUID.class);
            if (!inserted.isEmpty()) {
                return inserted.getFirst();
            }
            List<UUID> inFlight = jdbc.queryForList("""
                    SELECT jira_sync_run_id
                    FROM jira_sync_run
                    WHERE status IN ('QUEUED', 'RUNNING')
                    """, UUID.class);
            if (!inFlight.isEmpty()) {
                return inFlight.getFirst();
            }
        }
        throw new IllegalStateException("Could not reserve a Jira sync run");
    }

    public Optional<Delivery> lockForDelivery(boolean recoverRunning) {
        return jdbc
                .query(
                        """
                SELECT jira_sync_run_id, status
                FROM jira_sync_run
                WHERE (status = 'QUEUED' AND NOT enqueued) OR (status = 'RUNNING' AND ?)
                FOR UPDATE SKIP LOCKED
                """,
                        (row, index) -> new Delivery(
                                row.getObject("jira_sync_run_id", UUID.class),
                                "RUNNING".equals(row.getString("status"))),
                        recoverRunning)
                .stream()
                .findFirst();
    }

    public void markEnqueued(UUID runId) {
        jdbc.update("UPDATE jira_sync_run SET enqueued = true WHERE jira_sync_run_id = ?", runId);
    }

    public boolean claim(UUID runId, UUID attemptId, Instant now) {
        return jdbc.update("""
                UPDATE jira_sync_run
                SET status = 'RUNNING', started_at = coalesce(started_at, ?), attempt_id = ?
                WHERE jira_sync_run_id = ? AND status IN ('QUEUED', 'RUNNING')
                """, now.atOffset(ZoneOffset.UTC), attemptId, runId) == 1;
    }

    public boolean lockAttempt(UUID runId, UUID attemptId) {
        return !jdbc.queryForList("""
                SELECT jira_sync_run_id FROM jira_sync_run
                WHERE jira_sync_run_id = ? AND attempt_id = ?
                FOR UPDATE
                """, UUID.class, runId, attemptId).isEmpty();
    }

    public void succeed(UUID runId, Instant finishedAt, Result result) {
        List<Skipped> skipped = result.skipped().stream()
                .map(user -> new Skipped(user.displayName(), user.reason()))
                .toList();
        jdbc.update(
                """
                UPDATE jira_sync_run
                SET status = 'SUCCEEDED', finished_at = ?, attempt_id = NULL,
                    created = ?, updated = ?, deactivated = ?, reactivated = ?,
                    skipped = ?::jsonb, warnings = ?::jsonb
                WHERE jira_sync_run_id = ?
                """,
                finishedAt.atOffset(ZoneOffset.UTC),
                result.created(),
                result.updated(),
                result.deactivated(),
                result.reactivated(),
                json(skipped),
                json(result.warnings()),
                runId);
    }

    public void fail(UUID runId, UUID attemptId, Instant finishedAt, Integer jiraStatusCode) {
        jdbc.update("""
                UPDATE jira_sync_run
                SET status = 'FAILED', finished_at = ?, attempt_id = NULL, jira_status_code = ?
                WHERE jira_sync_run_id = ? AND attempt_id = ?
                """, finishedAt.atOffset(ZoneOffset.UTC), jiraStatusCode, runId, attemptId);
    }

    public Optional<JiraSyncRunResponse> findLatestStarted() {
        return jdbc
                .query("""
                SELECT status, started_at, finished_at, created, updated, deactivated, reactivated, skipped, warnings
                FROM jira_sync_run
                WHERE started_at IS NOT NULL
                ORDER BY started_at DESC, created_at DESC
                LIMIT 1
                """, (row, index) -> {
                    OffsetDateTime finishedAt = row.getObject("finished_at", OffsetDateTime.class);
                    return new JiraSyncRunResponse(
                            Status.valueOf(row.getString("status")),
                            row.getObject("started_at", OffsetDateTime.class).toInstant(),
                            finishedAt == null ? null : finishedAt.toInstant(),
                            row.getInt("created"),
                            row.getInt("updated"),
                            row.getInt("deactivated"),
                            row.getInt("reactivated"),
                            read(row.getString("skipped"), new TypeReference<List<Skipped>>() {}),
                            read(row.getString("warnings"), new TypeReference<List<String>>() {}));
                })
                .stream()
                .findFirst();
    }

    /** End time of the latest run that ended in the given terminal status (AC-013.23). */
    public Optional<Instant> findLatestFinishedAt(Status status) {
        return Optional.ofNullable(jdbc.queryForObject(
                        "SELECT max(finished_at) FROM jira_sync_run WHERE status = ? AND finished_at IS NOT NULL",
                        OffsetDateTime.class,
                        status.name()))
                .map(OffsetDateTime::toInstant);
    }

    /** Keep the lock on its own session so Jira reads need no open transaction. PostgreSQL releases it on session loss. */
    public boolean withExecutionLock(UUID runId, Runnable action) {
        try (Connection session = dataSource.getConnection()) {
            try {
                if (!advisoryLock(session, runId, "SELECT pg_try_advisory_lock(?, ?)")) {
                    return false;
                }
                try {
                    action.run();
                    return true;
                } finally {
                    advisoryLock(session, runId, "SELECT pg_advisory_unlock(?, ?)");
                }
            } catch (SQLException failure) {
                // A pooled connection must not be returned with a session lock still held.
                session.abort(Runnable::run);
                throw failure;
            }
        } catch (SQLException failure) {
            throw new DataAccessResourceFailureException("Could not use Jira sync execution lock", failure);
        }
    }

    private static boolean advisoryLock(Connection session, UUID runId, String sql) throws SQLException {
        try (var statement = session.prepareStatement(sql)) {
            statement.setInt(1, LOCK_NAMESPACE);
            statement.setInt(2, runId.hashCode());
            try (var result = statement.executeQuery()) {
                return result.next() && result.getBoolean(1);
            }
        }
    }

    private String json(Object value) {
        try {
            return mapper.writeValueAsString(value);
        } catch (JsonProcessingException failure) {
            throw new IllegalStateException("Could not serialize the Jira sync result", failure);
        }
    }

    private <T> T read(String json, TypeReference<T> type) {
        try {
            return mapper.readValue(json, type);
        } catch (JsonProcessingException failure) {
            throw new IllegalStateException("Could not deserialize the Jira sync result", failure);
        }
    }

    public record Delivery(UUID runId, boolean running) {}
}
