package vn.tsolve.project.repository;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import vn.tsolve.analytics.service.port.AssistSettingsHistory.ThresholdChange;

/**
 * The threshold changes of a Project and when Issue Assist was first on for it (AC-022.8, AC-022.9). The first time is
 * a column of {@code project} that {@link ProjectSettingsRepository} sets with the switch itself.
 */
@Repository
public class ProjectAssistHistoryRepository {
    private final NamedParameterJdbcTemplate jdbc;

    public ProjectAssistHistoryRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Stores one change in the caller's transaction; a null value is the Workspace default. The time is taken after
     * the caller locked the Project, so two saves keep their order.
     */
    public void recordThresholdChange(UUID projectId, BigDecimal oldValue, BigDecimal newValue) {
        jdbc.update(
                """
                INSERT INTO project_threshold_change (project_id, changed_at, old_value, new_value)
                VALUES (:projectId, clock_timestamp(), :oldValue, :newValue)
                """,
                new MapSqlParameterSource()
                        .addValue("projectId", projectId)
                        .addValue("oldValue", oldValue)
                        .addValue("newValue", newValue));
    }

    public Optional<Instant> findFirstEnabledAt(UUID projectId) {
        return jdbc
                .query(
                        "SELECT assist_first_enabled_at FROM project"
                                + " WHERE public_id = :projectId AND assist_first_enabled_at IS NOT NULL",
                        Map.of("projectId", projectId),
                        (rs, rowNum) -> rs.getTimestamp(1).toInstant())
                .stream()
                .findFirst();
    }

    /** The changes from {@code from} (inclusive) to {@code to} (exclusive), oldest first. */
    public List<ThresholdChange> findThresholdChanges(UUID projectId, Instant from, Instant to) {
        return jdbc.query(
                """
                SELECT changed_at, old_value, new_value
                FROM project_threshold_change
                WHERE project_id = :projectId AND changed_at >= :from AND changed_at < :to
                ORDER BY changed_at, project_threshold_change_id
                """,
                Map.of("projectId", projectId, "from", Timestamp.from(from), "to", Timestamp.from(to)),
                this::change);
    }

    private ThresholdChange change(ResultSet rs, int rowNum) throws SQLException {
        return new ThresholdChange(
                rs.getTimestamp("changed_at").toInstant(),
                rs.getBigDecimal("old_value"),
                rs.getBigDecimal("new_value"));
    }
}
