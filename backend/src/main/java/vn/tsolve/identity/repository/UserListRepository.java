package vn.tsolve.identity.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import vn.tsolve.common.security.Role;
import vn.tsolve.identity.account.AccountSource;
import vn.tsolve.identity.account.AccountStatus;
import vn.tsolve.identity.account.DeactivationReason;
import vn.tsolve.identity.dto.DepartmentRefResponse;
import vn.tsolve.identity.dto.UserAccountResponse;
import vn.tsolve.identity.dto.UserListQuery;

@Repository
public class UserListRepository {
    static final String ACCOUNT_COLUMNS = """
            SELECT u.id, u.full_name, u.email, u.status, u.last_sign_in_at,
                   u.source, u.deactivation_reason, u.department_conflict,
                   EXISTS (SELECT 1 FROM account_handover h WHERE h.user_id = u.id) AS handover_open,
                   d.public_id AS department_public_id, d.name AS department_name
            """;
    private static final String FROM = " FROM app_user u LEFT JOIN department d ON d.department_id = u.department_id ";
    private final NamedParameterJdbcTemplate jdbc;

    public UserListRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Page<UserAccountResponse> list(UserListQuery query) {
        var parameters = new MapSqlParameterSource();
        var clauses = new ArrayList<String>();
        if (!query.q().isEmpty()) {
            clauses.add(
                    "(lower(coalesce(u.full_name,'')) LIKE :pattern ESCAPE '\\' OR lower(u.email) LIKE :pattern ESCAPE '\\')");
            parameters.addValue("pattern", query.pattern());
        }
        if (query.role() == Role.EMPLOYEE) {
            clauses.add("NOT EXISTS (SELECT 1 FROM user_role r WHERE r.user_id = u.id)");
        } else if (query.role() != null) {
            clauses.add("EXISTS (SELECT 1 FROM user_role r WHERE r.user_id = u.id AND r.role = :role)");
            parameters.addValue("role", query.role().name());
        }
        if (query.status() != null) {
            clauses.add("u.status = :status");
            parameters.addValue("status", query.status().name());
        }
        if (query.departmentId() != null) {
            clauses.add("d.public_id = :departmentId");
            parameters.addValue("departmentId", query.departmentId());
        }
        String where = clauses.isEmpty() ? "" : " WHERE " + String.join(" AND ", clauses);
        long count = jdbc.queryForObject("SELECT count(*)" + FROM + where, parameters, Long.class);
        String column =
                switch (query.sortField()) {
                    case "email" -> "lower(u.email)";
                    case "lastSignInAt" -> "u.last_sign_in_at";
                    default -> "lower(coalesce(u.full_name,''))";
                };
        String direction = query.descending() ? " DESC NULLS LAST" : " ASC NULLS FIRST";
        parameters.addValue("limit", query.size()).addValue("offset", (long) query.page() * query.size());
        List<UserAccountResponse> rows = jdbc.query(
                ACCOUNT_COLUMNS + FROM + where + " ORDER BY " + column + direction
                        + ", u.id ASC LIMIT :limit OFFSET :offset",
                parameters,
                (rs, row) -> readAccount(rs));
        Map<UUID, EnumSet<Role>> roles = new HashMap<>();
        if (!rows.isEmpty()) {
            jdbc.query(
                    "SELECT user_id, role FROM user_role WHERE user_id IN (:ids)",
                    new MapSqlParameterSource(
                            "ids", rows.stream().map(UserAccountResponse::id).toList()),
                    (org.springframework.jdbc.core.RowCallbackHandler) rs -> roles.computeIfAbsent(
                                    rs.getObject("user_id", UUID.class), id -> EnumSet.of(Role.EMPLOYEE))
                            .add(Role.valueOf(rs.getString("role"))));
        }
        List<UserAccountResponse> content = rows.stream()
                .map(row -> new UserAccountResponse(
                        row.id(),
                        row.fullName(),
                        row.email(),
                        List.copyOf(roles.getOrDefault(row.id(), EnumSet.of(Role.EMPLOYEE))),
                        row.department(),
                        row.status(),
                        row.lastSignInAt(),
                        row.source(),
                        row.deactivationReason(),
                        row.departmentConflict(),
                        row.handoverOpen()))
                .toList();
        return new PageImpl<>(content, PageRequest.of(query.page(), query.size()), count);
    }

    public List<DepartmentRefResponse> departments() {
        return jdbc.query(
                "SELECT public_id, name FROM department WHERE status = 'ACTIVE' ORDER BY lower(name), department_id",
                Map.of(),
                (rs, row) -> new DepartmentRefResponse(rs.getObject("public_id", UUID.class), rs.getString("name")));
    }

    @Transactional(readOnly = true)
    public Map<UUID, String> namesByPublicIds(Set<UUID> publicIds) {
        if (publicIds == null || publicIds.isEmpty()) {
            return Map.of();
        }
        List<UUID> ids = publicIds.stream().filter(Objects::nonNull).toList();
        if (ids.isEmpty()) {
            return Map.of();
        }
        Map<UUID, String> names = new LinkedHashMap<>();
        jdbc.query(
                "SELECT public_id, name FROM department WHERE public_id IN (:ids)",
                new MapSqlParameterSource("ids", ids),
                (RowCallbackHandler) rs -> {
                    UUID id = rs.getObject("public_id", UUID.class);
                    String name = rs.getString("name");
                    if (id != null && name != null) {
                        names.put(id, name);
                    }
                });
        return Map.copyOf(names);
    }

    public UserAccountResponse findById(UUID id) {
        UserAccountResponse row = jdbc.queryForObject(
                ACCOUNT_COLUMNS + FROM + " WHERE u.id = :id", Map.of("id", id), (rs, index) -> readAccount(rs));
        EnumSet<Role> roles = EnumSet.of(Role.EMPLOYEE);
        roles.addAll(jdbc.query(
                "SELECT role FROM user_role WHERE user_id = :id",
                Map.of("id", id),
                (rs, index) -> Role.valueOf(rs.getString("role"))));
        return new UserAccountResponse(
                row.id(),
                row.fullName(),
                row.email(),
                List.copyOf(roles),
                row.department(),
                row.status(),
                row.lastSignInAt(),
                row.source(),
                row.deactivationReason(),
                row.departmentConflict(),
                row.handoverOpen());
    }

    static UserAccountResponse readAccount(ResultSet rs) throws SQLException {
        String name = rs.getString("full_name");
        UUID departmentId = rs.getObject("department_public_id", UUID.class);
        Timestamp lastSignIn = rs.getTimestamp("last_sign_in_at");
        String reason = rs.getString("deactivation_reason");
        return new UserAccountResponse(
                rs.getObject("id", UUID.class),
                name == null || name.isBlank() ? null : name,
                rs.getString("email"),
                List.of(Role.EMPLOYEE),
                departmentId == null ? null : new DepartmentRefResponse(departmentId, rs.getString("department_name")),
                AccountStatus.valueOf(rs.getString("status")),
                lastSignIn == null ? null : lastSignIn.toInstant(),
                AccountSource.valueOf(rs.getString("source")),
                reason == null ? null : DeactivationReason.valueOf(reason),
                rs.getBoolean("department_conflict"),
                rs.getBoolean("handover_open"));
    }
}
