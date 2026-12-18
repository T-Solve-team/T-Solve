package vn.tsolve.identity;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import vn.tsolve.identity.dto.ActiveJiraProject;
import vn.tsolve.identity.service.ActiveJiraProjects;
import vn.tsolve.identity.signin.port.TenantScope;

@SpringBootTest(
        properties = {
            "TSOLVE_LOGIN_ORIGIN=http://127.0.0.1:9",
            "TSOLVE_ADMIN_ORIGIN=http://admin.localhost:8081",
            "TSOLVE_SIGNING_KEY=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
            "GOOGLE_CLIENT_ID=test-client-id",
            "GOOGLE_CLIENT_SECRET=test-secret",
            "PLATFORM_OPERATOR_EMAILS=ops@example.test",
            "CORS_ALLOWED_ORIGINS=http://localhost:5173",
            "server.port=0",
            "DB_HOST=unused",
            "DB_PORT=0",
            "DB_NAME=unused",
            "DB_USER=unused",
            "DB_PASSWORD=unused"
        })
@AutoConfigureMockMvc
@Import(TwoTenantDatabases.class)
class ActiveJiraProjectsIT {
    private static final String DEPARTMENT = "Active Jira Projects IT";
    private static final String ACME_KEY = "AJPACTIVE";
    private static final String REMOVED_KEY = "AJPOLD";
    private static final String BETA_KEY = "AJPBETA";

    @Autowired
    private ActiveJiraProjects projects;

    @Autowired
    private TenantScope scope;

    @Test
    void readsOnlyActiveProjectsOfBoundWorkspace_AC_013_3() {
        JdbcTemplate acme = TwoTenantDatabases.tenantA();
        JdbcTemplate beta = TwoTenantDatabases.tenantB();
        acme.update("INSERT INTO department(name) VALUES (?)", DEPARTMENT);
        beta.update("INSERT INTO department(name) VALUES (?)", DEPARTMENT);
        UUID active = insertProject(acme, ACME_KEY, "ACTIVE");
        insertProject(acme, REMOVED_KEY, "REMOVED");
        UUID other = insertProject(beta, BETA_KEY, "ACTIVE");

        assertThat(scope.runIn(TwoTenantDatabases.ACME, projects::listActiveProjects))
                .contains(new ActiveJiraProject(active, null, ACME_KEY, DEPARTMENT))
                .extracting(ActiveJiraProject::jiraProjectKey)
                .doesNotContain(REMOVED_KEY, BETA_KEY);
        assertThat(scope.runIn(TwoTenantDatabases.BETA, projects::listActiveProjects))
                .contains(new ActiveJiraProject(other, null, BETA_KEY, DEPARTMENT))
                .extracting(ActiveJiraProject::jiraProjectKey)
                .doesNotContain(ACME_KEY, REMOVED_KEY);
    }

    @AfterEach
    void deleteFixtures() {
        deleteFixtures(TwoTenantDatabases.tenantA());
        deleteFixtures(TwoTenantDatabases.tenantB());
    }

    private static UUID insertProject(JdbcTemplate db, String key, String status) {
        return db.queryForObject("""
                INSERT INTO project(department_id, jira_project_key, status)
                SELECT department_id, ?, ? FROM department WHERE name = ?
                RETURNING public_id
                """, UUID.class, key, status, DEPARTMENT);
    }

    private static void deleteFixtures(JdbcTemplate db) {
        db.update("DELETE FROM project WHERE jira_project_key IN (?, ?, ?)", ACME_KEY, REMOVED_KEY, BETA_KEY);
        db.update("DELETE FROM department WHERE name = ?", DEPARTMENT);
    }
}
