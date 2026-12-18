package vn.tsolve.identity;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import vn.tsolve.identity.service.ProjectCategoryDepartments;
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
@ExtendWith(OutputCaptureExtension.class)
class ProjectCategoryDepartmentsIT {
    private static final String SHARED_CATEGORY = "task47-shared";
    private static final String BETA_ONLY_CATEGORY = "task47-beta";
    private static final UUID ACME = TwoTenantDatabases.ACME;
    private static final UUID BETA = TwoTenantDatabases.BETA;

    private final UUID acmeDepartment = UUID.randomUUID();
    private final UUID betaDepartment = UUID.randomUUID();

    @Autowired
    private ProjectCategoryDepartments departments;

    @Autowired
    private TenantScope scope;

    @BeforeEach
    void seed() {
        JdbcTemplate acme = TwoTenantDatabases.tenantA();
        JdbcTemplate beta = TwoTenantDatabases.tenantB();
        insertDepartment(acme, acmeDepartment);
        insertDepartment(beta, betaDepartment);
        mapCategory(acme, SHARED_CATEGORY, acmeDepartment);
        mapCategory(beta, SHARED_CATEGORY, betaDepartment);
        mapCategory(beta, BETA_ONLY_CATEGORY, betaDepartment);
    }

    @AfterEach
    void cleanUp() {
        deleteFixtures(TwoTenantDatabases.tenantA(), acmeDepartment);
        deleteFixtures(TwoTenantDatabases.tenantB(), betaDepartment);
    }

    @Test
    void findsOnlyBoundActiveDepartment_AC_015_4() {
        assertThat(departmentIn(ACME, SHARED_CATEGORY)).contains(acmeDepartment);
        assertThat(departmentIn(BETA, SHARED_CATEGORY)).contains(betaDepartment);
        assertThat(departmentIn(ACME, BETA_ONLY_CATEGORY)).isEmpty();
        assertThat(departmentIn(BETA, BETA_ONLY_CATEGORY)).contains(betaDepartment);
        assertThat(departmentIn(ACME, null)).isEmpty();

        TwoTenantDatabases.tenantA()
                .update("UPDATE department SET status = 'DEACTIVATED' WHERE public_id = ?", acmeDepartment);

        assertThat(departmentIn(ACME, SHARED_CATEGORY)).isEmpty();
        assertThat(departmentIn(BETA, SHARED_CATEGORY)).contains(betaDepartment);
    }

    @Test
    void readsWithoutWritesAuditOrIdLogs_AC_015_6(CapturedOutput output) {
        JdbcTemplate acme = TwoTenantDatabases.tenantA();
        JdbcTemplate beta = TwoTenantDatabases.tenantB();
        var acmeBefore = snapshot(acme);
        var betaBefore = snapshot(beta);
        int outStart = output.getOut().length();
        int errStart = output.getErr().length();

        assertThat(departmentIn(ACME, SHARED_CATEGORY)).contains(acmeDepartment);
        assertThat(departmentIn(ACME, BETA_ONLY_CATEGORY)).isEmpty();

        assertThat(output.getOut().substring(outStart) + output.getErr().substring(errStart))
                .doesNotContain(acmeDepartment.toString(), betaDepartment.toString());
        assertThat(snapshot(acme)).isEqualTo(acmeBefore);
        assertThat(snapshot(beta)).isEqualTo(betaBefore);
    }

    private Optional<UUID> departmentIn(UUID workspaceId, String categoryId) {
        return scope.runIn(workspaceId, () -> departments.departmentOf(categoryId));
    }

    private static void insertDepartment(JdbcTemplate db, UUID publicId) {
        db.update(
                "INSERT INTO department(public_id, name, status) VALUES (?, ?, 'ACTIVE')",
                publicId,
                "Category lookup fixture " + publicId);
    }

    private static void mapCategory(JdbcTemplate db, String categoryId, UUID publicId) {
        db.update("""
                INSERT INTO jira_category_mapping(jira_id, jira_name, department_id)
                SELECT ?, ?, department_id FROM department WHERE public_id = ?
                """, categoryId, categoryId, publicId);
    }

    private static void deleteFixtures(JdbcTemplate db, UUID publicId) {
        db.update("DELETE FROM jira_category_mapping WHERE jira_id IN (?, ?)", SHARED_CATEGORY, BETA_ONLY_CATEGORY);
        db.update("DELETE FROM department WHERE public_id = ?", publicId);
    }

    private static List<List<String>> snapshot(JdbcTemplate db) {
        return List.of(
                        "department",
                        "jira_category_mapping",
                        "jira_group_mapping",
                        "jira_role_mapping",
                        "audit_log_entry")
                .stream()
                .map(table -> db.queryForList("SELECT to_jsonb(t)::text FROM " + table + " t ORDER BY 1", String.class))
                .toList();
    }
}
