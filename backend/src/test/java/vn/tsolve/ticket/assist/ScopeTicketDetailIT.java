package vn.tsolve.ticket.assist;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.identity.TwoTenantDatabases;
import vn.tsolve.identity.signin.port.TenantScope;

/**
 * Ticket Detail follows the Solution scope (AC-008.1, D52, D54) and opens an old Ticket to the writer of its open new
 * version (AC-008.2 of 09/12, D49), through {@code GET /api/v1/tickets/{ticketId}}.
 */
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
class ScopeTicketDetailIT {

    /** Resolver of another Project of the same Department. */
    private static final UUID DEPARTMENT_RESOLVER = UUID.fromString("00000000-0039-4000-8000-000000000001");
    /** Resolver of the Ticket's Project. */
    private static final UUID PROJECT_RESOLVER = UUID.fromString("00000000-0039-4000-8000-000000000002");
    /** Project Manager of the Ticket's Project. */
    private static final UUID MANAGER = UUID.fromString("00000000-0039-4000-8000-000000000003");
    /** Resolver with no Project in the Ticket's Department. */
    private static final UUID OUTSIDER = UUID.fromString("00000000-0039-4000-8000-000000000004");
    /** The update assignee who writes the new version (D47): neither the old writer nor a Project Manager. */
    private static final UUID UPDATER = UUID.fromString("00000000-0039-4000-8000-000000000005");

    @Autowired
    private MockMvc mvc;

    @Autowired
    private TenantScope scope;

    private final JdbcTemplate db = TwoTenantDatabases.tenantA();
    private long departmentKey;
    private UUID project;

    @BeforeAll
    static void accounts() {
        JdbcTemplate db = TwoTenantDatabases.tenantA();
        account(db, DEPARTMENT_RESOLVER, "TICKET_RESOLVER");
        account(db, PROJECT_RESOLVER, "TICKET_RESOLVER");
        account(db, MANAGER, "PROJECT_MANAGER");
        account(db, OUTSIDER, "TICKET_RESOLVER");
        account(db, UPDATER, "TICKET_RESOLVER");
    }

    // Tenant A is shared with other ITs (ProjectMembersIT lists at most 20 ACTIVE Resolvers): retire these accounts.
    @AfterAll
    static void retireAccounts() {
        TwoTenantDatabases.tenantA()
                .update(
                        "update app_user set status = 'DEACTIVATED' where id in (?, ?, ?, ?, ?)",
                        DEPARTMENT_RESOLVER,
                        PROJECT_RESOLVER,
                        MANAGER,
                        OUTSIDER,
                        UPDATER);
    }

    private static void account(JdbcTemplate db, UUID id, String role) {
        db.update("""
                insert into app_user(id, email, full_name, status, created_at)
                values (?, ?, 'Scope detail user', 'ACTIVE', now())
                on conflict (id) do nothing
                """, id, id + "@example.test");
        db.update("""
                insert into user_role(user_id, role, assigned_at) values (?, ?, now())
                on conflict do nothing
                """, id, role);
    }

    @BeforeEach
    void placement() {
        UUID department = UUID.randomUUID();
        departmentKey = db.queryForObject(
                "insert into department(name, public_id) values (?, ?) returning department_id",
                Long.class,
                "Scope detail " + department,
                department);
        project = project(departmentKey);
        UUID sibling = project(departmentKey);
        membership(PROJECT_RESOLVER, project, "MEMBER");
        membership(MANAGER, project, "PROJECT_MANAGER");
        membership(DEPARTMENT_RESOLVER, sibling, "MEMBER");
    }

    @Test
    void departmentScopeOpensInsideTheDepartmentOnly_AC_008_1() throws Exception {
        UUID ticket = ticket("DEPARTMENT", "PUBLISHED");

        read(DEPARTMENT_RESOLVER, ticket).andExpect(status().isOk());
        denied(OUTSIDER, ticket);
    }

    @Test
    void departmentScopeFollowsTheProjectWhenItMovesToAnotherDepartment_AC_008_1_D54() throws Exception {
        UUID ticket = ticket("DEPARTMENT", "PUBLISHED");
        long otherDepartment = db.queryForObject(
                "insert into department(name) values (?) returning department_id",
                Long.class,
                "Moved to " + UUID.randomUUID());

        db.update("update project set department_id = ? where public_id = ?", otherDepartment, project);

        denied(DEPARTMENT_RESOLVER, ticket);
    }

    @Test
    void companyScopeOpensFromAnyDepartment_AC_008_1() throws Exception {
        UUID ticket = ticket("COMPANY", "PUBLISHED");

        read(OUTSIDER, ticket)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.solutionScope").value("COMPANY"));
        read(DEPARTMENT_RESOLVER, ticket).andExpect(status().isOk());
    }

    @Test
    void projectScopeOpensOnlyToResolversAndManagersOfItsProject_AC_008_1() throws Exception {
        UUID ticket = ticket("PROJECT", "NEEDS_UPDATE");

        read(PROJECT_RESOLVER, ticket).andExpect(status().isOk());
        read(MANAGER, ticket).andExpect(status().isOk());
        denied(DEPARTMENT_RESOLVER, ticket);
        denied(OUTSIDER, ticket);
    }

    @Test
    void theWriterOfAnOpenNewVersionReadsTheOldTicketUntilItIsPublished_AC_008_2_BUG_435() throws Exception {
        UUID old = ticket("DEPARTMENT", "UNPUBLISHED");
        UUID version = newVersion(old, "DRAFT");

        read(UPDATER, old)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UNPUBLISHED"));
        setStatus(version, "PENDING_REVIEW");
        read(UPDATER, old).andExpect(status().isOk());
        setStatus(version, "CHANGES_REQUESTED");
        read(UPDATER, old).andExpect(status().isOk());

        setStatus(version, "PUBLISHED");
        denied(UPDATER, old);
        denied(OUTSIDER, old);
    }

    @Test
    void theWriterOfARejectedNewVersionNoLongerReadsTheOldTicket_AC_008_2() throws Exception {
        UUID old = ticket("COMPANY", "UNPUBLISHED");
        UUID version = newVersion(old, "PENDING_REVIEW");
        read(UPDATER, old).andExpect(status().isOk());

        setStatus(version, "REJECTED");

        denied(UPDATER, old);
    }

    @Test
    void aProjectManagerMembershipWithoutTheGlobalRoleDoesNotOpenAnUnpublishedTicket_AC_008_2_BUG_442()
            throws Exception {
        UUID draft = ticket("PROJECT", "DRAFT");
        // the global PROJECT_MANAGER role was revoked; the membership row was left behind
        membership(OUTSIDER, project, "PROJECT_MANAGER");

        denied(OUTSIDER, draft);
        read(MANAGER, draft).andExpect(status().isOk());
    }

    private UUID project(long department) {
        UUID id = UUID.randomUUID();
        db.update(
                "insert into project(department_id, jira_project_key, public_id) values (?, ?, ?)",
                department,
                "D" + id.toString().substring(0, 12),
                id);
        return id;
    }

    private void membership(UUID account, UUID projectId, String role) {
        db.update(
                "insert into project_membership(user_id, project_id, role_in_project) values (?, ?, ?)",
                account,
                projectId,
                role);
    }

    private UUID ticket(String solutionScope, String status) {
        return db.queryForObject("""
                insert into ticket(source_ticket_id, project_id, source, status, title,
                                   root_cause, resolution_steps, solution_scope)
                values (?, ?, 'JIRA_IMPORT', ?, 'Scope title', 'Root cause', 'Steps', ?)
                returning ticket_id
                """, UUID.class, "SCTD-" + UUID.randomUUID(), project, status, solutionScope);
    }

    private UUID newVersion(UUID old, String status) {
        return db.queryForObject("""
                insert into ticket(source_ticket_id, project_id, source, status, title, writer_id, version,
                                   replaces_ticket_id, root_cause, resolution_steps, solution_scope)
                select source_ticket_id, project_id, 'UPDATE', ?, title, ?, 2, ticket_id, root_cause,
                       resolution_steps, solution_scope
                from ticket where ticket_id = ?
                returning ticket_id
                """, UUID.class, status, UPDATER, old);
    }

    private void setStatus(UUID ticket, String status) {
        db.update("update ticket set status = ? where ticket_id = ?", status, ticket);
    }

    private void denied(UUID account, UUID ticket) throws Exception {
        read(account, ticket)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MSG08"));
    }

    private ResultActions read(UUID account, UUID ticket) {
        Role role = account.equals(MANAGER) ? Role.PROJECT_MANAGER : Role.TICKET_RESOLVER;
        var user = new TSolveUser(account, account + "@example.test", "Scope detail user", Set.of(role));
        var caller = UsernamePasswordAuthenticationToken.authenticated(user, null, user.authorities());
        return scope.runIn(TwoTenantDatabases.ACME, () -> {
            try {
                return mvc.perform(get("/api/v1/tickets/{ticketId}", ticket).with(authentication(caller)));
            } catch (Exception error) {
                throw new AssertionError(error);
            }
        });
    }
}
