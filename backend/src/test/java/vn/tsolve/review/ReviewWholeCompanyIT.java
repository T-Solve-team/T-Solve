package vn.tsolve.review;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.test.web.servlet.ResultActions;
import vn.tsolve.common.audit.AuditService;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.WithTSolveUser;
import vn.tsolve.identity.TwoTenantDatabases;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.notification.service.NotificationService;
import vn.tsolve.review.service.ReviewWorkspaceAccess;
import vn.tsolve.ticket.dto.TicketReviewView.Project;
import vn.tsolve.ticket.dto.TicketReviewView.ProjectAccess;

/** "Use for the whole company" on Approve (STORY-016, Task 26). */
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
@Import({TwoTenantDatabases.class, ReviewWholeCompanyIT.WorkspaceAccessConfiguration.class})
@WithTSolveUser(id = ReviewWholeCompanyIT.MANAGER_ID, roles = Role.PROJECT_MANAGER)
class ReviewWholeCompanyIT {

    static final String MANAGER_ID = "e3c85b29-5d1a-4a03-8e42-2f7d01b50026";
    private static final UUID MANAGER = UUID.fromString(MANAGER_ID);
    private static final UUID PROJECT = UUID.fromString("e3c85b29-5d1a-4a03-8e42-2f7d01b50126");
    private static final UUID DEPARTMENT = UUID.fromString("e3c85b29-5d1a-4a03-8e42-2f7d01b50226");

    @MockBean
    private AuditService audit;

    @MockBean
    private NotificationService notifications;

    @Autowired
    private MockMvc mvc;

    @Autowired
    private TenantScope workspace;

    @TestConfiguration(proxyBeanMethods = false)
    static class WorkspaceAccessConfiguration {

        @Bean
        @Primary
        ReviewWorkspaceAccess reviewWorkspaceAccess(TwoTenantDatabases.RoutingTenantScope scope) {
            return new ReviewWorkspaceAccess() {
                @Override
                public Optional<Set<UUID>> managedProjectIds(UUID accountId) {
                    return readableProjects(accountId).map(ignored -> Set.of(PROJECT));
                }

                @Override
                public Optional<Map<UUID, ProjectAccess>> readableProjects(UUID accountId) {
                    try {
                        if (!scope.currentWorkspaceId().equals(TwoTenantDatabases.ACME) || !accountId.equals(MANAGER)) {
                            return Optional.empty();
                        }
                    } catch (IllegalStateException unbound) {
                        return Optional.empty();
                    }
                    return Optional.of(
                            Map.of(PROJECT, new ProjectAccess(new Project(PROJECT, "ScopeProj"), DEPARTMENT, true)));
                }
            };
        }
    }

    @BeforeAll
    static void seedWorkspace() {
        JdbcTemplate db = TwoTenantDatabases.tenantA();
        db.update("""
                insert into app_user (id, email, full_name, status, created_at)
                values (?, 'whole-company-pm@example.test', 'Scope Manager', 'ACTIVE', now())
                on conflict (id) do nothing
                """, MANAGER);
        Long departmentId = db.queryForObject(
                "insert into department (name, public_id) values ('Scope Review IT', ?) returning department_id",
                Long.class,
                DEPARTMENT);
        db.update(
                "insert into project (department_id, jira_project_key, public_id) values (?, 'SCP', ?)",
                departmentId,
                PROJECT);
    }

    @Test
    void widensOnlyDepartmentTicketsWhenUseForWholeCompanyIsTrue_AC_016_3_E3() throws Exception {
        JdbcTemplate db = TwoTenantDatabases.tenantA();
        UUID departmentTicket = ticket(db, "PENDING_REVIEW", "DEPARTMENT");
        UUID companyTicket = ticket(db, "PENDING_REVIEW", "COMPANY");
        UUID projectTicket = ticket(db, "PENDING_REVIEW", "PROJECT");
        try {
            inAcme(approveJson(List.of(departmentTicket, companyTicket, projectTicket), ",\"useForWholeCompany\":true"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.count").value(3));

            assertThat(statusOf(db, departmentTicket)).isEqualTo("PUBLISHED");
            assertThat(statusOf(db, companyTicket)).isEqualTo("PUBLISHED");
            assertThat(statusOf(db, projectTicket)).isEqualTo("PUBLISHED");
            assertThat(scopeOf(db, departmentTicket)).isEqualTo("COMPANY");
            assertThat(scopeOf(db, companyTicket)).isEqualTo("COMPANY");
            assertThat(scopeOf(db, projectTicket)).isEqualTo("PROJECT");
        } finally {
            clean(db, departmentTicket, companyTicket, projectTicket);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"", ",\"useForWholeCompany\":false", ",\"useForWholeCompany\":null"})
    void leavesScopeUnchangedWhenUseForWholeCompanyIsFalseNullOrAbsent_AC_016_4_E4(String extra) throws Exception {
        JdbcTemplate db = TwoTenantDatabases.tenantA();
        UUID departmentTicket = ticket(db, "PENDING_REVIEW", "DEPARTMENT");
        try {
            inAcme(approveJson(List.of(departmentTicket), extra))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.count").value(1));

            assertThat(statusOf(db, departmentTicket)).isEqualTo("PUBLISHED");
            assertThat(scopeOf(db, departmentTicket)).isEqualTo("DEPARTMENT");
        } finally {
            clean(db, departmentTicket);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"\"true\"", "\"false\"", "1", "0"})
    void refusesNonBooleanUseForWholeCompanyWith400AndChangesNothing_AC_016_7_E4(String raw) throws Exception {
        JdbcTemplate db = TwoTenantDatabases.tenantA();
        UUID departmentTicket = ticket(db, "PENDING_REVIEW", "DEPARTMENT");
        try {
            inAcme(approveJson(List.of(departmentTicket), ",\"useForWholeCompany\":" + raw))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("MSG06"));

            assertThat(statusOf(db, departmentTicket)).isEqualTo("PENDING_REVIEW");
            assertThat(scopeOf(db, departmentTicket)).isEqualTo("DEPARTMENT");
            assertThat(db.queryForObject(
                            "select count(*) from ticket_decision where ticket_id = ?",
                            Integer.class,
                            departmentTicket))
                    .isZero();
        } finally {
            clean(db, departmentTicket);
        }
    }

    @Test
    void rollsBackScopeChangeWhenBatchContainsAStaleTicket_AC_016_3_E5() throws Exception {
        JdbcTemplate db = TwoTenantDatabases.tenantA();
        UUID pending = ticket(db, "PENDING_REVIEW", "DEPARTMENT");
        UUID stale = ticket(db, "REJECTED", "DEPARTMENT");
        try {
            inAcme(approveJson(List.of(pending, stale), ",\"useForWholeCompany\":true"))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("MSG06"));

            assertThat(statusOf(db, pending)).isEqualTo("PENDING_REVIEW");
            assertThat(scopeOf(db, pending)).isEqualTo("DEPARTMENT");
            assertThat(statusOf(db, stale)).isEqualTo("REJECTED");
            assertThat(scopeOf(db, stale)).isEqualTo("DEPARTMENT");
            assertThat(db.queryForObject(
                            "select count(*) from ticket_decision where ticket_id in (?, ?)",
                            Integer.class,
                            pending,
                            stale))
                    .isZero();
        } finally {
            clean(db, pending, stale);
        }
    }

    private ResultActions inAcme(RequestBuilder request) {
        return workspace.runIn(TwoTenantDatabases.ACME, () -> {
            try {
                return mvc.perform(request);
            } catch (Exception e) {
                throw new AssertionError(e);
            }
        });
    }

    private static RequestBuilder approveJson(List<UUID> ids, String extra) {
        String idList = ids.stream().map(id -> "\"" + id + "\"").collect(java.util.stream.Collectors.joining(","));
        return post("/api/v1/reviews/approve")
                .with(csrf())
                .contentType("application/json")
                .content("{\"ticketIds\":[" + idList + "]" + extra + "}");
    }

    private static UUID ticket(JdbcTemplate db, String status, String solutionScope) {
        return db.queryForObject("""
                insert into ticket (source_ticket_id, project_id, source, status, solution_scope, title, symptoms,
                                    root_cause, resolution_steps, scope)
                values (?, ?, 'SOLUTION_FORM', ?, ?, 'Scope test ticket', 'Symptoms', 'Root cause', 'Steps', 'Scope')
                returning ticket_id
                """, UUID.class, UUID.randomUUID().toString(), PROJECT, status, solutionScope);
    }

    private static String statusOf(JdbcTemplate db, UUID ticketId) {
        return db.queryForObject("select status from ticket where ticket_id = ?", String.class, ticketId);
    }

    private static String scopeOf(JdbcTemplate db, UUID ticketId) {
        return db.queryForObject("select solution_scope from ticket where ticket_id = ?", String.class, ticketId);
    }

    private static void clean(JdbcTemplate db, UUID... ids) {
        for (UUID id : ids) {
            db.update("delete from ticket_decision where ticket_id = ?", id);
            db.update("delete from ticket where ticket_id = ?", id);
        }
    }
}
