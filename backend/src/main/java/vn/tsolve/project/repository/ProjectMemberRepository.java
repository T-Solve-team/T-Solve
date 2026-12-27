package vn.tsolve.project.repository;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import vn.tsolve.project.dto.OwnProject;
import vn.tsolve.project.dto.ProjectMemberResponse;
import vn.tsolve.project.entity.ProjectStatus;

@Repository
public class ProjectMemberRepository {

    private final NamedParameterJdbcTemplate jdbc;

    public ProjectMemberRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record ProjectHeader(UUID id, String jiraProjectKey, ProjectStatus status) {}

    public Optional<ProjectHeader> findProject(UUID projectId) {
        return jdbc
                .query(
                        """
                        SELECT p.public_id, p.jira_project_key, p.status
                        FROM project p
                        WHERE p.public_id = :project
                        """,
                        Map.of("project", projectId),
                        (rs, row) -> new ProjectHeader(
                                rs.getObject("public_id", UUID.class),
                                rs.getString("jira_project_key"),
                                ProjectStatus.valueOf(rs.getString("status"))))
                .stream()
                .findFirst();
    }

    /** Active Projects the account has a membership of; the caller checks the role. */
    public List<OwnProject> activeProjectsOf(UUID accountId) {
        return jdbc.query(
                """
                SELECT p.public_id, p.jira_project_key
                FROM project_membership m JOIN project p ON p.public_id = m.project_id
                WHERE m.user_id = :account AND p.status = 'ACTIVE'
                ORDER BY p.jira_project_key
                """,
                Map.of("account", accountId),
                (rs, row) -> new OwnProject(rs.getObject("public_id", UUID.class), rs.getString("jira_project_key")));
    }

    public List<ProjectMemberResponse> members(UUID projectId) {
        return jdbc.query(
                """
                SELECT u.id, u.full_name, u.email, m.role_in_project, m.date_added
                FROM project_membership m JOIN app_user u ON u.id = m.user_id
                WHERE m.project_id = :project
                ORDER BY m.role_in_project <> 'PROJECT_MANAGER', lower(u.full_name) NULLS LAST, u.email
                """,
                Map.of("project", projectId),
                (rs, row) -> new ProjectMemberResponse(
                        rs.getObject("id", UUID.class),
                        rs.getString("full_name"),
                        rs.getString("email"),
                        ProjectMemberResponse.Role.valueOf(rs.getString("role_in_project")),
                        rs.getObject("date_added", OffsetDateTime.class).toInstant()));
    }
}
