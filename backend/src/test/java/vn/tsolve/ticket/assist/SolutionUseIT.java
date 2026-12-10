package vn.tsolve.ticket.assist;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.identity.TwoTenantDatabases;
import vn.tsolve.identity.exception.ScopeAccessDeniedException;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.knowledgegap.service.GapSolutionLinks;
import vn.tsolve.ticket.exception.SolutionNotUsableException;
import vn.tsolve.ticket.service.SolutionUse;
import vn.tsolve.ticket.service.SolutionUseRecorder;
import vn.tsolve.ticket.service.SolutionUses;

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
class SolutionUseIT {

    private static final UUID RESOLVER = UUID.randomUUID();
    private static final UUID PROJECT = UUID.randomUUID();
    private static final String TITLE = "Reset the connection";
    private static final OffsetDateTime EARLIER_USE = OffsetDateTime.parse("2026-01-01T01:00:00Z");

    @Autowired
    private SolutionUseRecorder recorder;

    @Autowired
    private SolutionUses uses;

    @Autowired
    private ObjectProvider<GapSolutionLinks> gapLinks;

    @Autowired
    private TenantScope scope;

    @Autowired
    private MockMvc mvc;

    private final JdbcTemplate db = TwoTenantDatabases.tenantA();

    @BeforeAll
    static void seedProjectAndResolver() {
        var db = TwoTenantDatabases.tenantA();
        long department = db.queryForObject(
                "insert into department(name) values (?) returning department_id",
                Long.class,
                "Solution use " + PROJECT);
        db.update(
                "insert into project(department_id, jira_project_key, public_id) values (?, ?, ?)",
                department,
                "S" + PROJECT.toString().substring(0, 12),
                PROJECT);
        db.update("""
                insert into app_user(id, email, full_name, status, created_at)
                values (?, ?, 'Solution use resolver', 'ACTIVE', now())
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
    void recordsByEitherTicketIdAndReplacesAnEarlierUse_AC_014_1() {
        TicketIds published = ticket("PUBLISHED");
        TicketIds needsUpdate = ticket("NEEDS_UPDATE");
        String issue = issueKey();

        record(issue, published.publicId());
        SolutionUse first = storedUse(issue);
        assertThat(first.ticketId()).isEqualTo(published.id());
        assertThat(first.accountId()).isEqualTo(RESOLVER);
        db.update("update solution_use set used_at = ? where issue_key = ?", EARLIER_USE, issue);

        record(issue, needsUpdate.id());

        SolutionUse replacement = storedUse(issue);
        assertThat(replacement.ticketId()).isEqualTo(needsUpdate.id());
        assertThat(replacement.accountId()).isEqualTo(RESOLVER);
        assertThat(replacement.usedAt()).isAfter(EARLIER_USE.toInstant());
    }

    @Test
    void refusalsLeaveAnExistingUseIntact_AC_014_2() {
        TicketIds usable = ticket("PUBLISHED");
        TicketIds unusable = ticket("UNPUBLISHED");
        String issue = issueKey();
        record(issue, usable.id());
        SolutionUse original = storedUse(issue);
        // the Resolver writes the Unpublished Ticket, so may open it and reaches the status check
        db.update("update ticket set writer_id = ? where ticket_id = ?", RESOLVER, unusable.id());

        assertThatThrownBy(() -> record(issue, unusable.id())).isInstanceOf(SolutionNotUsableException.class);
        assertThatThrownBy(() -> scope.runIn(TwoTenantDatabases.ACME, () -> {
                    recorder.recordResolverUse(issue, usable.publicId(), UUID.randomUUID());
                    return null;
                }))
                .isInstanceOf(ScopeAccessDeniedException.class);
        assertThat(storedUse(issue)).isEqualTo(original);
    }

    @Test
    void readsOnlyRequestedResolverUsesAndReturnsPublicIdsInTheBoundWorkspace_AC_014_4() {
        TicketIds ticket = ticket("PUBLISHED");
        String resolverIssue = issueKey();
        String automaticIssue = issueKey();
        record(resolverIssue, ticket.publicId());
        insertUse(automaticIssue, ticket.id(), null);
        record(issueKey(), ticket.id());
        db.update("update ticket set status = 'UNPUBLISHED' where ticket_id = ?", ticket.id());
        var keys = List.of(resolverIssue, automaticIssue, issueKey(), resolverIssue);

        assertThat(scope.runIn(TwoTenantDatabases.ACME, () -> uses.forIssues(keys)))
                .containsExactlyEntriesOf(Map.of(
                        resolverIssue,
                        new SolutionUse(
                                ticket.publicId(),
                                RESOLVER,
                                storedUse(resolverIssue).usedAt())));
        assertThat(scope.runIn(TwoTenantDatabases.BETA, () -> uses.forIssues(keys)))
                .isEmpty();
    }

    @Test
    void returnsTheCountOfAllUsesOfTheOpenedTicket_AC_014_5() throws Exception {
        TicketIds first = ticket("PUBLISHED");
        TicketIds second = ticket("PUBLISHED");
        String resolverIssue = issueKey();
        record(resolverIssue, first.id());
        insertUse(issueKey(), first.id(), null);

        detail(first.publicId())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.useCount").value(2));
        detail(second.id())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.useCount").value(0));

        record(resolverIssue, second.id());

        detail(first.id())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.useCount").value(1));
        detail(second.id())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.useCount").value(1));
    }

    @Test
    void providesTheKnowledgeGapPortWithScopedPublishedTitlesForEitherId_AC_014_6() {
        TicketIds published = ticket("PUBLISHED");
        TicketIds needsUpdate = ticket("NEEDS_UPDATE");
        GapSolutionLinks links = gapLinks.getObject();
        scope.runIn(TwoTenantDatabases.ACME, () -> {
            assertThat(links.solution(RESOLVER, published.id())).contains(TITLE);
            assertThat(links.solution(RESOLVER, published.publicId())).contains(TITLE);
            assertThat(links.solution(UUID.randomUUID(), published.publicId())).isEmpty();
            assertThat(links.solution(RESOLVER, needsUpdate.publicId())).isEmpty();
            return null;
        });
    }

    @Test
    void storesOnlyUseMetadataAndEnforcesUniqueIssueKeys_AC_014_7() {
        assertThat(db.queryForList("""
                select column_name from information_schema.columns
                where table_schema = 'public' and table_name = 'solution_use'
                """, String.class))
                .containsExactlyInAnyOrder("solution_use_id", "issue_key", "ticket_id", "account_id", "used_at");
        TicketIds ticket = ticket("PUBLISHED");
        String issue = issueKey();
        insertUse(issue, ticket.id(), null);

        assertThatThrownBy(() -> insertUse(issue, ticket.id(), RESOLVER)).isInstanceOf(DuplicateKeyException.class);
        assertThat(storedUse(issue).accountId()).isNull();
    }

    private void record(String issue, UUID ticket) {
        scope.runIn(TwoTenantDatabases.ACME, () -> {
            recorder.recordResolverUse(issue, ticket, RESOLVER);
            return null;
        });
    }

    private void insertUse(String issue, UUID ticket, UUID account) {
        db.update(
                "insert into solution_use(issue_key, ticket_id, account_id, used_at) values (?, ?, ?, ?)",
                issue,
                ticket,
                account,
                EARLIER_USE);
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

    private TicketIds ticket(String status) {
        return db.queryForObject(
                """
                insert into ticket(source_ticket_id, project_id, source, status, title,
                                   root_cause, resolution_steps, solution_scope)
                values (?, ?, 'JIRA_IMPORT', ?, ?, 'Root cause', 'Steps', 'PROJECT')
                returning ticket_id, public_id
                """,
                (row, index) ->
                        new TicketIds(row.getObject("ticket_id", UUID.class), row.getObject("public_id", UUID.class)),
                issueKey(),
                PROJECT,
                status,
                TITLE);
    }

    private ResultActions detail(UUID ticket) {
        var user = new TSolveUser(
                RESOLVER, RESOLVER + "@example.test", "Solution use resolver", Set.of(Role.TICKET_RESOLVER));
        var caller = UsernamePasswordAuthenticationToken.authenticated(user, null, user.authorities());
        return scope.runIn(TwoTenantDatabases.ACME, () -> {
            try {
                return mvc.perform(get("/api/v1/tickets/{ticketId}", ticket).with(authentication(caller)));
            } catch (Exception error) {
                throw new AssertionError(error);
            }
        });
    }

    private static String issueKey() {
        return "USE-" + UUID.randomUUID();
    }

    private record TicketIds(UUID id, UUID publicId) {}
}
