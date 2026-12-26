package vn.tsolve.project.repository;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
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

    public record ProjectDetailRow(
            ProjectSettingsRow settings, String jiraProjectKey, String departmentName, Integer reviewRange) {}

    private static final String SELECT_SETTINGS = """
            SELECT p.public_id, p.status, d.public_id AS department_public_id,
                   p.assist_enabled, p.confidence_threshold,
                   p.auto_close_enabled, p.auto_close_reminder_hours, p.auto_close_close_hours,
                   p.default_resolver_id,
                   p.needs_update_helpful_rate, p.needs_update_min_ratings,
                   p.needs_update_wrong_marks, p.needs_update_wrong_days
            FROM project p
            LEFT JOIN department d ON d.department_id = p.department_id
            """;

    private static final String SELECT_DETAIL = """
            SELECT p.public_id, p.jira_project_key, p.status,
                   d.public_id AS department_public_id, d.name AS department_name,
                   p.assist_enabled, p.confidence_threshold,
                   p.auto_close_enabled, p.auto_close_reminder_hours, p.auto_close_close_hours,
                   p.default_resolver_id,
                   p.needs_update_helpful_rate, p.needs_update_min_ratings,
                   p.needs_update_wrong_marks, p.needs_update_wrong_days,
                   p.review_range
            FROM project p
            LEFT JOIN department d ON d.department_id = p.department_id
            """;

    public Optional<ProjectSettingsRow> findByProjectId(UUID projectId) {
        return jdbc
                .query(SELECT_SETTINGS + "WHERE p.public_id = :projectId", Map.of("projectId", projectId), this::row)
                .stream()
                .findFirst();
    }

    public List<ProjectDetailRow> findAllDetails() {
        return jdbc.query(SELECT_DETAIL + "ORDER BY p.jira_project_key COLLATE \"C\"", Map.of(), this::detailRow);
    }

    public Optional<ProjectDetailRow> findDetailByProjectId(UUID projectId) {
        return jdbc
                .query(
                        SELECT_DETAIL + "WHERE p.public_id = :projectId",
                        Map.of("projectId", projectId),
                        this::detailRow)
                .stream()
                .findFirst();
    }

    public Optional<ProjectDetailRow> findDetailByJiraProjectKey(String jiraProjectKey) {
        return jdbc
                .query(
                        SELECT_DETAIL + "WHERE p.jira_project_key = :key",
                        Map.of("key", jiraProjectKey),
                        this::detailRow)
                .stream()
                .findFirst();
    }

    /** Whether the account is Active and holds the ADMIN role in the bound Workspace (AC-001.3, AC-013.5, AC-014.9). */
    public boolean isActiveAdmin(UUID accountId) {
        return hasActiveRole(accountId, "ADMIN");
    }

    /** Whether the account is Active and holds the PROJECT_MANAGER role in the bound Workspace (AC-017.2). */
    public boolean isActiveProjectManager(UUID accountId) {
        return hasActiveRole(accountId, "PROJECT_MANAGER");
    }

    private boolean hasActiveRole(UUID accountId, String role) {
        if (accountId == null) {
            return false;
        }
        return Boolean.TRUE.equals(
                jdbc.queryForObject("""
                SELECT EXISTS (
                    SELECT 1
                    FROM app_user u
                    WHERE u.id = :accountId
                      AND u.status = 'ACTIVE'
                      AND EXISTS (
                          SELECT 1
                          FROM user_role r
                          WHERE r.user_id = u.id
                            AND r.role = :role
                      )
                )
                """, Map.of("accountId", accountId, "role", role), Boolean.class));
    }

    public List<ProjectDetailRow> findActive() {
        return jdbc.query(SELECT_DETAIL + "WHERE p.status = 'ACTIVE' ORDER BY p.public_id", Map.of(), this::detailRow);
    }

    public Optional<String> findJiraProjectKey(UUID projectId) {
        return jdbc
                .query(
                        "SELECT jira_project_key FROM project WHERE public_id = :projectId",
                        Map.of("projectId", projectId),
                        (rs, rowNum) -> rs.getString("jira_project_key"))
                .stream()
                .findFirst();
    }

    /**
     * Updates the Project's Department from its public UUID (or clears it when {@code after} is {@code null}) only
     * while its current Department public UUID still matches {@code expectedBefore} and, when setting a Department,
     * that Department is {@code ACTIVE}.
     */
    public int updateDepartment(UUID projectId, UUID expectedBefore, UUID after) {
        MapSqlParameterSource params =
                new MapSqlParameterSource().addValue("projectId", projectId).addValue("expectedBefore", expectedBefore);
        if (after == null) {
            return jdbc.update("""
                    UPDATE project
                    SET department_id = NULL
                    WHERE public_id = :projectId
                      AND (SELECT cur.public_id FROM department cur WHERE cur.department_id = project.department_id)
                          IS NOT DISTINCT FROM CAST(:expectedBefore AS uuid)
                    """, params);
        }
        params.addValue("after", after);
        return jdbc.update("""
                UPDATE project
                SET department_id = (
                    SELECT target.department_id
                    FROM department target
                    WHERE target.public_id = :after
                      AND target.status = 'ACTIVE'
                )
                WHERE public_id = :projectId
                  AND (SELECT cur.public_id FROM department cur WHERE cur.department_id = project.department_id)
                      IS NOT DISTINCT FROM CAST(:expectedBefore AS uuid)
                  AND EXISTS (
                      SELECT 1
                      FROM department target
                      WHERE target.public_id = :after
                        AND target.status = 'ACTIVE'
                  )
                """, params);
    }

    /** Clears {@code default_resolver_id} only while it still matches {@code expectedResolverId}. */
    public int clearDefaultResolver(UUID projectId, UUID expectedResolverId) {
        if (expectedResolverId == null) {
            return 0;
        }
        return jdbc.update("""
                UPDATE project
                SET default_resolver_id = NULL
                WHERE public_id = :projectId
                  AND default_resolver_id = :expectedResolverId
                """, Map.of("projectId", projectId, "expectedResolverId", expectedResolverId));
    }

    /** Locks the Project row {@code FOR UPDATE} inside a write transaction. */
    public void lockProject(UUID projectId) {
        jdbc.query(
                "SELECT public_id FROM project WHERE public_id = :projectId FOR UPDATE",
                Map.of("projectId", projectId),
                (rs, rowNum) -> rs.getObject(1, UUID.class));
    }

    /**
     * Inserts an activated Project with null Department, P9 defaults and {@code review_range = 3}; empty when another
     * Project already holds the key (AC-014.1, AC-014.7, W-E1).
     */
    public Optional<UUID> insertActivatedProject(String jiraProjectKey) {
        return jdbc.query("""
                        INSERT INTO project (department_id, jira_project_key, review_range, status,
                                assist_enabled, confidence_threshold, auto_close_enabled,
                                auto_close_reminder_hours, auto_close_close_hours, default_resolver_id,
                                needs_update_helpful_rate, needs_update_min_ratings,
                                needs_update_wrong_marks, needs_update_wrong_days, assist_first_enabled_at)
                        VALUES (NULL, :key, 3, 'ACTIVE', TRUE, NULL, FALSE, 8, 16, NULL, NULL, NULL, NULL, NULL,
                                now())
                        ON CONFLICT (jira_project_key) DO NOTHING
                        RETURNING public_id
                        """, Map.of("key", jiraProjectKey), (rs, rowNum) -> rs.getObject(1, UUID.class)).stream()
                .findFirst();
    }

    /** Reactivates a Removed Project in place, updating its key to Jira's canonical key (AC-014.2, W-E2). */
    public int reactivateProject(UUID projectId, String jiraProjectKey) {
        return jdbc.update("""
                UPDATE project
                SET status = 'ACTIVE',
                    jira_project_key = :key,
                    assist_first_enabled_at = CASE WHEN assist_enabled
                        THEN COALESCE(assist_first_enabled_at, now()) ELSE assist_first_enabled_at END
                WHERE public_id = :projectId
                  AND status = 'REMOVED'
                """, Map.of("projectId", projectId, "key", jiraProjectKey));
    }

    /** Deactivates an Active Project in place without touching its Solutions, members or settings (AC-016.1). */
    public int deactivateProject(UUID projectId) {
        return jdbc.update("""
                UPDATE project
                SET status = 'REMOVED'
                WHERE public_id = :projectId
                  AND status = 'ACTIVE'
                """, Map.of("projectId", projectId));
    }

    /** Saves the settings and, the first time Issue Assist is on, when that was (AC-022.9). */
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
            Integer needsUpdateWrongDays,
            int reviewRange) {
        return jdbc.update(
                """
                UPDATE project
                SET assist_enabled = :assistEnabled,
                    assist_first_enabled_at = CASE WHEN :assistEnabled
                        THEN COALESCE(assist_first_enabled_at, now()) ELSE assist_first_enabled_at END,
                    confidence_threshold = :confidenceThreshold,
                    auto_close_enabled = :autoCloseEnabled,
                    auto_close_reminder_hours = :autoCloseReminderHours,
                    auto_close_close_hours = :autoCloseCloseHours,
                    default_resolver_id = :defaultResolverId,
                    needs_update_helpful_rate = :needsUpdateHelpfulRate,
                    needs_update_min_ratings = :needsUpdateMinRatings,
                    needs_update_wrong_marks = :needsUpdateWrongMarks,
                    needs_update_wrong_days = :needsUpdateWrongDays,
                    review_range = :reviewRange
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
                        .addValue("needsUpdateWrongDays", needsUpdateWrongDays)
                        .addValue("reviewRange", reviewRange));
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

    private ProjectDetailRow detailRow(ResultSet rs, int rowNum) throws SQLException {
        return new ProjectDetailRow(
                row(rs, rowNum),
                rs.getString("jira_project_key"),
                rs.getString("department_name"),
                rs.getObject("review_range", Integer.class));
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
