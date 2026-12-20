package vn.tsolve.ticket.assist;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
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

/** AC-013.12: Ticket Detail returns version, replacesTicketId, replacedByTicketId and visible versions oldest first. */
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
@WithTSolveUser(id = TicketVersionsDetailIT.MANAGER, roles = Role.PROJECT_MANAGER)
class TicketVersionsDetailIT {

    static final String MANAGER = "00000000-0037-4000-8000-000000000001";
    static final String WRITER_V1 = "00000000-0037-4000-8000-000000000002";
    static final String RESOLVER = "00000000-0037-4000-8000-000000000003";
    static final String DRAFT_AUTHOR = "00000000-0037-4000-8000-000000000004";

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
    private String sourceTicketId;

    @BeforeAll
    static void accounts() {
        JdbcTemplate db = TwoTenantDatabases.tenantA();
        for (String id : List.of(MANAGER, WRITER_V1, RESOLVER, DRAFT_AUTHOR)) {
            db.update("""
                    insert into app_user(id, email, full_name, status, created_at)
                    values (?, ?, 'Version reader', 'ACTIVE', now())
                    on conflict (id) do nothing
                    """, UUID.fromString(id), id + "@example.test");
            db.update("""
                    insert into user_role(user_id, role, assigned_at)
                    values (?, ?, now())
                    on conflict do nothing
                    """, UUID.fromString(id), id.equals(MANAGER) ? "PROJECT_MANAGER" : "TICKET_RESOLVER");
        }
    }

    @BeforeEach
    void fixture() {
        UUID department = UUID.randomUUID();
        long departmentKey = db.queryForObject(
                "insert into department(name, public_id) values (?, ?) returning department_id",
                Long.class,
                "Versions " + department,
                department);
        project = UUID.randomUUID();
        db.update(
                "insert into project(department_id, jira_project_key, public_id) values (?, ?, ?)",
                departmentKey,
                "V" + project.toString().substring(0, 12),
                project);
        db.update(
                "insert into project_membership(user_id, project_id, role_in_project) values (?, ?, 'PROJECT_MANAGER')",
                UUID.fromString(MANAGER),
                project);
        for (String member : List.of(WRITER_V1, RESOLVER, DRAFT_AUTHOR)) {
            db.update(
                    "insert into project_membership(user_id, project_id, role_in_project) values (?, ?, 'MEMBER')",
                    UUID.fromString(member),
                    project);
        }
        sourceTicketId = "VER-" + UUID.randomUUID();
    }

    @Test
    void returnsChainOldestFirstAndReplacementIdsForProjectManager_AC_013_12() throws Exception {
        UUID v1 = insertVersion(1, "UNPUBLISHED", "SOLUTION_FORM", "Alice Writer", UUID.fromString(WRITER_V1), null);
        UUID v2 = insertVersion(2, "PUBLISHED", "UPDATE", "Lan Manager", UUID.fromString(MANAGER), v1);
        UUID v3 = insertVersion(3, "DRAFT", "UPDATE", "Bob Updater", UUID.fromString(DRAFT_AUTHOR), v2);

        read(v1).andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(1))
                .andExpect(jsonPath("$.replacesTicketId").value(nullValue()))
                .andExpect(jsonPath("$.replacedByTicketId").value(v2.toString()))
                .andExpect(jsonPath("$.versions", hasSize(3)))
                .andExpect(jsonPath("$.versions[0].ticketId").value(v1.toString()))
                .andExpect(jsonPath("$.versions[0].version").value(1))
                .andExpect(jsonPath("$.versions[0].status").value("UNPUBLISHED"))
                .andExpect(jsonPath("$.versions[0].writer").value("Alice Writer"))
                .andExpect(jsonPath("$.versions[0].createdAt").isNotEmpty())
                .andExpect(jsonPath("$.versions[1].ticketId").value(v2.toString()))
                .andExpect(jsonPath("$.versions[1].version").value(2))
                .andExpect(jsonPath("$.versions[1].status").value("PUBLISHED"))
                .andExpect(jsonPath("$.versions[1].writer").value("Lan Manager"))
                .andExpect(jsonPath("$.versions[2].ticketId").value(v3.toString()))
                .andExpect(jsonPath("$.versions[2].version").value(3))
                .andExpect(jsonPath("$.versions[2].status").value("DRAFT"))
                .andExpect(jsonPath("$.versions[2].writer").value("Bob Updater"));

        read(v2).andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(2))
                .andExpect(jsonPath("$.replacesTicketId").value(v1.toString()))
                .andExpect(jsonPath("$.replacedByTicketId").value(nullValue()))
                .andExpect(jsonPath("$.versions", hasSize(3)));
    }

    @Test
    @WithTSolveUser(id = RESOLVER, roles = Role.TICKET_RESOLVER)
    void filtersOutVersionsTheResolverMayNotOpen_AC_013_12() throws Exception {
        UUID v1 = insertVersion(1, "UNPUBLISHED", "SOLUTION_FORM", "Alice Writer", UUID.fromString(WRITER_V1), null);
        UUID v2 = insertVersion(2, "PUBLISHED", "UPDATE", "Lan Manager", UUID.fromString(MANAGER), v1);
        insertVersion(3, "DRAFT", "UPDATE", "Bob Updater", UUID.fromString(DRAFT_AUTHOR), v2);

        read(v2).andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(2))
                .andExpect(jsonPath("$.versions", hasSize(1)))
                .andExpect(jsonPath("$.versions[0].ticketId").value(v2.toString()))
                .andExpect(jsonPath("$.versions[0].version").value(2));
    }

    @Test
    @WithTSolveUser(id = WRITER_V1, roles = Role.TICKET_RESOLVER)
    void includesOwnUnpublishedVersionButHidesAnotherUsersDraft_AC_013_12() throws Exception {
        UUID v1 = insertVersion(1, "UNPUBLISHED", "SOLUTION_FORM", "Alice Writer", UUID.fromString(WRITER_V1), null);
        UUID v2 = insertVersion(2, "PUBLISHED", "UPDATE", "Lan Manager", UUID.fromString(MANAGER), v1);
        insertVersion(3, "DRAFT", "UPDATE", "Bob Updater", UUID.fromString(DRAFT_AUTHOR), v2);

        read(v2).andExpect(status().isOk())
                .andExpect(jsonPath("$.versions", hasSize(2)))
                .andExpect(jsonPath("$.versions[0].ticketId").value(v1.toString()))
                .andExpect(jsonPath("$.versions[1].ticketId").value(v2.toString()));
    }

    @Test
    void doesNotMarkTicketReplacedByARejectedVersion_AC_013_12() throws Exception {
        UUID v1 = insertVersion(1, "NEEDS_UPDATE", "SOLUTION_FORM", "Alice Writer", UUID.fromString(WRITER_V1), null);
        insertVersion(2, "REJECTED", "UPDATE", "Bob Updater", UUID.fromString(DRAFT_AUTHOR), v1);

        read(v1).andExpect(status().isOk())
                .andExpect(jsonPath("$.replacedByTicketId").value(nullValue()))
                .andExpect(jsonPath("$.versions", hasSize(2)));
    }

    @Test
    @WithTSolveUser(id = DRAFT_AUTHOR, roles = Role.TICKET_RESOLVER)
    void returnsTheProjectManagersNameAndCommentOnAVersionInChangesRequested_AC_013_18() throws Exception {
        UUID v1 = insertVersion(1, "UNPUBLISHED", "SOLUTION_FORM", "Alice Writer", UUID.fromString(WRITER_V1), null);
        UUID v2 = insertVersion(2, "CHANGES_REQUESTED", "UPDATE", "Bob Updater", UUID.fromString(DRAFT_AUTHOR), v1);
        db.update("update ticket set change_request_comment = 'Add the token step' where ticket_id = ?", v2);
        db.update("update app_user set full_name = 'Lan Manager' where id = ?", UUID.fromString(MANAGER));
        db.update("""
                insert into ticket_decision(ticket_id, reviewer_id, decision, feedback, decided_at)
                values (?, ?, 'CHANGES_REQUESTED', 'Add the token step', now())
                """, v2, UUID.fromString(MANAGER));

        read(v2).andExpect(status().isOk())
                .andExpect(jsonPath("$.lastReviewComment").value("Add the token step"))
                .andExpect(jsonPath("$.lastReviewerName").value("Lan Manager"));
    }

    private UUID insertVersion(
            int version, String status, String source, String writer, UUID writerId, UUID replacesTicketId) {
        return db.queryForObject(
                """
                insert into ticket(source_ticket_id, project_id, source, status, title, writer, writer_id,
                                   root_cause, resolution_steps, version, replaces_ticket_id)
                values (?, ?, ?, ?, 'Version title', ?, ?, 'Root cause', 'Steps', ?, ?)
                returning ticket_id
                """, UUID.class, sourceTicketId, project, source, status, writer, writerId, version, replacesTicketId);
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
