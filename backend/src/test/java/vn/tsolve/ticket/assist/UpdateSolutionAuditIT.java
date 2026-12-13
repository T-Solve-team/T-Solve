package vn.tsolve.ticket.assist;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.WithTSolveUser;
import vn.tsolve.identity.TwoTenantDatabases;
import vn.tsolve.identity.signin.port.TenantScope;

/** AC-013.17, U6: each step of Update Solution writes one SOLUTION_VERSION_CHANGE entry with its step. */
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
@WithTSolveUser(id = UpdateSolutionAuditIT.WRITER, fullName = "Audit Writer", roles = Role.TICKET_RESOLVER)
class UpdateSolutionAuditIT {

    static final String WRITER = "00000000-0039-4000-8000-000000000101";
    private static final UUID WRITER_ID = UUID.fromString(WRITER);

    @Autowired
    private MockMvc mvc;

    @Autowired
    private TenantScope scope;

    private final JdbcTemplate db = TwoTenantDatabases.tenantA();
    private UUID old;

    @BeforeAll
    static void account() {
        JdbcTemplate db = TwoTenantDatabases.tenantA();
        db.update("""
                insert into app_user(id, email, full_name, status, created_at)
                values (?, ?, 'Audit Writer', 'ACTIVE', now())
                on conflict (id) do nothing
                """, WRITER_ID, WRITER + "@example.test");
        db.update("""
                insert into user_role(user_id, role, assigned_at) values (?, 'TICKET_RESOLVER', now())
                on conflict do nothing
                """, WRITER_ID);
    }

    // Tenant A is shared with other ITs (ProjectMembersIT lists at most 20 ACTIVE Resolvers): retire this account.
    @AfterAll
    static void retireAccount() {
        TwoTenantDatabases.tenantA().update("update app_user set status = 'DEACTIVATED' where id = ?", WRITER_ID);
    }

    @BeforeEach
    void fixture() {
        Long departmentKey = db.queryForObject(
                "insert into department(name) values (?) returning department_id",
                Long.class,
                "Audit IT " + UUID.randomUUID());
        UUID project = UUID.randomUUID();
        db.update(
                "insert into project(department_id, jira_project_key, public_id) values (?, ?, ?)",
                departmentKey,
                "A" + project.toString().substring(0, 12),
                project);
        old = db.queryForObject("""
                insert into ticket(source_ticket_id, project_id, source, status, title, writer, writer_id,
                                   root_cause, resolution_steps)
                values (?, ?, 'MANUAL', 'NEEDS_UPDATE', 'Audit title', 'Audit Writer', ?, 'Token', 'Refresh token')
                returning ticket_id
                """, UUID.class, "AUD-" + UUID.randomUUID(), project, WRITER_ID);
    }

    @Test
    void recordsSolutionVersionChangeWithTheStepForCreateSaveSubmitAndAbandon_AC_013_17() throws Exception {
        UUID abandoned = start();
        call(put("/api/v1/tickets/{id}/draft", abandoned)
                        .contentType("application/json")
                        .content("{\"rootCause\":\"SECRET-ROOT-CAUSE\"}"))
                .andExpect(status().isNoContent());
        call(delete("/api/v1/tickets/{id}/draft", abandoned)).andExpect(status().isNoContent());
        UUID submitted = start();
        call(post("/api/v1/tickets/{id}/submit", submitted)).andExpect(status().isNoContent());

        List<Map<String, Object>> rows = db.queryForList("""
                select action, target_type, target_id, actor_id, details->>'step' as step,
                       details->>'ticketId' as "ticketId", details->>'replacesTicketId' as "replacesTicketId",
                       jsonb_exists(details, 'operation') as "hasOperation", details::text as text
                from audit_log_entry
                where details->>'replacesTicketId' = ?
                order by created_at, audit_log_entry_id
                """, old.toString());

        assertThat(rows)
                .extracting(row -> row.get("step"))
                .containsExactly("CREATE", "SAVE", "ABANDON", "CREATE", "SUBMIT");
        assertThat(rows).allSatisfy(row -> {
            assertThat(row)
                    .containsEntry("action", "SOLUTION_VERSION_CHANGE")
                    .containsEntry("target_type", "TICKET")
                    .containsEntry("actor_id", WRITER_ID)
                    .containsEntry("hasOperation", false);
            assertThat(row.get("ticketId")).isEqualTo(row.get("target_id").toString());
            assertThat((String) row.get("text")).doesNotContain("SECRET-ROOT-CAUSE", "Token", "Audit title");
        });
        assertThat(rows.get(0).get("ticketId")).isEqualTo(abandoned.toString());
        assertThat(rows.get(4).get("ticketId")).isEqualTo(submitted.toString());
    }

    private UUID start() throws Exception {
        String body = call(post("/api/v1/tickets/{id}/versions", old))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return UUID.fromString(body.replaceAll(".*\"ticketId\":\"([^\"]+)\".*", "$1"));
    }

    private ResultActions call(MockHttpServletRequestBuilder request) {
        return scope.runIn(TwoTenantDatabases.ACME, () -> {
            try {
                return mvc.perform(request.with(csrf()));
            } catch (Exception error) {
                throw new AssertionError(error);
            }
        });
    }
}
