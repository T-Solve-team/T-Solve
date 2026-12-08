package vn.tsolve.identity.repository;

import java.sql.Types;
import java.util.Collection;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import vn.tsolve.common.security.Role;
import vn.tsolve.identity.account.AccountSource;
import vn.tsolve.identity.account.AccountStatus;
import vn.tsolve.identity.account.DeactivationReason;

@Repository
public class JiraUserSyncRepository {
    private final NamedParameterJdbcTemplate jdbc;

    public JiraUserSyncRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record AccountState(
            UUID id,
            String email,
            String fullName,
            AccountSource source,
            AccountStatus status,
            DeactivationReason reason,
            UUID departmentId,
            boolean departmentConflict,
            String jiraAccountId,
            Set<Role> roles,
            Map<UUID, String> memberships) {

        public Map<String, Object> auditValues() {
            Map<String, Object> values = new LinkedHashMap<>();
            values.put("source", source.name());
            values.put("status", status.name());
            values.put("deactivationReason", reason == null ? null : reason.name());
            values.put("fullName", fullName);
            values.put("roles", roles.stream().sorted().map(Role::name).toList());
            values.put("departmentId", departmentId);
            values.put("departmentConflict", departmentConflict);
            values.put("memberships", memberships);
            values.put("jiraAccountId", jiraAccountId);
            return values;
        }
    }

    public void lockAccounts() {
        jdbc.query(
                "SELECT id FROM app_user ORDER BY id FOR NO KEY UPDATE",
                Map.of(),
                (row, index) -> row.getObject(1, UUID.class));
    }

    public List<AccountState> accounts() {
        Map<UUID, Map<UUID, String>> memberships = new HashMap<>();
        jdbc.query("SELECT user_id, project_id, role_in_project FROM project_membership", Map.of(), row -> {
            memberships
                    .computeIfAbsent(row.getObject("user_id", UUID.class), ignored -> new HashMap<>())
                    .put(row.getObject("project_id", UUID.class), row.getString("role_in_project"));
        });
        return jdbc.query("""
                SELECT u.id, u.email, u.full_name, u.source, u.status, u.deactivation_reason,
                       d.public_id AS department, u.department_conflict, l.tracker_account_id,
                       ARRAY(SELECT r.role FROM user_role r WHERE r.user_id = u.id) AS roles
                FROM app_user u
                LEFT JOIN department d ON d.department_id = u.department_id
                LEFT JOIN jira_account_links l ON l.account_id = u.id
                ORDER BY u.id
                """, Map.of(), (row, index) -> {
            UUID id = row.getObject("id", UUID.class);
            String reason = row.getString("deactivation_reason");
            Set<Role> roles = EnumSet.of(Role.EMPLOYEE);
            for (String role : (String[]) row.getArray("roles").getArray()) {
                roles.add(Role.valueOf(role));
            }
            return new AccountState(
                    id,
                    row.getString("email"),
                    row.getString("full_name"),
                    AccountSource.valueOf(row.getString("source")),
                    AccountStatus.valueOf(row.getString("status")),
                    reason == null ? null : DeactivationReason.valueOf(reason),
                    row.getObject("department", UUID.class),
                    row.getBoolean("department_conflict"),
                    row.getString("tracker_account_id"),
                    Set.copyOf(roles),
                    Map.copyOf(memberships.getOrDefault(id, Map.of())));
        });
    }

    public void insertAccount(UUID id, String email) {
        jdbc.update("""
                INSERT INTO app_user(id, email, status, source, created_at)
                VALUES (:id, :email, 'ACTIVE', 'JIRA', now())
                """, Map.of("id", id, "email", email));
    }

    public void discardUnlinkedAccount(UUID id) {
        jdbc.update("DELETE FROM app_user WHERE id = :id", Map.of("id", id));
    }

    public void updateJiraFields(UUID id, String name, UUID departmentId, boolean conflict) {
        jdbc.update(
                """
                UPDATE app_user SET source = 'JIRA', full_name = :name, department_conflict = :conflict,
                    department_id = (SELECT department_id FROM department WHERE public_id = :department),
                    status = CASE WHEN deactivation_reason = 'REMOVED_FROM_JIRA' THEN 'ACTIVE' ELSE status END,
                    deactivation_reason = CASE WHEN deactivation_reason = 'REMOVED_FROM_JIRA'
                                               THEN NULL ELSE deactivation_reason END
                WHERE id = :id
                """,
                new MapSqlParameterSource("id", id)
                        .addValue("name", name)
                        .addValue("department", departmentId, Types.OTHER)
                        .addValue("conflict", conflict));
    }

    public void deactivate(UUID id) {
        jdbc.update("""
                UPDATE app_user SET status = 'DEACTIVATED', deactivation_reason = 'REMOVED_FROM_JIRA' WHERE id = :id
                """, Map.of("id", id));
    }

    public List<UUID> lockActiveProjects(Collection<UUID> ids) {
        if (ids.isEmpty()) {
            return List.of();
        }
        var active = jdbc.query("""
                SELECT public_id FROM project WHERE public_id IN (:ids) AND status = 'ACTIVE'
                ORDER BY public_id FOR SHARE
                """, Map.of("ids", ids), (row, index) -> row.getObject(1, UUID.class));
        if (!active.isEmpty()) {
            jdbc.query("""
                    SELECT project_id, user_id FROM project_membership WHERE project_id IN (:ids)
                    ORDER BY project_id, user_id FOR UPDATE
                    """, Map.of("ids", active), (row, index) -> row.getObject(1, UUID.class));
        }
        return active;
    }

    public void replaceMemberships(UUID projectId, Map<UUID, String> current, Map<UUID, String> desired) {
        for (UUID member : current.keySet()) {
            if (!desired.containsKey(member)) {
                jdbc.update(
                        "DELETE FROM project_membership WHERE project_id = :project AND user_id = :user",
                        Map.of("project", projectId, "user", member));
            }
        }
        desired.forEach((id, role) -> {
            if (!role.equals(current.get(id))) {
                jdbc.update("""
                        INSERT INTO project_membership(project_id, user_id, role_in_project)
                        VALUES (:project, :user, :role)
                        ON CONFLICT (user_id, project_id) DO UPDATE SET role_in_project = EXCLUDED.role_in_project
                        """, Map.of("project", projectId, "user", id, "role", role));
            }
        });
    }

    public void deriveProjectRoles(Collection<UUID> excluded) {
        if (excluded.isEmpty()) {
            jdbc.update("""
                    DELETE FROM user_role r WHERE r.role IN ('PROJECT_MANAGER', 'TICKET_RESOLVER')
                      AND NOT EXISTS (
                        SELECT 1 FROM project_membership m WHERE m.user_id = r.user_id
                          AND m.role_in_project = CASE WHEN r.role = 'PROJECT_MANAGER' THEN 'PROJECT_MANAGER' ELSE 'MEMBER' END)
                    """, Map.of());
            jdbc.update("""
                    INSERT INTO user_role(user_id, role, assigned_at)
                    SELECT DISTINCT user_id,
                        CASE WHEN role_in_project = 'PROJECT_MANAGER' THEN 'PROJECT_MANAGER' ELSE 'TICKET_RESOLVER' END, now()
                    FROM project_membership
                    ON CONFLICT (user_id, role) DO NOTHING
                    """, Map.of());
            return;
        }
        Map<String, Object> params = Map.of("excluded", excluded);
        jdbc.update("""
                DELETE FROM user_role r WHERE r.role IN ('PROJECT_MANAGER', 'TICKET_RESOLVER')
                  AND r.user_id NOT IN (:excluded)
                  AND NOT EXISTS (
                    SELECT 1 FROM project_membership m WHERE m.user_id = r.user_id
                      AND m.role_in_project = CASE WHEN r.role = 'PROJECT_MANAGER' THEN 'PROJECT_MANAGER' ELSE 'MEMBER' END)
                """, params);
        jdbc.update("""
                INSERT INTO user_role(user_id, role, assigned_at)
                SELECT DISTINCT user_id,
                    CASE WHEN role_in_project = 'PROJECT_MANAGER' THEN 'PROJECT_MANAGER' ELSE 'TICKET_RESOLVER' END, now()
                FROM project_membership
                WHERE user_id NOT IN (:excluded)
                ON CONFLICT (user_id, role) DO NOTHING
                """, params);
    }
}
