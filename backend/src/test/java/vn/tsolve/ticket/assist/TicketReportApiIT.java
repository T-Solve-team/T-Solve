package vn.tsolve.ticket.assist;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;
import java.util.UUID;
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
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.WithTSolveUser;
import vn.tsolve.identity.TwoTenantDatabases;
import vn.tsolve.identity.signin.port.TenantScope;

/** Report outdated or wrong, Needs update detail, and unpublish from Needs update (AC-012.1–012.5, AC-009.1). */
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
@WithTSolveUser(id = TicketReportApiIT.RESOLVER, roles = Role.TICKET_RESOLVER)
class TicketReportApiIT {

    static final String RESOLVER = "00000000-0545-4000-8000-000000000001";
    static final String MANAGER = "00000000-0545-4000-8000-000000000002";
    static final String OUTSIDER = "00000000-0545-4000-8000-000000000003";
    private static final UUID RESOLVER_ID = UUID.fromString(RESOLVER);
    private static final UUID MANAGER_ID = UUID.fromString(MANAGER);
    private static final UUID OUTSIDER_ID = UUID.fromString(OUTSIDER);

    @Autowired
    private MockMvc mvc;

    @Autowired
    private TenantScope scope;

    private final JdbcTemplate db = TwoTenantDatabases.tenantA();
    private UUID project;
    private UUID ticket;

    @BeforeAll
    static void accounts() {
        JdbcTemplate db = TwoTenantDatabases.tenantA();
        db.update(
                "insert into app_user(id, email, full_name, status, created_at) values (?, ?, 'Minh Resolver', 'ACTIVE', now())",
                RESOLVER_ID,
                RESOLVER + "@example.test");
        db.update(
                "insert into app_user(id, email, full_name, status, created_at) values (?, ?, 'Lan Manager', 'ACTIVE', now())",
                MANAGER_ID,
                MANAGER + "@example.test");
        db.update(
                "insert into app_user(id, email, full_name, status, created_at) values (?, ?, 'Outsider User', 'ACTIVE', now())",
                OUTSIDER_ID,
                OUTSIDER + "@example.test");
        db.update(
                "insert into user_role(user_id, role, assigned_at) values (?, 'TICKET_RESOLVER', now())", RESOLVER_ID);
        db.update("insert into user_role(user_id, role, assigned_at) values (?, 'PROJECT_MANAGER', now())", MANAGER_ID);
        db.update(
                "insert into user_role(user_id, role, assigned_at) values (?, 'TICKET_RESOLVER', now())", OUTSIDER_ID);
    }

    @BeforeEach
    void fixture() {
        Long departmentKey = db.queryForObject(
                "insert into department(name) values (?) returning department_id",
                Long.class,
                "Report IT " + UUID.randomUUID());
        project = UUID.randomUUID();
        db.update(
                "insert into project(department_id, jira_project_key, public_id) values (?, ?, ?)",
                departmentKey,
                "R" + project.toString().substring(0, 12),
                project);
        UUID memberProject = UUID.randomUUID();
        db.update(
                "insert into project(department_id, jira_project_key, public_id) values (?, ?, ?)",
                departmentKey,
                "M" + memberProject.toString().substring(0, 12),
                memberProject);
        db.update(
                "insert into project_membership(user_id, project_id, role_in_project) values (?, ?, 'MEMBER')",
                RESOLVER_ID,
                memberProject);
        db.update(
                "insert into project_membership(user_id, project_id, role_in_project) values (?, ?, 'PROJECT_MANAGER')",
                MANAGER_ID,
                project);
        ticket = insertTicket(db, project, "PUBLISHED");
    }

    @Test
    void reportsPublishedTicketMovesToNeedsUpdateAndReturnsReportsInDetail_AC_012_1_AC_012_5() throws Exception {
        postReport(ticket, "{\"reason\":\"  Steps fail on v2.4  \"}").andExpect(status().isCreated());

        assertThat(statusOf(ticket)).isEqualTo("NEEDS_UPDATE");
        Map<String, Object> reportRow = db.queryForMap(
                "select reporter_id, reason, reported_at from ticket_report where ticket_id = ?", ticket);
        assertThat(reportRow).containsEntry("reporter_id", RESOLVER_ID).containsEntry("reason", "Steps fail on v2.4");
        assertThat(reportRow.get("reported_at")).isNotNull();

        Map<String, Object> decisionRow = db.queryForMap(
                "select reviewer_id, decision, feedback from ticket_decision where ticket_id = ?", ticket);
        assertThat(decisionRow)
                .containsEntry("reviewer_id", RESOLVER_ID)
                .containsEntry("decision", "NEEDS_UPDATE")
                .containsEntry("feedback", "Steps fail on v2.4");

        // AC-012.5: Needs update Ticket Detail is visible to the same Department readers, with its reports.
        getDetail(ticket)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("NEEDS_UPDATE"))
                .andExpect(jsonPath("$.reports.length()").value(1))
                .andExpect(jsonPath("$.reports[0].reporter").value("Minh Resolver"))
                .andExpect(jsonPath("$.reports[0].reason").value("Steps fail on v2.4"))
                .andExpect(jsonPath("$.reports[0].reportedAt").isNotEmpty());
    }

    @Test
    void rejectsMissingBlankOrOverlongReasonWithBadRequest_AC_012_2() throws Exception {
        String overlong = "x".repeat(1001);
        postReport(ticket, "{}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MSG01"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("reason"))
                .andExpect(jsonPath("$.fieldErrors[0].code").value("MSG01"));
        postReport(ticket, "{\"reason\":\"   \"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MSG01"));
        postReport(ticket, "{\"reason\":\"" + overlong + "\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MSG02"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("reason"))
                .andExpect(jsonPath("$.fieldErrors[0].code").value("MSG02"));

        assertThat(statusOf(ticket)).isEqualTo("PUBLISHED");
        assertThat(reportCount(ticket)).isZero();
        assertThat(decisionCount(ticket)).isZero();
    }

    @Test
    void acceptsStrippedAndCodePointReasonsUpToLimit_AC_012_2() throws Exception {
        String padded = "  " + "x".repeat(1000) + "  ";
        postReport(ticket, "{\"reason\":\"" + padded + "\"}").andExpect(status().isCreated());
        assertThat(db.queryForObject("select reason from ticket_report where ticket_id = ?", String.class, ticket))
                .isEqualTo("x".repeat(1000));

        UUID emojiTicket = insertTicket(db, project, "PUBLISHED");
        postReport(emojiTicket, "{\"reason\":\"" + "😀".repeat(1001) + "\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MSG02"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("reason"))
                .andExpect(jsonPath("$.fieldErrors[0].code").value("MSG02"));
        postReport(emojiTicket, "{\"reason\":\"" + "😀".repeat(1000) + "\"}").andExpect(status().isCreated());
        assertThat(statusOf(emojiTicket)).isEqualTo("NEEDS_UPDATE");
    }

    @Test
    void rejectsNonPublishedStatusWithConflict_AC_012_3() throws Exception {
        db.update("update ticket set status = 'NEEDS_UPDATE' where ticket_id = ?", ticket);

        postReport(ticket, "{\"reason\":\"Already reported\"}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MSG06"));

        assertThat(statusOf(ticket)).isEqualTo("NEEDS_UPDATE");
        assertThat(reportCount(ticket)).isZero();
        assertThat(decisionCount(ticket)).isZero();
    }

    @Test
    @WithTSolveUser(id = TicketReportApiIT.OUTSIDER, roles = Role.TICKET_RESOLVER)
    void rejectsCallerWithoutAccessWithForbiddenEvenWhenNotPublished_AC_012_3_AC_012_5() throws Exception {
        postReport(ticket, "{\"reason\":\"Should be denied\"}")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MSG08"));

        db.update("update ticket set status = 'UNPUBLISHED' where ticket_id = ?", ticket);
        postReport(ticket, "{\"reason\":\"Should still be 403 not 409\"}")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MSG08"));

        db.update("update ticket set status = 'NEEDS_UPDATE' where ticket_id = ?", ticket);
        getDetail(ticket)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MSG08"));
    }

    @Test
    @WithTSolveUser(id = TicketReportApiIT.OUTSIDER, roles = Role.TICKET_RESOLVER)
    void reportsACompanyScopeTicketFromAnotherDepartment_AC_012_1_AC_008_1_BUG_434() throws Exception {
        db.update("update ticket set solution_scope = 'COMPANY' where ticket_id = ?", ticket);

        postReport(ticket, "{\"reason\":\"Outdated everywhere\"}").andExpect(status().isCreated());

        assertThat(statusOf(ticket)).isEqualTo("NEEDS_UPDATE");
        assertThat(reportCount(ticket)).isOne();
    }

    @Test
    void refusesAProjectScopeTicketToADepartmentResolverOutsideTheProject_AC_012_3_AC_008_1_BUG_434() throws Exception {
        db.update("update ticket set solution_scope = 'PROJECT' where ticket_id = ?", ticket);

        postReport(ticket, "{\"reason\":\"Not my Project\"}")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MSG08"));

        assertThat(statusOf(ticket)).isEqualTo("PUBLISHED");
        assertThat(reportCount(ticket)).isZero();
        assertThat(decisionCount(ticket)).isZero();
    }

    @Test
    @WithTSolveUser(id = TicketReportApiIT.RESOLVER, roles = Role.EMPLOYEE)
    void rejectsEmployeeRoleWithForbidden_AC_012_3() throws Exception {
        postReport(ticket, "{\"reason\":\"Employee cannot report\"}")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MSG08"));

        assertThat(statusOf(ticket)).isEqualTo("PUBLISHED");
    }

    @Test
    void rejectsMissingOrForeignWorkspaceTicketWithNotFound_AC_012_3() throws Exception {
        postReport(UUID.randomUUID(), "{\"reason\":\"Missing\"}")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("MSG04"));

        UUID foreign = insertTicket(TwoTenantDatabases.tenantB(), project, "PUBLISHED");
        postReport(foreign, "{\"reason\":\"Foreign\"}")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("MSG04"));
    }

    @Test
    @WithTSolveUser(id = TicketReportApiIT.MANAGER, roles = Role.PROJECT_MANAGER)
    void unpublishAcceptsNeedsUpdateTicket_AC_009_1() throws Exception {
        db.update("update ticket set status = 'NEEDS_UPDATE' where ticket_id = ?", ticket);
        UUID published = insertTicket(db, project, "PUBLISHED");

        scope.runIn(TwoTenantDatabases.ACME, () -> {
                    try {
                        return mvc.perform(post("/api/v1/reviews/unpublish")
                                .with(csrf())
                                .contentType("application/json")
                                .content("{\"ticketIds\":[\"" + ticket + "\",\"" + published + "\"]}"));
                    } catch (Exception error) {
                        throw new AssertionError(error);
                    }
                })
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.count").value(2));

        assertThat(statusOf(ticket)).isEqualTo("UNPUBLISHED");
        assertThat(statusOf(published)).isEqualTo("UNPUBLISHED");
        assertThat(db.queryForList("select decision from ticket_decision where ticket_id = ?", String.class, ticket))
                .containsExactly("UNPUBLISH");
        assertThat(db.queryForList(
                        "select action from audit_log_entry where target_type = 'TICKET' and target_id = ?",
                        String.class,
                        ticket))
                .containsExactly("UNPUBLISH");
    }

    private ResultActions postReport(UUID id, String body) {
        return scope.runIn(TwoTenantDatabases.ACME, () -> {
            try {
                return mvc.perform(post("/api/v1/tickets/{ticketId}/reports", id)
                        .with(csrf())
                        .contentType("application/json")
                        .content(body));
            } catch (Exception error) {
                throw new AssertionError(error);
            }
        });
    }

    private ResultActions getDetail(UUID id) {
        return scope.runIn(TwoTenantDatabases.ACME, () -> {
            try {
                return mvc.perform(get("/api/v1/tickets/{ticketId}", id));
            } catch (Exception error) {
                throw new AssertionError(error);
            }
        });
    }

    private String statusOf(UUID id) {
        return db.queryForObject("select status from ticket where ticket_id = ?", String.class, id);
    }

    private int reportCount(UUID id) {
        return db.queryForObject("select count(*) from ticket_report where ticket_id = ?", Integer.class, id);
    }

    private int decisionCount(UUID id) {
        return db.queryForObject("select count(*) from ticket_decision where ticket_id = ?", Integer.class, id);
    }

    private static UUID insertTicket(JdbcTemplate db, UUID projectId, String status) {
        return db.queryForObject("""
                insert into ticket(source_ticket_id, project_id, source, status, title, symptoms, root_cause,
                                   resolution_steps, scope)
                values (?, ?, 'SOLUTION_FORM', ?, 'Login restored', 'Login failed', 'Token', 'Refresh token', 'Users')
                returning ticket_id
                """, UUID.class, UUID.randomUUID().toString(), projectId, status);
    }
}
