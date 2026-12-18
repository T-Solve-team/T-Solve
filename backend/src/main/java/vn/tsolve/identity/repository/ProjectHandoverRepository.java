package vn.tsolve.identity.repository;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.support.SqlArrayValue;
import org.springframework.stereotype.Repository;
import vn.tsolve.identity.dto.ProjectHandedOver;

@Repository
public class ProjectHandoverRepository {
    private final NamedParameterJdbcTemplate jdbc;

    public ProjectHandoverRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void add(UUID projectId, UUID previousAccountId, UUID runId) {
        jdbc.update("""
                INSERT INTO project_handover_pending(project_id, previous_account_id, run_id)
                SELECT public_id, :accountId, :runId
                FROM project
                WHERE public_id = :projectId AND status = 'ACTIVE'
                ON CONFLICT (project_id, previous_account_id, run_id) DO NOTHING
                """, Map.of("projectId", projectId, "accountId", previousAccountId, "runId", runId));
    }

    public List<WaitingHandover> findWaiting() {
        return jdbc.query(
                """
                SELECT h.project_handover_pending_id, h.project_id, h.previous_account_id,
                       p.jira_project_key, d.name
                FROM project_handover_pending h
                JOIN project p ON p.public_id = h.project_id
                LEFT JOIN department d ON d.department_id = p.department_id
                WHERE h.event_at IS NULL
                """,
                Map.of(),
                (row, index) -> new WaitingHandover(
                        row.getObject("project_handover_pending_id", UUID.class),
                        row.getObject("project_id", UUID.class),
                        row.getObject("previous_account_id", UUID.class),
                        row.getString("jira_project_key"),
                        row.getString("name")));
    }

    public void markReady(WaitingHandover waiting, Set<UUID> recipients, String message, Instant time) {
        jdbc.update(
                """
                UPDATE project_handover_pending
                SET recipient_account_ids = :recipients, notification_text = :message, event_at = :time,
                    project_key = :projectKey, department_name = :departmentName
                WHERE project_handover_pending_id = :id
                """,
                new MapSqlParameterSource()
                        .addValue("recipients", new SqlArrayValue("uuid", recipients.toArray()))
                        .addValue("message", message)
                        .addValue("time", time.atOffset(ZoneOffset.UTC))
                        .addValue("projectKey", waiting.projectKey())
                        .addValue("departmentName", waiting.departmentName())
                        .addValue("id", waiting.id()));
    }

    public List<UUID> readyIds() {
        return jdbc.queryForList("""
                SELECT project_handover_pending_id FROM project_handover_pending
                WHERE event_at IS NOT NULL
                ORDER BY created_at, project_handover_pending_id
                """, Map.of(), UUID.class);
    }

    public Optional<ProjectHandedOver> lockReady(UUID id) {
        return jdbc
                .query("""
                SELECT project_id, previous_account_id, run_id, recipient_account_ids, event_at,
                       project_key, department_name, notification_text
                FROM project_handover_pending
                WHERE project_handover_pending_id = :id AND event_at IS NOT NULL
                FOR UPDATE
                """, Map.of("id", id), (row, index) -> {
                    UUID previous = row.getObject("previous_account_id", UUID.class);
                    return new ProjectHandedOver(
                            row.getObject("project_id", UUID.class),
                            previous,
                            Set.of((UUID[])
                                    row.getArray("recipient_account_ids").getArray()),
                            row.getObject("event_at", OffsetDateTime.class).toInstant(),
                            row.getString("project_key"),
                            row.getString("department_name"),
                            row.getString("notification_text"),
                            row.getObject("run_id", UUID.class) + ":" + previous);
                })
                .stream()
                .findFirst();
    }

    public void remove(UUID id) {
        jdbc.update("DELETE FROM project_handover_pending WHERE project_handover_pending_id = :id", Map.of("id", id));
    }

    public record WaitingHandover(
            UUID id, UUID projectId, UUID previousAccountId, String projectKey, String departmentName) {}
}
