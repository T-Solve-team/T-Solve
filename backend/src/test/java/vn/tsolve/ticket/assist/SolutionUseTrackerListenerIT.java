package vn.tsolve.ticket.assist;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.OffsetDateTime;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import vn.tsolve.identity.TwoTenantDatabases;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.ticket.service.SolutionUse;
import vn.tsolve.ticket.service.SolutionUseRecorder;
import vn.tsolve.tracker.dto.IssueOutcome;
import vn.tsolve.tracker.event.IssueClosedEvent;

@SpringBootTest(
        properties = {
            "TSOLVE_LOGIN_ORIGIN=http://login.localhost:8081",
            "TSOLVE_ADMIN_ORIGIN=http://admin.localhost:8081",
            "TSOLVE_SIGNING_KEY=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
            "GOOGLE_CLIENT_ID=test-client-id",
            "GOOGLE_CLIENT_SECRET=test-secret",
            "PLATFORM_OPERATOR_EMAILS=ops@example.test",
            "CORS_ALLOWED_ORIGINS=http://localhost:5173",
            "server.port=0"
        })
@AutoConfigureMockMvc
@Import(TwoTenantDatabases.class)
class SolutionUseTrackerListenerIT {

    private static final UUID RESOLVER = UUID.randomUUID();
    private static final UUID PROJECT = UUID.randomUUID();
    private static final OffsetDateTime EARLIER_USE = OffsetDateTime.parse("2026-01-01T01:00:00Z");

    @Autowired
    private ApplicationEventPublisher events;

    @Autowired
    private PlatformTransactionManager transactions;

    @Autowired
    private SolutionUseRecorder recorder;

    @Autowired
    private TenantScope scope;

    private final JdbcTemplate db = TwoTenantDatabases.tenantA();
    private final JdbcTemplate otherDb = TwoTenantDatabases.tenantB();

    @BeforeAll
    static void seedProjectAndResolver() {
        var db = TwoTenantDatabases.tenantA();
        long department = db.queryForObject(
                "insert into department(name) values (?) returning department_id",
                Long.class,
                "Tracker solution use " + PROJECT);
        db.update(
                "insert into project(department_id, jira_project_key, public_id) values (?, ?, ?)",
                department,
                "T" + PROJECT.toString().substring(0, 12),
                PROJECT);
        db.update("""
                insert into app_user(id, email, full_name, status, created_at)
                values (?, ?, 'Tracker use resolver', 'ACTIVE', now())
                """, RESOLVER, RESOLVER + "@example.test");
        db.update("insert into user_role(user_id, role, assigned_at) values (?, 'TICKET_RESOLVER', now())", RESOLVER);
        db.update(
                "insert into project_membership(user_id, project_id, role_in_project) values (?, ?, 'MEMBER')",
                RESOLVER,
                PROJECT);
    }

    @AfterAll
    static void retireResolver() {
        TwoTenantDatabases.tenantA().update("update app_user set status = 'DEACTIVATED' where id = ?", RESOLVER);
    }

    @Test
    void storesOneAutomaticUseAfterCommitInBoundWorkspaceAndIgnoresSecondEvent_AC_014_3() {
        TicketIds first = ticket();
        TicketIds second = ticket();
        String issue = issueKey();

        scope.runIn(TwoTenantDatabases.ACME, () -> {
            new TransactionTemplate(transactions).executeWithoutResult(status -> {
                var event = new IssueClosedEvent(issue, IssueOutcome.SOLVED_AUTOMATICALLY, first.publicId());
                events.publishEvent(event);
                assertThat(useCount(db, issue)).isZero();
            });
            return null;
        });

        assertThat(useCount(db, issue)).isOne();
        assertThat(useCount(otherDb, issue)).isZero();
        SolutionUse stored = storedUse(issue);
        assertThat(stored.ticketId()).isEqualTo(first.id());
        assertThat(stored.accountId()).isNull();
        assertThat(stored.usedAt()).isNotNull();

        db.update("update solution_use set used_at = ? where issue_key = ?", EARLIER_USE, issue);
        publishAfterCommit(new IssueClosedEvent(issue, IssueOutcome.SOLVED_AUTOMATICALLY, second.id()));

        assertThat(useCount(db, issue)).isOne();
        assertThat(storedUse(issue)).isEqualTo(new SolutionUse(first.id(), null, EARLIER_USE.toInstant()));

        String secondIssue = issueKey();
        publishAfterCommit(new IssueClosedEvent(secondIssue, IssueOutcome.SOLVED_AUTOMATICALLY, second.id()));

        assertThat(useCount(db, secondIssue)).isOne();
        assertThat(storedUse(secondIssue).ticketId()).isEqualTo(second.id());
        assertThat(storedUse(secondIssue).accountId()).isNull();
    }

    @Test
    void keepsExistingResolverUseOfSameTicket_AC_014_3() {
        TicketIds ticket = ticket();
        String issue = issueKey();
        scope.runIn(TwoTenantDatabases.ACME, () -> {
            recorder.recordResolverUse(issue, ticket.publicId(), RESOLVER);
            return null;
        });
        SolutionUse original = storedUse(issue);

        publishAfterCommit(new IssueClosedEvent(issue, IssueOutcome.SOLVED_AUTOMATICALLY, ticket.publicId()));

        assertThat(useCount(db, issue)).isOne();
        assertThat(storedUse(issue)).isEqualTo(original);
    }

    @Test
    void storesNothingForOtherOutcomes_AC_014_3() {
        TicketIds ticket = ticket();

        for (IssueOutcome outcome : IssueOutcome.values()) {
            if (outcome == IssueOutcome.SOLVED_AUTOMATICALLY) {
                continue;
            }
            String issue = issueKey();
            publishAfterCommit(new IssueClosedEvent(issue, outcome, ticket.publicId()));
            assertThat(useCount(db, issue)).as("outcome %s", outcome).isZero();
        }
    }

    @Test
    void storesNothingWhenBestTicketIdIsNullOrTicketNoLongerExists_AC_014_3() {
        String nullBestIssue = issueKey();
        publishAfterCommit(new IssueClosedEvent(nullBestIssue, IssueOutcome.SOLVED_AUTOMATICALLY, null));
        assertThat(useCount(db, nullBestIssue)).isZero();

        TicketIds deleted = ticket();
        db.update("delete from ticket where ticket_id = ?", deleted.id());
        String deletedTicketIssue = issueKey();
        publishAfterCommit(
                new IssueClosedEvent(deletedTicketIssue, IssueOutcome.SOLVED_AUTOMATICALLY, deleted.publicId()));
        assertThat(useCount(db, deletedTicketIssue)).isZero();

        String unknownTicketIssue = issueKey();
        publishAfterCommit(
                new IssueClosedEvent(unknownTicketIssue, IssueOutcome.SOLVED_AUTOMATICALLY, UUID.randomUUID()));
        assertThat(useCount(db, unknownTicketIssue)).isZero();
    }

    @Test
    void storesNothingWhenClosingTransactionRollsBack_AC_014_3() {
        TicketIds ticket = ticket();
        String issue = issueKey();

        scope.runIn(TwoTenantDatabases.ACME, () -> {
            new TransactionTemplate(transactions).executeWithoutResult(status -> {
                var event = new IssueClosedEvent(issue, IssueOutcome.SOLVED_AUTOMATICALLY, ticket.publicId());
                events.publishEvent(event);
                status.setRollbackOnly();
            });
            return null;
        });

        assertThat(useCount(db, issue)).isZero();
    }

    private void publishAfterCommit(IssueClosedEvent event) {
        scope.runIn(TwoTenantDatabases.ACME, () -> {
            new TransactionTemplate(transactions).executeWithoutResult(status -> events.publishEvent(event));
            return null;
        });
    }

    private int useCount(JdbcTemplate jdbc, String issue) {
        String sql = "select count(*) from solution_use where issue_key = ?";
        Integer count = jdbc.queryForObject(sql, Integer.class, issue);
        return count == null ? 0 : count;
    }

    private SolutionUse storedUse(String issue) {
        return db.queryForObject(
                "select ticket_id, account_id, used_at from solution_use where issue_key = ?",
                (row, index) -> new SolutionUse(
                        row.getObject("ticket_id", UUID.class),
                        row.getObject("account_id", UUID.class),
                        row.getObject("used_at", OffsetDateTime.class).toInstant()),
                issue);
    }

    private TicketIds ticket() {
        return db.queryForObject(
                """
                insert into ticket(source_ticket_id, project_id, source, status, title,
                                   root_cause, resolution_steps, solution_scope)
                values (?, ?, 'JIRA_IMPORT', 'PUBLISHED', 'Reset the connection', 'Root cause', 'Steps', 'PROJECT')
                returning ticket_id, public_id
                """,
                (row, index) ->
                        new TicketIds(row.getObject("ticket_id", UUID.class), row.getObject("public_id", UUID.class)),
                issueKey(),
                PROJECT);
    }

    private static String issueKey() {
        return "AUTO-" + UUID.randomUUID();
    }

    private record TicketIds(UUID id, UUID publicId) {}
}
