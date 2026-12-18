package vn.tsolve.ticket.assist;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import vn.tsolve.common.audit.AuditService;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.WithTSolveUser;
import vn.tsolve.identity.TwoTenantDatabases;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.ticket.service.ProjectAccess;

/** AC-011.5: Ticket Detail includes solutionScope; AC-008.1 (09/12): a COMPANY Solution opens from any Department. */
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
@WithTSolveUser(id = SolutionScopeDetailIT.READER, roles = Role.TICKET_RESOLVER)
class SolutionScopeDetailIT {

    static final String READER = "00000000-0514-4000-8000-000000000001";
    static final String OUTSIDER = "00000000-0514-4000-8000-000000000002";

    @MockBean
    private AuditService audit;

    @MockBean
    private ProjectAccess importAccess;

    @Autowired
    private MockMvc mvc;

    @Autowired
    private TenantScope scope;

    private final JdbcTemplate db = TwoTenantDatabases.tenantA();
    private UUID project;

    @BeforeAll
    static void accounts() {
        JdbcTemplate db = TwoTenantDatabases.tenantA();
        for (String id : List.of(READER, OUTSIDER)) {
            db.update("""
                    insert into app_user(id, email, full_name, status, created_at)
                    values (?, ?, 'Scope reader', 'ACTIVE', now())
                    on conflict (id) do nothing
                    """, UUID.fromString(id), id + "@example.test");
            db.update("""
                    insert into user_role(user_id, role, assigned_at)
                    values (?, 'TICKET_RESOLVER', now())
                    on conflict do nothing
                    """, UUID.fromString(id));
        }
    }

    @BeforeEach
    void placement() {
        UUID department = UUID.randomUUID();
        long departmentKey = db.queryForObject(
                "insert into department(name, public_id) values (?, ?) returning department_id",
                Long.class,
                "Scope " + department,
                department);
        project = UUID.randomUUID();
        db.update(
                "insert into project(department_id, jira_project_key, public_id) values (?, ?, ?)",
                departmentKey,
                "S" + project.toString().substring(0, 12),
                project);
        db.update(
                "insert into project_membership(user_id, project_id, role_in_project) values (?, ?, 'MEMBER')",
                UUID.fromString(READER),
                project);
    }

    @Test
    void returnsSolutionScopeInTicketDetailForAllThreeScopes_AC_011_5() throws Exception {
        for (String solutionScope : List.of("DEPARTMENT", "COMPANY", "PROJECT")) {
            UUID ticketId = insertTicket(solutionScope);
            read(ticketId)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.solutionScope").value(solutionScope));
        }
    }

    @Test
    @WithTSolveUser(id = OUTSIDER, roles = Role.TICKET_RESOLVER)
    void opensCompanyScopeTicketDetailOutsideItsDepartment_AC_011_5_AC_008_1() throws Exception {
        UUID companyTicket = insertTicket("COMPANY");
        read(companyTicket)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.solutionScope").value("COMPANY"));
    }

    private UUID insertTicket(String solutionScope) {
        return db.queryForObject("""
                insert into ticket(source_ticket_id, project_id, source, status, title,
                                   root_cause, resolution_steps, solution_scope)
                values (?, ?, 'JIRA_IMPORT', 'PUBLISHED', 'Scope title', 'Root cause', 'Steps', ?)
                returning ticket_id
                """, UUID.class, "SCPD-" + UUID.randomUUID(), project, solutionScope);
    }

    private ResultActions read(UUID ticketId) throws Exception {
        return scope.runIn(TwoTenantDatabases.ACME, () -> {
            try {
                return mvc.perform(get("/api/v1/tickets/{ticketId}", ticketId));
            } catch (Exception error) {
                throw new RuntimeException(error);
            }
        });
    }
}
