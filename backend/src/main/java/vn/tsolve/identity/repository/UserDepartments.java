package vn.tsolve.identity.repository;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import vn.tsolve.identity.dto.DepartmentRefResponse;

/** The SQL of {@code user_department}, shared by the repositories of this package. All Departments are equal (ID21). */
final class UserDepartments {
    private UserDepartments() {}

    /** The Departments of each Account by name, ignoring case; an Account without one has no entry (AC-004.9). */
    static Map<UUID, List<DepartmentRefResponse>> byAccount(NamedParameterJdbcTemplate jdbc, Collection<UUID> ids) {
        Map<UUID, List<DepartmentRefResponse>> departments = new HashMap<>();
        if (ids.isEmpty()) {
            return departments;
        }
        jdbc.query("""
                SELECT ud.user_id, d.public_id, d.name
                FROM user_department ud JOIN department d ON d.department_id = ud.department_id
                WHERE ud.user_id IN (:ids)
                ORDER BY lower(d.name), d.department_id
                """, Map.of("ids", ids), (RowCallbackHandler) row -> departments
                .computeIfAbsent(row.getObject("user_id", UUID.class), ignored -> new ArrayList<>())
                .add(new DepartmentRefResponse(row.getObject("public_id", UUID.class), row.getString("name"))));
        return departments;
    }

    /** Whether every id names an Active Department (AC-005.12, AC-007.13). */
    static boolean allActive(NamedParameterJdbcTemplate jdbc, Collection<UUID> publicIds) {
        if (publicIds.isEmpty()) {
            return true;
        }
        Long active = jdbc.queryForObject(
                "SELECT count(*) FROM department WHERE public_id IN (:ids) AND status = 'ACTIVE'",
                Map.of("ids", publicIds),
                Long.class);
        return active != null && active == publicIds.size();
    }

    /** Makes these the only Departments of the Account. */
    static void replace(NamedParameterJdbcTemplate jdbc, UUID userId, Collection<UUID> publicIds) {
        if (publicIds.isEmpty()) {
            jdbc.update("DELETE FROM user_department WHERE user_id = :user", Map.of("user", userId));
            return;
        }
        Map<String, Object> params = Map.of("user", userId, "ids", publicIds);
        jdbc.update("""
                DELETE FROM user_department WHERE user_id = :user
                  AND department_id NOT IN (SELECT department_id FROM department WHERE public_id IN (:ids))
                """, params);
        jdbc.update("""
                INSERT INTO user_department(user_id, department_id)
                SELECT :user, department_id FROM department WHERE public_id IN (:ids)
                ON CONFLICT (user_id, department_id) DO NOTHING
                """, params);
    }
}
