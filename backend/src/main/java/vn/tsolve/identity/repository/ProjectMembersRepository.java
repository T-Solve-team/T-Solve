package vn.tsolve.identity.repository;

import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import vn.tsolve.common.session.dto.ProjectRole;
import vn.tsolve.identity.dto.ProjectMemberCandidate;

/** Reads and writes {@code project_membership} for the members chosen in T-Solve (STORY-017). */
@Repository
public class ProjectMembersRepository {
    // A Resolver receives Jira Issues, so it needs a linked Jira account (AC-017.2).
    private static final String CANDIDATE = """
        u.status = 'ACTIVE'
        AND NOT EXISTS (SELECT 1 FROM project_membership m WHERE m.user_id = u.id AND m.project_id = :project)
        AND (:role <> 'MEMBER' OR EXISTS (SELECT 1 FROM jira_account_links l WHERE l.account_id = u.id))
        """;

    private final NamedParameterJdbcTemplate jdbc;

    public ProjectMembersRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public boolean hasRoleMapping() {
        return Boolean.TRUE.equals(
                jdbc.queryForObject("SELECT EXISTS (SELECT 1 FROM jira_role_mapping)", Map.of(), Boolean.class));
    }

    /** {@code q} is trimmed; it is matched literally, ignoring case, in the full name or email. */
    public List<ProjectMemberCandidate> candidates(UUID projectId, ProjectRole role, String q, int limit) {
        String pattern = "%"
                + q.toLowerCase(Locale.ROOT)
                        .replace("\\", "\\\\")
                        .replace("%", "\\%")
                        .replace("_", "\\_") + "%";
        return jdbc.query(
                "SELECT u.id, u.full_name, u.email FROM app_user u WHERE " + CANDIDATE + """
                    AND (lower(coalesce(u.full_name, '')) LIKE :pattern ESCAPE '\\'
                         OR lower(u.email) LIKE :pattern ESCAPE '\\')
                    ORDER BY lower(u.full_name) NULLS LAST, u.email
                    LIMIT :limit
                    """,
                Map.of("project", projectId, "role", role.name(), "pattern", pattern, "limit", limit),
                (rs, row) -> new ProjectMemberCandidate(
                        rs.getObject("id", UUID.class), rs.getString("full_name"), rs.getString("email")));
    }

    /** How many of the Accounts are candidates for the role in the Project. */
    public int countCandidates(UUID projectId, ProjectRole role, Collection<UUID> accountIds) {
        return jdbc.queryForObject(
                "SELECT count(*) FROM app_user u WHERE u.id IN (:accounts) AND " + CANDIDATE,
                Map.of("project", projectId, "role", role.name(), "accounts", accountIds),
                Integer.class);
    }

    public Optional<ProjectRole> roleOf(UUID projectId, UUID accountId) {
        return jdbc
                .query(
                        """
                        SELECT role_in_project FROM project_membership
                        WHERE project_id = :project AND user_id = :account FOR UPDATE
                        """,
                        Map.of("project", projectId, "account", accountId),
                        (rs, row) -> ProjectRole.valueOf(rs.getString("role_in_project")))
                .stream()
                .findFirst();
    }

    public boolean isOnlyActiveManager(UUID projectId, UUID accountId) {
        return List.of(accountId).equals(jdbc.queryForList("""
            SELECT m.user_id FROM project_membership m JOIN app_user u ON u.id = m.user_id
            WHERE m.project_id = :project AND m.role_in_project = 'PROJECT_MANAGER' AND u.status = 'ACTIVE'
            """, Map.of("project", projectId), UUID.class));
    }

    public void insert(UUID projectId, ProjectRole role, Collection<UUID> accountIds) {
        jdbc.batchUpdate(
                """
                INSERT INTO project_membership(user_id, project_id, role_in_project) VALUES (:account, :project, :role)
                """,
                accountIds.stream()
                        .map(account -> new MapSqlParameterSource("account", account)
                                .addValue("project", projectId)
                                .addValue("role", role.name()))
                        .toArray(MapSqlParameterSource[]::new));
    }

    public void delete(UUID projectId, UUID accountId) {
        jdbc.update(
                "DELETE FROM project_membership WHERE project_id = :project AND user_id = :account",
                Map.of("project", projectId, "account", accountId));
    }

    /** Gives exactly these Accounts the Roles that follow from their memberships (decision ID4, AC-017.5). */
    public void deriveRoles(Collection<UUID> accountIds) {
        Map<String, Object> params = Map.of("accounts", accountIds);
        jdbc.update("""
            DELETE FROM user_role r WHERE r.role IN ('PROJECT_MANAGER', 'TICKET_RESOLVER')
              AND r.user_id IN (:accounts)
              AND NOT EXISTS (
                SELECT 1 FROM project_membership m WHERE m.user_id = r.user_id
                  AND m.role_in_project = CASE WHEN r.role = 'PROJECT_MANAGER' THEN 'PROJECT_MANAGER' ELSE 'MEMBER' END)
            """, params);
        jdbc.update("""
            INSERT INTO user_role(user_id, role, assigned_at)
            SELECT DISTINCT user_id,
                CASE WHEN role_in_project = 'PROJECT_MANAGER' THEN 'PROJECT_MANAGER' ELSE 'TICKET_RESOLVER' END, now()
            FROM project_membership
            WHERE user_id IN (:accounts)
            ON CONFLICT (user_id, role) DO NOTHING
            """, params);
    }
}
