package vn.tsolve.ticket.assist;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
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

/** Re-publish refuses a replaced Ticket and one with an open new version (AC-009.2, AC-009.3, AC-013.9). */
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
@WithTSolveUser(id = RepublishReplacedIT.MANAGER, roles = Role.PROJECT_MANAGER)
class RepublishReplacedIT {

    static final String MANAGER = "00000000-0036-4000-8000-000000000012";
    private static final UUID MANAGER_ID = UUID.fromString(MANAGER);

    @Autowired
    private MockMvc mvc;

    @Autowired
    private TenantScope scope;

    private final JdbcTemplate db = TwoTenantDatabases.tenantA();
    private UUID project;

    @BeforeAll
    static void accounts() {
        JdbcTemplate db = TwoTenantDatabases.tenantA();
        db.update(
                "insert into app_user(id, email, full_name, status, created_at) values (?, ?, 'Lan Manager', 'ACTIVE', now())",
                MANAGER_ID,
                MANAGER + "@example.test");
        db.update("insert into user_role(user_id, role, assigned_at) values (?, 'PROJECT_MANAGER', now())", MANAGER_ID);
    }

    @BeforeEach
    void fixture() {
        Long departmentKey = db.queryForObject(
                "insert into department(name) values (?) returning department_id",
                Long.class,
                "Republish IT " + UUID.randomUUID());
        project = UUID.randomUUID();
        db.update(
                "insert into project(department_id, jira_project_key, public_id) values (?, ?, ?)",
                departmentKey,
                "P" + project.toString().substring(0, 12),
                project);
        db.update(
                "insert into project_membership(user_id, project_id, role_in_project) values (?, ?, 'PROJECT_MANAGER')",
                MANAGER_ID,
                project);
    }

    @Test
    void keepsAReplacedTicketUnpublishedForGoodWhenItsNewVersionIsPublished_AC_009_2_AC_013_9() throws Exception {
        UUID old = ticket("KAN-9-1", 1, "UNPUBLISHED", null);
        ticket("KAN-9-1", 2, "PUBLISHED", old);

        republish(old)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MSG06"));

        assertThat(statusOf(old)).isEqualTo("UNPUBLISHED");
        assertThat(db.queryForObject("select count(*) from ticket_decision where ticket_id = ?", Integer.class, old))
                .isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {"DRAFT", "PENDING_REVIEW", "CHANGES_REQUESTED", "EXPIRED"})
    void refusesATicketWithAnOpenNewVersion_AC_009_2(String openStatus) throws Exception {
        UUID old = ticket("KAN-9-2-" + openStatus, 1, "UNPUBLISHED", null);
        ticket("KAN-9-2-" + openStatus, 2, openStatus, old);

        republish(old)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MSG06"));

        assertThat(statusOf(old)).isEqualTo("UNPUBLISHED");
    }

    @Test
    void refusesTheWholeRequestAndChangesNoTicketWhenOneIsReplaced_AC_009_2_AC_009_3() throws Exception {
        UUID old = ticket("KAN-9-3", 1, "UNPUBLISHED", null);
        ticket("KAN-9-3", 2, "PUBLISHED", old);
        UUID plain = ticket("KAN-9-4", 1, "UNPUBLISHED", null);

        republish(old, plain).andExpect(status().isConflict());

        assertThat(statusOf(plain)).isEqualTo("UNPUBLISHED");
        assertThat(statusOf(old)).isEqualTo("UNPUBLISHED");
    }

    @Test
    void stillRepublishesAnUnpublishedTicketWithNoNewerVersionOrOnlyARejectedOne_AC_009_2() throws Exception {
        UUID plain = ticket("KAN-9-5", 1, "UNPUBLISHED", null);
        UUID rejectedOld = ticket("KAN-9-6", 1, "UNPUBLISHED", null);
        ticket("KAN-9-6", 2, "REJECTED", rejectedOld);

        republish(plain, rejectedOld)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.count").value(2));

        assertThat(statusOf(plain)).isEqualTo("PUBLISHED");
        assertThat(statusOf(rejectedOld)).isEqualTo("PUBLISHED");
    }

    private UUID ticket(String sourceId, int version, String status, UUID replaces) {
        return db.queryForObject(
                """
                insert into ticket(source_ticket_id, project_id, source, status, title, root_cause, resolution_steps,
                                   version, replaces_ticket_id)
                values (?, ?, ?, ?, 'Login restored', 'Token', 'Refresh token', ?, ?)
                returning ticket_id
                """, UUID.class, sourceId, project, version == 1 ? "MANUAL" : "UPDATE", status, version, replaces);
    }

    private ResultActions republish(UUID... ids) {
        StringBuilder body = new StringBuilder("{\"ticketIds\":[");
        for (int i = 0; i < ids.length; i++) {
            body.append(i == 0 ? "" : ",").append('"').append(ids[i]).append('"');
        }
        body.append("]}");
        return scope.runIn(TwoTenantDatabases.ACME, () -> {
            try {
                return mvc.perform(post("/api/v1/reviews/republish")
                        .with(csrf())
                        .contentType("application/json")
                        .content(body.toString()));
            } catch (Exception error) {
                throw new AssertionError(error);
            }
        });
    }

    private String statusOf(UUID id) {
        return db.queryForObject("select status from ticket where ticket_id = ?", String.class, id);
    }
}
