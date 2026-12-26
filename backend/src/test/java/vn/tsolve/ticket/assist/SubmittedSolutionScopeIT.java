package vn.tsolve.ticket.assist;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import vn.tsolve.identity.TwoTenantDatabases;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.ticket.dto.SolutionFormSubmission;
import vn.tsolve.ticket.dto.SolutionSections;
import vn.tsolve.ticket.entity.SolutionScope;
import vn.tsolve.ticket.service.SolutionFormTicketService;

/**
 * AC-011.3 and AC-011.7: the scope a Solution Form submission carries, as the database stores it. Same properties as
 * SolutionFormTicketIT, so the Spring context is shared.
 */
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
class SubmittedSolutionScopeIT {

    private static final UUID DEPARTMENT = new UUID(537, 101);
    private static final UUID PROJECT = new UUID(537, 301);
    private static final UUID WRITER = new UUID(537, 401);
    private static final String ISSUE = "FORMSCOPE-1";

    @Autowired
    private SolutionFormTicketService tickets;

    @Autowired
    private TenantScope scope;

    private final JdbcTemplate db = TwoTenantDatabases.tenantA();

    @BeforeEach
    void seed() {
        clean();
        db.update("INSERT INTO department(public_id,name,status) VALUES (?,'Form scope IT','ACTIVE')", DEPARTMENT);
        db.update(
                "INSERT INTO project(public_id,department_id,jira_project_key,status,review_range) SELECT"
                        + " ?,department_id,'FORMSCOPE','ACTIVE',3 FROM department WHERE public_id = ?",
                PROJECT,
                DEPARTMENT);
        db.update(
                "INSERT INTO app_user(id,email,full_name,status,created_at) VALUES (?,?,'Ngo Bao','ACTIVE',now())",
                WRITER,
                WRITER + "@form-scope-fixture.test");
    }

    @AfterEach
    void clean() {
        db.update("DELETE FROM ticket WHERE project_id = ?", PROJECT);
        db.update("DELETE FROM app_user WHERE id = ?", WRITER);
        db.update("DELETE FROM project WHERE public_id = ?", PROJECT);
        db.update("DELETE FROM department WHERE public_id = ?", DEPARTMENT);
    }

    @ParameterizedTest
    @EnumSource(names = {"PROJECT", "DEPARTMENT"})
    void storesTheScopeTheSubmissionCarries_AC_011_3_BUG_495(SolutionScope carried) {
        scope.runIn(TwoTenantDatabases.ACME, () -> tickets.submit(submission(carried)));

        assertThat(storedScope()).isEqualTo(carried.name());
    }

    @ParameterizedTest
    @CsvSource({
        // stored at the first submission, carried by the resubmission, expected
        "DEPARTMENT, PROJECT, PROJECT",
        "DEPARTMENT, DEPARTMENT, DEPARTMENT",
        "PROJECT, DEPARTMENT, PROJECT",
        "PROJECT, PROJECT, PROJECT"
    })
    void aResubmissionOnlyNarrowsTheScope_AC_011_7_W2_BUG_495(
            SolutionScope stored, SolutionScope carried, SolutionScope expected) {
        scope.runIn(TwoTenantDatabases.ACME, () -> tickets.submit(submission(stored)));
        db.update("UPDATE ticket SET status = 'CHANGES_REQUESTED' WHERE source_ticket_id = ?", ISSUE);

        scope.runIn(TwoTenantDatabases.ACME, () -> tickets.resubmit(submission(carried)));

        assertThat(storedScope()).isEqualTo(expected.name());
        assertThat(db.queryForObject("SELECT status FROM ticket WHERE source_ticket_id = ?", String.class, ISSUE))
                .isEqualTo("PENDING_REVIEW");
    }

    private String storedScope() {
        return db.queryForObject("SELECT solution_scope FROM ticket WHERE source_ticket_id = ?", String.class, ISSUE);
    }

    private static SolutionFormSubmission submission(SolutionScope solutionScope) {
        return new SolutionFormSubmission(
                PROJECT,
                ISSUE,
                "VPN drops after sleep",
                WRITER,
                "Ngo Bao",
                "bao@example.test",
                new SolutionSections("Drops hourly", "Old client", "Update to 5.2", "", "Windows laptops"),
                solutionScope);
    }
}
