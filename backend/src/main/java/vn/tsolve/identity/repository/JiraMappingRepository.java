package vn.tsolve.identity.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.namedparam.SqlParameterSource;
import org.springframework.stereotype.Repository;
import vn.tsolve.identity.dto.DepartmentRefResponse;
import vn.tsolve.identity.dto.JiraMappingResponse;
import vn.tsolve.identity.dto.JiraMappingResponse.CategoryMapping;
import vn.tsolve.identity.dto.JiraMappingResponse.GroupMapping;
import vn.tsolve.identity.dto.JiraMappingResponse.ProjectRole;
import vn.tsolve.identity.dto.JiraMappingResponse.ProjectRoleMapping;

@Repository
public class JiraMappingRepository {
    private final NamedParameterJdbcTemplate jdbc;

    public JiraMappingRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void lockReplacement() {
        // The lock of UserRoleUpdateRepository.serializeUpdates: a member added in T-Solve and the first role mapping
        // never pass each other (AC-017.3). It also serializes the first write, when there are no rows to lock.
        jdbc.query("SELECT pg_advisory_xact_lock(110, 7)", Map.of(), (rs, row) -> true);
    }

    public JiraMappingResponse read(boolean activeDepartmentsOnly) {
        // A single statement gives all three lists the same snapshot during a concurrent replacement.
        return jdbc.query("""
                SELECT * FROM (
                    SELECT 'role' AS kind, jira_id, jira_name, project_role, NULL AS public_id, NULL AS department_name
                    FROM jira_role_mapping
                    UNION ALL
                    SELECT 'group', m.jira_id, m.jira_name, NULL, d.public_id, d.name
                    FROM jira_group_mapping m JOIN department d ON d.department_id = m.department_id
                    WHERE NOT :activeOnly OR d.status = 'ACTIVE'
                    UNION ALL
                    SELECT 'category', m.jira_id, m.jira_name, NULL, d.public_id, d.name
                    FROM jira_category_mapping m JOIN department d ON d.department_id = m.department_id
                    WHERE NOT :activeOnly OR d.status = 'ACTIVE'
                ) mapping
                ORDER BY lower(jira_name), jira_id
                """, Map.of("activeOnly", activeDepartmentsOnly), rs -> {
            var roles = new ArrayList<ProjectRoleMapping>();
            var groups = new ArrayList<GroupMapping>();
            var categories = new ArrayList<CategoryMapping>();
            while (rs.next()) {
                String id = rs.getString("jira_id");
                String name = rs.getString("jira_name");
                switch (rs.getString("kind")) {
                    case "role" ->
                        roles.add(new ProjectRoleMapping(id, name, ProjectRole.valueOf(rs.getString("project_role"))));
                    case "group" -> groups.add(new GroupMapping(id, name, departmentRef(rs)));
                    case "category" -> categories.add(new CategoryMapping(id, name, departmentRef(rs)));
                    default -> throw new IllegalStateException("Unexpected Jira mapping kind");
                }
            }
            return new JiraMappingResponse(roles, groups, categories);
        });
    }

    public Map<UUID, DepartmentRefResponse> lockActiveDepartments(Collection<UUID> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        return jdbc.query("""
                SELECT public_id, name AS department_name FROM department
                WHERE public_id IN (:ids) AND status = 'ACTIVE' ORDER BY department_id FOR SHARE
                """, Map.of("ids", ids), rs -> {
            Map<UUID, DepartmentRefResponse> departments = new HashMap<>();
            while (rs.next()) {
                DepartmentRefResponse department = departmentRef(rs);
                departments.put(department.departmentId(), department);
            }
            return departments;
        });
    }

    public List<DepartmentRefResponse> findActiveDepartments() {
        return jdbc.query("""
                SELECT public_id, name AS department_name FROM department
                WHERE status = 'ACTIVE' ORDER BY lower(name), public_id
                """, Map.of(), (rs, row) -> departmentRef(rs));
    }

    public void replace(JiraMappingResponse mapping) {
        jdbc.update("DELETE FROM jira_role_mapping", Map.of());
        jdbc.update("DELETE FROM jira_group_mapping", Map.of());
        jdbc.update("DELETE FROM jira_category_mapping", Map.of());

        jdbc.batchUpdate(
                """
                INSERT INTO jira_role_mapping (jira_id, jira_name, project_role)
                VALUES (:id, :name, :role)
                """,
                mapping.projectRoles().stream()
                        .map(row -> jiraValues(row.jiraRoleId(), row.jiraRoleName())
                                .addValue("role", row.projectRole().name()))
                        .toArray(SqlParameterSource[]::new));
        jdbc.batchUpdate(
                """
                INSERT INTO jira_group_mapping (jira_id, jira_name, department_id)
                VALUES (:id, :name, (SELECT department_id FROM department WHERE public_id = :department))
                """,
                mapping.groups().stream()
                        .map(row -> jiraValues(row.jiraGroupId(), row.jiraGroupName())
                                .addValue("department", row.department().departmentId()))
                        .toArray(SqlParameterSource[]::new));
        jdbc.batchUpdate(
                """
                INSERT INTO jira_category_mapping (jira_id, jira_name, department_id)
                VALUES (:id, :name, (SELECT department_id FROM department WHERE public_id = :department))
                """,
                mapping.categories().stream()
                        .map(row -> jiraValues(row.jiraCategoryId(), row.jiraCategoryName())
                                .addValue("department", row.department().departmentId()))
                        .toArray(SqlParameterSource[]::new));
    }

    private static DepartmentRefResponse departmentRef(ResultSet rs) throws SQLException {
        return new DepartmentRefResponse(rs.getObject("public_id", UUID.class), rs.getString("department_name"));
    }

    private static MapSqlParameterSource jiraValues(String id, String name) {
        return new MapSqlParameterSource("id", id).addValue("name", name);
    }
}
