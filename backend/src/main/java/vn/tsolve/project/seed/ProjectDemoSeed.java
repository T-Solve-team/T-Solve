package vn.tsolve.project.seed;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Locale;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import vn.tsolve.platform.dto.SeedWorkspace;
import vn.tsolve.platform.service.DemoSeedContributor;

/** Demo Projects with their Project Manager and Ticket Resolvers (platform AC-012.7, KAN-46). Runs after the Accounts. */
@Component
@Profile("seed")
public class ProjectDemoSeed implements DemoSeedContributor {
    private final JdbcClient jdbc;
    private final ObjectMapper json;

    public ProjectDemoSeed(JdbcClient jdbc, ObjectMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    record Data(List<DemoProject> projects) {}

    record DemoProject(String jiraProjectKey, String department, String projectManager, List<String> resolvers) {}

    @Override
    public int order() {
        return 30;
    }

    @Override
    @Transactional
    public void seed(SeedWorkspace workspace) {
        for (DemoProject project :
                json.convertValue(workspace.data(), Data.class).projects()) {
            jdbc.sql("""
                INSERT INTO project (department_id, jira_project_key, status)
                SELECT department_id, :key, 'ACTIVE' FROM department WHERE name = :department
                ON CONFLICT (jira_project_key) DO NOTHING
                """)
                    .param("key", project.jiraProjectKey())
                    .param("department", project.department())
                    .update();
            member(project.jiraProjectKey(), project.projectManager(), "PROJECT_MANAGER");
            project.resolvers().forEach(email -> member(project.jiraProjectKey(), email, "MEMBER"));
        }
    }

    private void member(String key, String email, String role) {
        jdbc.sql("""
            INSERT INTO project_membership (user_id, project_id, role_in_project)
            SELECT u.id, p.public_id, :role FROM app_user u CROSS JOIN project p
            WHERE u.email = :email AND p.jira_project_key = :key
            ON CONFLICT (user_id, project_id) DO NOTHING
            """)
                .param("role", role)
                .param("email", email.toLowerCase(Locale.ROOT))
                .param("key", key)
                .update();
    }
}
