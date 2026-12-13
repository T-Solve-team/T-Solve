package vn.tsolve.project.repository;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import vn.tsolve.project.entity.ProjectStatus;

@Repository
public class ProjectSettingsRepository {
    private final NamedParameterJdbcTemplate jdbc;

    public ProjectSettingsRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record ProjectSettingsRow(
            UUID projectId,
            ProjectStatus status,
            UUID departmentId,
            boolean assistEnabled,
            BigDecimal confidenceThreshold,
            boolean autoCloseEnabled,
            int autoCloseReminderHours,
            int autoCloseCloseHours,
            UUID defaultResolverId,
            BigDecimal needsUpdateHelpfulRate,
            Integer needsUpdateMinRatings,
            Integer needsUpdateWrongMarks,
            Integer needsUpdateWrongDays) {}

    public Optional<ProjectSettingsRow> findByProjectId(UUID projectId) {
        return jdbc.query("""
                        SELECT p.public_id, p.status, d.public_id AS department_public_id,
                               p.assist_enabled, p.confidence_threshold,
                               p.auto_close_enabled, p.auto_close_reminder_hours, p.auto_close_close_hours,
                               p.default_resolver_id,
                               p.needs_update_helpful_rate, p.needs_update_min_ratings,
                               p.needs_update_wrong_marks, p.needs_update_wrong_days
                        FROM project p
                        LEFT JOIN department d ON d.department_id = p.department_id
                        WHERE p.public_id = :projectId
                        """, Map.of("projectId", projectId), this::row).stream()
                .findFirst();
    }

    public int updateSettings(
            UUID projectId,
            boolean assistEnabled,
            BigDecimal confidenceThreshold,
            boolean autoCloseEnabled,
            int autoCloseReminderHours,
            int autoCloseCloseHours,
            UUID defaultResolverId,
            BigDecimal needsUpdateHelpfulRate,
            Integer needsUpdateMinRatings,
            Integer needsUpdateWrongMarks,
            Integer needsUpdateWrongDays) {
        return jdbc.update(
                """
                UPDATE project
                SET assist_enabled = :assistEnabled,
                    confidence_threshold = :confidenceThreshold,
                    auto_close_enabled = :autoCloseEnabled,
                    auto_close_reminder_hours = :autoCloseReminderHours,
                    auto_close_close_hours = :autoCloseCloseHours,
                    default_resolver_id = :defaultResolverId,
                    needs_update_helpful_rate = :needsUpdateHelpfulRate,
                    needs_update_min_ratings = :needsUpdateMinRatings,
                    needs_update_wrong_marks = :needsUpdateWrongMarks,
                    needs_update_wrong_days = :needsUpdateWrongDays
                WHERE public_id = :projectId
                """,
                new MapSqlParameterSource()
                        .addValue("projectId", projectId)
                        .addValue("assistEnabled", assistEnabled)
                        .addValue("confidenceThreshold", confidenceThreshold)
                        .addValue("autoCloseEnabled", autoCloseEnabled)
                        .addValue("autoCloseReminderHours", autoCloseReminderHours)
                        .addValue("autoCloseCloseHours", autoCloseCloseHours)
                        .addValue("defaultResolverId", defaultResolverId)
                        .addValue("needsUpdateHelpfulRate", needsUpdateHelpfulRate)
                        .addValue("needsUpdateMinRatings", needsUpdateMinRatings)
                        .addValue("needsUpdateWrongMarks", needsUpdateWrongMarks)
                        .addValue("needsUpdateWrongDays", needsUpdateWrongDays));
    }

    private ProjectSettingsRow row(ResultSet rs, int rowNum) throws SQLException {
        return new ProjectSettingsRow(
                rs.getObject("public_id", UUID.class),
                ProjectStatus.valueOf(rs.getString("status")),
                rs.getObject("department_public_id", UUID.class),
                rs.getBoolean("assist_enabled"),
                rs.getBigDecimal("confidence_threshold"),
                rs.getBoolean("auto_close_enabled"),
                rs.getInt("auto_close_reminder_hours"),
                rs.getInt("auto_close_close_hours"),
                rs.getObject("default_resolver_id", UUID.class),
                rs.getBigDecimal("needs_update_helpful_rate"),
                rs.getObject("needs_update_min_ratings", Integer.class),
                rs.getObject("needs_update_wrong_marks", Integer.class),
                rs.getObject("needs_update_wrong_days", Integer.class));
    }
}
