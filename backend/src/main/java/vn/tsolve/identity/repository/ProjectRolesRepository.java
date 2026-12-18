package vn.tsolve.identity.repository;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import vn.tsolve.common.session.dto.ProjectRole;

@Repository
@Transactional(readOnly = true)
public class ProjectRolesRepository {
    // Membership references the Project's public ID and stores one effective role per Account and Project.
    private static final String ACTIVE_ROLE = """
            FROM project_membership m
            JOIN app_user u ON u.id = m.user_id
            WHERE m.project_id = :projectId AND m.role_in_project = :role AND u.status = 'ACTIVE'
            """;

    private final NamedParameterJdbcTemplate jdbc;

    public ProjectRolesRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Set<UUID> findAccounts(UUID projectId, ProjectRole role) {
        return Set.copyOf(jdbc.queryForList(
                "SELECT m.user_id " + ACTIVE_ROLE, Map.of("projectId", projectId, "role", role.name()), UUID.class));
    }

    public boolean hasRole(UUID accountId, UUID projectId, ProjectRole role) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 " + ACTIVE_ROLE + " AND m.user_id = :accountId)",
                Map.of("projectId", projectId, "role", role.name(), "accountId", accountId),
                Boolean.class));
    }
}
