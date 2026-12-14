package vn.tsolve.ticket.assist;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import vn.tsolve.identity.TwoTenantDatabases;
import vn.tsolve.identity.signin.SignInTestFixtures;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.ticket.dto.TicketReviewView.Feedback;
import vn.tsolve.ticket.entity.SolutionScope;
import vn.tsolve.ticket.entity.TicketStatus;
import vn.tsolve.ticket.repository.TicketRepository;

/** AC-013.2 and T6: Ticket ID taken checks span every version; readers by Ticket ID take the highest version. */
@SpringBootTest
@Import(TwoTenantDatabases.class)
@TestPropertySource(
        properties = {
            "TSOLVE_LOGIN_ORIGIN=" + SignInTestFixtures.LOGIN_ORIGIN,
            "TSOLVE_ADMIN_ORIGIN=" + SignInTestFixtures.ADMIN_ORIGIN,
            "TSOLVE_SIGNING_KEY=" + SignInTestFixtures.KEY,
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
class TicketIdTakenIT {

    private static final UUID PROJECT_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");

    @Autowired
    private TicketRepository tickets;

    @Autowired
    private TenantScope scope;

    @BeforeEach
    @AfterEach
    void clean() {
        JdbcTemplate db = TwoTenantDatabases.tenantA();
        db.update("delete from ticket_decision where ticket_id in"
                + " (select ticket_id from ticket where source_ticket_id like 'ASSIST-%')");
        db.update("update ticket set replaces_ticket_id = null where source_ticket_id like 'ASSIST-%'");
        db.update("delete from ticket where source_ticket_id like 'ASSIST-%'");
        db.update("delete from project where jira_project_key = 'ASST'");
        db.update("delete from department where name = 'Assist IT Dept'");
    }

    @Test
    void countsTicketIdAsTakenAcrossAllVersions_AC_013_2() {
        JdbcTemplate db = TwoTenantDatabases.tenantA();
        UUID v1 = insertTicket(db, "ASSIST-1", "CSV", "UNPUBLISHED", 1, null);
        insertTicket(db, "ASSIST-1", "UPDATE", "DRAFT", 2, v1);
        insertTicket(db, "ASSIST-2", "CSV", "PUBLISHED", 1, null);

        var existing = scope.runIn(
                TwoTenantDatabases.ACME,
                () -> tickets.findExistingTicketIds(List.of("ASSIST-1", "ASSIST-2", "ASSIST-FREE")));

        assertThat(existing).containsExactlyInAnyOrder("ASSIST-1", "ASSIST-2");
    }

    @Test
    void insertSolutionFormTicketRefusesTakenKeyWithMultipleVersions_AC_013_2() {
        JdbcTemplate db = TwoTenantDatabases.tenantA();
        Long deptId = db.queryForObject(
                "insert into department (name, status) values ('Assist IT Dept', 'ACTIVE') returning department_id",
                Long.class);
        UUID projectPublicId = db.queryForObject("""
                insert into project (department_id, jira_project_key, status, review_range)
                values (?, 'ASST', 'ACTIVE', 3)
                returning public_id
                """, UUID.class, deptId);

        UUID v1 = insertTicket(db, "ASSIST-TAKEN", "CSV", "UNPUBLISHED", 1, null);
        insertTicket(db, "ASSIST-TAKEN", "UPDATE", "PUBLISHED", 2, v1);

        var rejected = scope.runIn(
                TwoTenantDatabases.ACME,
                () -> tickets.insertSolutionFormTicket(
                        projectPublicId,
                        "ASSIST-TAKEN",
                        "Duplicate",
                        "Writer",
                        null,
                        null,
                        "Root cause",
                        "Steps",
                        null,
                        null,
                        LocalDate.of(2026, 12, 7)));
        assertThat(rejected).isEmpty();

        var inserted = scope.runIn(
                TwoTenantDatabases.ACME,
                () -> tickets.insertSolutionFormTicket(
                        projectPublicId,
                        "ASSIST-FRESH",
                        "Fresh",
                        "Writer",
                        null,
                        null,
                        "Root cause",
                        "Steps",
                        null,
                        null,
                        LocalDate.of(2026, 12, 7)));
        assertThat(inserted).isPresent();
    }

    @Test
    void findStatusByTicketIdReturnsHighestVersion_AC_013_2() {
        JdbcTemplate db = TwoTenantDatabases.tenantA();
        UUID v1 = insertTicket(db, "ASSIST-VER", "CSV", "UNPUBLISHED", 1, null);
        UUID v2 = insertTicket(db, "ASSIST-VER", "UPDATE", "PENDING_REVIEW", 2, v1);

        assertThat(scope.runIn(TwoTenantDatabases.ACME, () -> tickets.findStatusByTicketId("ASSIST-VER")))
                .contains(TicketStatus.PENDING_REVIEW);

        db.update("update ticket set status = 'UNPUBLISHED' where ticket_id = ?", v2);
        insertTicket(db, "ASSIST-VER", "UPDATE", "PUBLISHED", 3, v2);

        assertThat(scope.runIn(TwoTenantDatabases.ACME, () -> tickets.findStatusByTicketId("ASSIST-VER")))
                .contains(TicketStatus.PUBLISHED);
        assertThat(scope.runIn(TwoTenantDatabases.ACME, () -> tickets.findStatusByTicketId("ASSIST-MISSING")))
                .isEmpty();
    }

    @Test
    void readsTheIssuesTicketAndItsLatestNeedsUpdateAndUnpublishDecisions_AC_009_13() {
        JdbcTemplate db = TwoTenantDatabases.tenantA();
        UUID v1 = insertTicket(db, "ASSIST-FB", "CSV", "UNPUBLISHED", 1, null);
        UUID v2 = insertTicket(db, "ASSIST-FB", "UPDATE", "NEEDS_UPDATE", 2, v1);
        insertTicket(db, "ASSIST-FB", "UPDATE", "DRAFT", 3, v2);
        decide(db, v2, "NEEDS_UPDATE", "Old signal", "2026-12-01T00:00:00Z");
        decide(db, v2, "NEEDS_UPDATE", "Marked wrong by 2 Resolvers in 30 days", "2026-12-02T00:00:00Z");
        decide(db, v2, "STILL_RIGHT", "Newest, another decision", "2026-12-03T00:00:00Z");
        decide(db, v1, "UNPUBLISH", "First withdrawal", "2026-11-01T00:00:00Z");
        decide(db, v1, "UNPUBLISH", null, "2026-11-02T00:00:00Z");
        PageRequest first = PageRequest.of(0, 1);

        var issueTickets =
                scope.runIn(TwoTenantDatabases.ACME, () -> tickets.findIssueTickets(PROJECT_ID, "ASSIST-FB", first));
        var needsUpdate = scope.runIn(TwoTenantDatabases.ACME, () -> tickets.findLatestNeedsUpdate(v2, first));
        var unpublish = scope.runIn(TwoTenantDatabases.ACME, () -> tickets.findLatestUnpublish(v1, first));

        // The Draft v3 is not the issue's ticket (D44, D45); the newest decision of the asked kind wins.
        assertThat(issueTickets).singleElement().satisfies(row -> {
            assertThat(row.getId()).isEqualTo(v2);
            assertThat(row.getStatus()).isEqualTo(TicketStatus.NEEDS_UPDATE);
        });
        assertThat(needsUpdate)
                .singleElement()
                .extracting(Feedback::comment)
                .isEqualTo("Marked wrong by 2 Resolvers in 30 days");
        assertThat(unpublish).singleElement().extracting(Feedback::comment).isNull();
        assertThat(scope.runIn(
                        TwoTenantDatabases.ACME, () -> tickets.findIssueTickets(UUID.randomUUID(), "ASSIST-FB", first)))
                .isEmpty();
        assertThat(scope.runIn(TwoTenantDatabases.ACME, () -> tickets.findLatestUnpublish(v2, first)))
                .isEmpty();
    }

    @Test
    void readsTheIssuesTicketPastADraftNewVersionAndItsPublishedScope_BUG_467_AC_008_10() {
        JdbcTemplate db = TwoTenantDatabases.tenantA();
        UUID v1 = insertTicket(db, "ASSIST-DRAFT", "CSV", "UNPUBLISHED", 1, null);
        insertTicket(db, "ASSIST-DRAFT", "UPDATE", "DRAFT", 2, v1);
        UUID p1 = insertTicket(db, "ASSIST-SCOPE", "CSV", "PUBLISHED", 1, null);
        db.update("update ticket set solution_scope = 'COMPANY' where ticket_id = ?", p1);

        assertThat(scope.runIn(TwoTenantDatabases.ACME, () -> tickets.findStatusByTicketId("ASSIST-DRAFT")))
                .contains(TicketStatus.UNPUBLISHED);
        assertThat(scope.runIn(TwoTenantDatabases.ACME, () -> tickets.findPublishedScopeByTicketId("ASSIST-SCOPE")))
                .contains(SolutionScope.COMPANY);
        assertThat(scope.runIn(TwoTenantDatabases.ACME, () -> tickets.findPublishedScopeByTicketId("ASSIST-DRAFT")))
                .isEmpty();
    }

    private static void decide(JdbcTemplate db, UUID ticketId, String decision, String feedback, String at) {
        db.update(
                "insert into ticket_decision (ticket_id, decision, feedback, decided_at) values (?, ?, ?, ?::timestamptz)",
                ticketId,
                decision,
                feedback,
                at);
    }

    private static UUID insertTicket(
            JdbcTemplate db, String key, String source, String status, int version, UUID replacesId) {
        return db.queryForObject("""
                insert into ticket (source_ticket_id, project_id, source, status, title,
                                    root_cause, resolution_steps, version, replaces_ticket_id)
                values (?, ?, ?, ?, 'Title', 'Root cause', 'Steps', ?, ?)
                returning ticket_id
                """, UUID.class, key, PROJECT_ID, source, status, version, replacesId);
    }
}
