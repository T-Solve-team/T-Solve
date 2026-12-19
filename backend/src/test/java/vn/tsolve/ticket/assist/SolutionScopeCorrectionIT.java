package vn.tsolve.ticket.assist;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import vn.tsolve.identity.TwoTenantDatabases;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.ticket.entity.Ticket;
import vn.tsolve.ticket.repository.TicketRepository;
import vn.tsolve.ticket.service.impl.SolutionScopeCorrection;

/**
 * AC-011.8 to AC-011.10: the stored scopes after a correction run. Jira is a map; an issue it does not name has no
 * security level, so tickets other ITs left in the shared tenant stay as they are. Same properties as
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
class SolutionScopeCorrectionIT {

    private static final UUID PROJECT = new UUID(537, 302);
    private static final Optional<Boolean> LEVEL = Optional.of(true);
    private static final Optional<Boolean> NO_LEVEL = Optional.of(false);
    private static final Optional<Boolean> UNREADABLE = Optional.empty();

    @Autowired
    private TicketRepository tickets;

    @Autowired
    private TenantScope scope;

    @Autowired
    private PlatformTransactionManager transactions;

    private final JdbcTemplate db = TwoTenantDatabases.tenantA();
    private final Map<String, Optional<Boolean>> jira = new HashMap<>();
    private final List<String> asked = new ArrayList<>();

    @BeforeEach
    @AfterEach
    void clean() {
        db.update("UPDATE ticket SET replaces_ticket_id = NULL WHERE project_id = ?", PROJECT);
        db.update("DELETE FROM ticket WHERE project_id = ?", PROJECT);
    }

    @Test
    void restrictsTheFormAndImportedTicketsOfIssuesWithALevel_AC_011_8_W3() {
        UUID form = ticket("SCOPEFIX-1", "SOLUTION_FORM", "PUBLISHED", "DEPARTMENT", 1, null);
        UUID imported = ticket("SCOPEFIX-2", "JIRA_IMPORT", "PUBLISHED", "COMPANY", 1, null);
        UUID open = ticket("SCOPEFIX-3", "SOLUTION_FORM", "PUBLISHED", "DEPARTMENT", 1, null);
        jira.putAll(Map.of("SCOPEFIX-1", LEVEL, "SCOPEFIX-2", LEVEL, "SCOPEFIX-3", NO_LEVEL));

        SolutionScopeCorrection.Result result = run();

        assertThat(scopeOf(form)).isEqualTo("PROJECT");
        assertThat(scopeOf(imported)).isEqualTo("PROJECT");
        assertThat(scopeOf(open)).isEqualTo("DEPARTMENT");
        assertThat(result.corrected()).isEqualTo(2);
        assertThat(result.unreadable()).isEmpty();
    }

    @Test
    void restrictsEveryVersionOfTheTicketWhateverItsStatus_AC_011_8_W4() {
        UUID first = ticket("SCOPEFIX-4", "SOLUTION_FORM", "UNPUBLISHED", "DEPARTMENT", 1, null);
        UUID second = ticket("SCOPEFIX-4", "UPDATE", "PUBLISHED", "COMPANY", 2, first);
        jira.put("SCOPEFIX-4", LEVEL);

        run();

        assertThat(scopeOf(first)).isEqualTo("PROJECT");
        assertThat(scopeOf(second)).isEqualTo("PROJECT");
        assertThat(asked).containsOnlyOnce("SCOPEFIX-4");
    }

    @Test
    void neitherReadsNorChangesCsvAndManualTickets_AC_011_8_W5() {
        UUID csv = ticket("SCOPEFIX-5", "CSV", "PUBLISHED", "DEPARTMENT", 1, null);
        UUID manual = ticket("SCOPEFIX-6", "MANUAL", "PUBLISHED", "DEPARTMENT", 1, null);
        jira.putAll(Map.of("SCOPEFIX-5", LEVEL, "SCOPEFIX-6", LEVEL));

        run();

        assertThat(scopeOf(csv)).isEqualTo("DEPARTMENT");
        assertThat(scopeOf(manual)).isEqualTo("DEPARTMENT");
        assertThat(asked).doesNotContain("SCOPEFIX-5", "SCOPEFIX-6");
    }

    @Test
    void leavesAnUnreadableIssueListsItAndGoesOn_AC_011_9() {
        UUID hidden = ticket("SCOPEFIX-7", "SOLUTION_FORM", "PUBLISHED", "DEPARTMENT", 1, null);
        UUID next = ticket("SCOPEFIX-8", "SOLUTION_FORM", "PUBLISHED", "DEPARTMENT", 1, null);
        jira.putAll(Map.of("SCOPEFIX-7", UNREADABLE, "SCOPEFIX-8", LEVEL));

        SolutionScopeCorrection.Result result = run();

        assertThat(result.unreadable()).containsExactly("SCOPEFIX-7");
        assertThat(scopeOf(hidden)).isEqualTo("DEPARTMENT");
        assertThat(scopeOf(next)).isEqualTo("PROJECT");
    }

    @Test
    void aSecondRunReadsOnlyWhatIsNotRestrictedYetAndWidensNothing_AC_011_10_W7() {
        UUID corrected = ticket("SCOPEFIX-9", "SOLUTION_FORM", "PUBLISHED", "DEPARTMENT", 1, null);
        UUID hidden = ticket("SCOPEFIX-10", "JIRA_IMPORT", "PUBLISHED", "DEPARTMENT", 1, null);
        jira.putAll(Map.of("SCOPEFIX-9", LEVEL, "SCOPEFIX-10", UNREADABLE));
        run();
        asked.clear();
        // The level is gone and the hidden issue can be read now.
        jira.putAll(Map.of("SCOPEFIX-9", NO_LEVEL, "SCOPEFIX-10", LEVEL));

        run();

        assertThat(asked).contains("SCOPEFIX-10").doesNotContain("SCOPEFIX-9");
        assertThat(scopeOf(corrected)).isEqualTo("PROJECT");
        assertThat(scopeOf(hidden)).isEqualTo("PROJECT");
    }

    @Test
    void aWriteFromARequestThatLoadedTheTicketBeforeKeepsTheCorrectedScope_AC_011_8_BUG_528() {
        UUID id = ticket("SCOPEFIX-11", "SOLUTION_FORM", "NEEDS_UPDATE", "DEPARTMENT", 1, null);

        scope.runIn(TwoTenantDatabases.ACME, () -> new TransactionTemplate(transactions).execute(tx -> {
            // The request loads the row, the correction restricts it on its own connection, then the request writes
            Ticket loaded = tickets.findById(id).orElseThrow();
            db.update("UPDATE ticket SET solution_scope = 'PROJECT' WHERE ticket_id = ?", id);
            loaded.assignUpdate(UUID.randomUUID(), Instant.now());
            return null;
        }));

        assertThat(scopeOf(id)).isEqualTo("PROJECT");
    }

    private SolutionScopeCorrection.Result run() {
        SolutionScopeCorrection correction = new SolutionScopeCorrection(tickets, issueKey -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive())
                    .isFalse();
            asked.add(issueKey);
            return jira.getOrDefault(issueKey, NO_LEVEL);
        });
        return scope.runIn(TwoTenantDatabases.ACME, correction::run);
    }

    private String scopeOf(UUID id) {
        return db.queryForObject("SELECT solution_scope FROM ticket WHERE ticket_id = ?", String.class, id);
    }

    private UUID ticket(
            String key, String source, String status, String solutionScope, int version, UUID replacesTicketId) {
        return db.queryForObject(
                "INSERT INTO ticket(source_ticket_id, project_id, source, status, title, root_cause, resolution_steps,"
                        + " solution_scope, version, replaces_ticket_id) VALUES (?,?,?,?,'VPN','Old client','Update',?,?,?)"
                        + " RETURNING ticket_id",
                UUID.class,
                key,
                PROJECT,
                source,
                status,
                solutionScope,
                version,
                replacesTicketId);
    }
}
