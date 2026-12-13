package vn.tsolve.identity.repository;

import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import vn.tsolve.identity.dto.ActiveJiraProject;
import vn.tsolve.identity.service.ActiveJiraProjects;

@Repository
public class ActiveJiraProjectsRepository implements ActiveJiraProjects {
    private final NamedParameterJdbcTemplate jdbc;

    public ActiveJiraProjectsRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<ActiveJiraProject> listActiveProjects() {
        return jdbc.query(
                """
                SELECT p.public_id, p.jira_project_key, d.name AS department_name
                FROM project p
                LEFT JOIN department d ON d.department_id = p.department_id
                WHERE p.status = 'ACTIVE'
                ORDER BY p.jira_project_key
                """,
                (rs, row) -> new ActiveJiraProject(
                        rs.getObject("public_id", UUID.class),
                        null,
                        rs.getString("jira_project_key"),
                        rs.getString("department_name")));
    }
}
