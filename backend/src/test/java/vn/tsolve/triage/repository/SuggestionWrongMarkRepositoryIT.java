package vn.tsolve.triage.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import vn.tsolve.common.exception.CodedException;
import vn.tsolve.identity.TwoTenantDatabases;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.review.service.SuggestionWrongMarks;
import vn.tsolve.triage.dto.WrongMarkRequest;
import vn.tsolve.triage.service.WrongMarkService;
import vn.tsolve.triage.service.impl.SuggestionWrongMarksImpl;

/** What only PostgreSQL shows for wrong marks: the rows, the unique key, the checks and the port triage provides. */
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
class SuggestionWrongMarkRepositoryIT {
    private static final UUID DEPARTMENT = new UUID(540, 101);
    private static final UUID PROJECT = new UUID(540, 201);
    private static final UUID RESOLVER = new UUID(540, 1);
    private static final UUID OTHER_RESOLVER = new UUID(540, 2);
    private static final UUID MANAGER = new UUID(540, 3);
    private static final UUID TICKET_A = new UUID(540, 901);
    private static final UUID TICKET_B = new UUID(540, 902);
    private static final UUID TICKET_A_INTERNAL_ID = new UUID(540, 903);
    private static final String KEY = "WMSUP-1";

    @Autowired
    private SuggestionWrongMarkRepository repository;

    @Autowired
    private WrongMarkService service;

    @Autowired
    private SuggestionWrongMarks port;

    @Autowired
    private TenantScope scope;

    @BeforeEach
    void seed() {
        JdbcTemplate db = TwoTenantDatabases.tenantA();
        db.update("DELETE FROM suggestion_wrong_mark WHERE jira_issue_key LIKE 'WMSUP-%'");
        db.update("DELETE FROM suggestion_result WHERE jira_issue_key LIKE 'WMSUP-%'");
        db.update("DELETE FROM ticket WHERE ticket_id = ?", TICKET_A_INTERNAL_ID);
        db.update("DELETE FROM project_membership WHERE project_id = ?", PROJECT);
        db.update("DELETE FROM project WHERE public_id = ?", PROJECT);
        db.update("DELETE FROM user_role WHERE user_id IN (?,?,?)", RESOLVER, OTHER_RESOLVER, MANAGER);
        db.update("DELETE FROM app_user WHERE email LIKE '%@wm-fixture.test'");
        db.update("DELETE FROM department WHERE public_id = ?", DEPARTMENT);

        db.update("INSERT INTO department(public_id,name,status) VALUES (?,'WM IT','ACTIVE')", DEPARTMENT);
        db.update(
                "INSERT INTO project(public_id,department_id,jira_project_key,status) SELECT ?,department_id,'WMSUP',"
                        + "'ACTIVE' FROM department WHERE public_id = ?",
                PROJECT,
                DEPARTMENT);
        for (UUID account : List.of(RESOLVER, OTHER_RESOLVER, MANAGER)) {
            db.update(
                    "INSERT INTO app_user(id,email,status,created_at) VALUES (?,?,'ACTIVE',now())",
                    account,
                    account + "@wm-fixture.test");
        }
        membership(db, RESOLVER, "MEMBER");
        membership(db, OTHER_RESOLVER, "MEMBER");
        membership(db, MANAGER, "PROJECT_MANAGER");
        db.update("""
                INSERT INTO ticket (ticket_id, public_id, source_ticket_id, project_id, source, status, title,
                    symptoms, root_cause, resolution_steps, scope)
                VALUES (?, ?, 'WMSUP-901', ?, 'CSV', 'PUBLISHED', 'VPN issue', 'Symptoms', 'Cause', 'Steps', 'Scope')
                """, TICKET_A_INTERNAL_ID, TICKET_A, PROJECT);
        db.update(
                "INSERT INTO suggestion_result (project_id, jira_issue_key, sources_used, suggested_solution) VALUES (?,"
                        + " ?, ?::jsonb, 'Restart the VPN client.')",
                PROJECT,
                KEY,
                """
                [{"type": "TICKET", "id": "%s", "similarity": 0.91},
                 {"type": "WIKI", "id": "a01", "title": "VPN guide", "similarity": 0.8},
                 {"type": "TICKET", "id": "%s", "similarity": 0.83}]
                """.formatted(TICKET_A, TICKET_B));
    }

    @Test
    void storesOneRowPerTicketSourceForAResolverOfTheProject_AC_008_1_E16() {
        acme(() -> {
            service.mark(RESOLVER.toString(), KEY, new WrongMarkRequest("OTHER", "Already restarted."));
            return null;
        });

        List<String> rows = TwoTenantDatabases.tenantA()
                .queryForList(
                        "SELECT ticket_id || ':' || reason || ':' || reason_text FROM suggestion_wrong_mark"
                                + " WHERE jira_issue_key = ? AND marked_by = ? ORDER BY ticket_id",
                        String.class,
                        KEY,
                        RESOLVER);
        assertThat(rows)
                .containsExactly(TICKET_A + ":OTHER:Already restarted.", TICKET_B + ":OTHER:Already restarted.");
    }

    @Test
    void refusesASecondMarkAndAProjectManagerWithoutStoringAnything_AC_008_4_AC_008_6_E13() {
        acme(() -> {
            service.mark(RESOLVER.toString(), KEY, new WrongMarkRequest("INCORRECT", null));
            return null;
        });

        assertThatThrownBy(() -> acme(() -> {
                    service.mark(RESOLVER.toString(), KEY, new WrongMarkRequest("OUTDATED", null));
                    return null;
                }))
                .isInstanceOf(CodedException.class)
                .hasMessage("MSG06");
        assertThatThrownBy(() -> acme(() -> {
                    service.mark(MANAGER.toString(), KEY, new WrongMarkRequest("INCORRECT", null));
                    return null;
                }))
                .isInstanceOf(CodedException.class)
                .hasMessage("MSG08");
        assertThat(TwoTenantDatabases.tenantA()
                        .queryForObject(
                                "SELECT count(*) FROM suggestion_wrong_mark WHERE jira_issue_key = ?",
                                Integer.class,
                                KEY))
                .isEqualTo(2);
    }

    @Test
    void theUniqueKeyAndTheReasonChecksHoldInTheDatabase_AC_008_4_E14() {
        Instant at = Instant.parse("2026-12-09T10:00:00Z");
        acme(() -> {
            repository.insert(KEY, TICKET_A, RESOLVER, "INCORRECT", null, at);
            return null;
        });

        assertThatThrownBy(() -> acme(() -> {
                    repository.insert(KEY, TICKET_A, RESOLVER, "INCORRECT", null, at);
                    return null;
                }))
                .isInstanceOf(DuplicateKeyException.class);
        assertThatThrownBy(() -> acme(() -> {
                    repository.insert(KEY, TICKET_B, RESOLVER, "OTHER", null, at);
                    return null;
                }))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void theOnlyInjectedPortIsTriagesAndAnswersDistinctResolversSince_AC_008_3() {
        assertThat(port).isInstanceOf(SuggestionWrongMarksImpl.class);

        Instant before = Instant.parse("2026-12-01T00:00:00Z");
        Instant after = Instant.parse("2026-12-05T00:00:00Z");
        acme(() -> {
            repository.insert(KEY, TICKET_A, RESOLVER, "INCORRECT", null, before);
            repository.insert("WMSUP-2", TICKET_A, OTHER_RESOLVER, "OUTDATED", null, after);
            repository.insert("WMSUP-3", TICKET_A, OTHER_RESOLVER, "OUTDATED", null, after);
            return null;
        });

        assertThat(acme(() -> port.distinctResolvers(TICKET_A, before)))
                .containsExactlyInAnyOrder(RESOLVER, OTHER_RESOLVER);
        assertThat(acme(() -> port.distinctResolvers(TICKET_A, after))).containsExactly(OTHER_RESOLVER);
        assertThat(acme(() -> port.distinctResolvers(TICKET_B, before))).isEmpty();
    }

    @Test
    void countsMarksByTheTicketsInternalIdAsReviewPassesIt_AC_008_3_BUG_437() {
        Instant before = Instant.parse("2026-12-01T00:00:00Z");
        Instant markedAt = Instant.parse("2026-12-05T00:00:00Z");
        acme(() -> {
            repository.insert(KEY, TICKET_A, RESOLVER, "INCORRECT", null, markedAt);
            return null;
        });

        assertThat(acme(() -> port.distinctResolvers(TICKET_A_INTERNAL_ID, before)))
                .containsExactly(RESOLVER);
    }

    private <T> T acme(Supplier<T> work) {
        return scope.runIn(TwoTenantDatabases.ACME, work);
    }

    private static void membership(JdbcTemplate db, UUID account, String role) {
        db.update(
                "INSERT INTO project_membership(user_id,project_id,role_in_project) VALUES (?,?,?)",
                account,
                PROJECT,
                role);
    }
}
