package vn.tsolve.project;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.WithTSolveUser;
import vn.tsolve.identity.TwoTenantDatabases;
import vn.tsolve.identity.signin.port.TenantScope;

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
@WithTSolveUser(id = "00000000-0000-0080-0000-000000000401", roles = Role.PROJECT_MANAGER)
class ProjectMembersIT {
    private static final String FIXTURE = "@kan128-fixture.test";
    private static final UUID DEPARTMENT = new UUID(128, 101);
    private static final UUID PROJECT = new UUID(128, 301);
    private static final UUID REMOVED = new UUID(128, 302);
    private static final UUID OTHER = new UUID(128, 303);
    private static final UUID PM = UUID.fromString("00000000-0000-0080-0000-000000000401");
    private static final String PM_ID = "00000000-0000-0080-0000-000000000401";
    private static final UUID OTHER_PM = UUID.fromString("00000000-0000-0080-0000-000000000402");
    private static final String OTHER_PM_ID = "00000000-0000-0080-0000-000000000402";
    private static final UUID ALICE = UUID.fromString("00000000-0000-0080-0000-000000000403");
    private static final String ALICE_ID = "00000000-0000-0080-0000-000000000403";
    private static final UUID NAMELESS_MEMBER = new UUID(128, 404);
    private static final UUID BOB = new UUID(128, 405);
    private static final UUID ADMIN_USER = UUID.fromString("00000000-0000-0080-0000-000000000413");
    private static final String ADMIN_ID = "00000000-0000-0080-0000-000000000413";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private TenantScope scope;

    @Autowired
    private ObjectMapper mapper;

    private final JdbcTemplate db = TwoTenantDatabases.tenantA();

    @BeforeEach
    void seed() {
        for (JdbcTemplate tenant : List.of(TwoTenantDatabases.tenantA(), TwoTenantDatabases.tenantB())) {
            new TransactionTemplate(new DataSourceTransactionManager(tenant.getDataSource()))
                    .executeWithoutResult(tx -> {
                        tenant.execute("ALTER TABLE audit_log_entry DISABLE TRIGGER audit_log_entry_no_update_delete");
                        tenant.update(
                                "DELETE FROM audit_log_entry WHERE target_id IN (?,?,?)", PROJECT, REMOVED, OTHER);
                        tenant.execute("ALTER TABLE audit_log_entry ENABLE TRIGGER audit_log_entry_no_update_delete");
                    });
            tenant.update("DELETE FROM ticket WHERE project_id IN (?,?,?)", PROJECT, REMOVED, OTHER);
            tenant.update("DELETE FROM app_user WHERE email LIKE ?", "%" + FIXTURE);
            tenant.update("DELETE FROM project_membership WHERE project_id IN (?,?,?)", PROJECT, REMOVED, OTHER);
            tenant.update("DELETE FROM project WHERE public_id IN (?,?,?)", PROJECT, REMOVED, OTHER);
            tenant.update("DELETE FROM department WHERE public_id = ?", DEPARTMENT);
        }
        db.update("INSERT INTO department(public_id,name,status) VALUES (?,?,'ACTIVE')", DEPARTMENT, "KAN128 Dept");
        project(PROJECT, "K128A", "ACTIVE");
        project(REMOVED, "K128B", "REMOVED");
        project(OTHER, "K128C", "ACTIVE");
        user(db, PM, "Zed Manager", "pm", "ACTIVE", "PROJECT_MANAGER");
        user(db, OTHER_PM, "Other Manager", "other-pm", "ACTIVE", "PROJECT_MANAGER");
        user(db, ALICE, "alice Member", "alice", "ACTIVE", "TICKET_RESOLVER");
        user(db, NAMELESS_MEMBER, null, "nameless-member", "ACTIVE", "TICKET_RESOLVER");
        user(db, BOB, "Bob Member", "bob", "ACTIVE", "TICKET_RESOLVER");
        user(db, ADMIN_USER, "Ada Admin", "admin", "ACTIVE", "ADMIN");
        membership(PM, PROJECT, "PROJECT_MANAGER");
        membership(PM, REMOVED, "PROJECT_MANAGER");
        membership(OTHER_PM, OTHER, "PROJECT_MANAGER");
        membership(ALICE, PROJECT, "MEMBER");
        membership(NAMELESS_MEMBER, PROJECT, "MEMBER");
        membership(BOB, PROJECT, "MEMBER");
    }

    @Test
    void returnsProjectHeader_AC_001_1() throws Exception {
        perform(get("/api/v1/projects/" + PROJECT))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(PROJECT.toString()))
                .andExpect(jsonPath("$.jiraProjectKey").value("K128A"))
                .andExpect(jsonPath("$.departmentName").value("KAN128 Dept"))
                .andExpect(jsonPath("$.projectManagers[0]").value("Zed Manager"))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.state").value("ACTIVE"))
                .andExpect(jsonPath("$.waitingReason").isEmpty());
        perform(get("/api/v1/projects/" + REMOVED))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REMOVED"))
                .andExpect(jsonPath("$.state").value("REMOVED"));
    }

    @Test
    @WithTSolveUser(id = ADMIN_ID, roles = Role.ADMIN)
    void allowsActiveAdminToReadProjectDetailAndMembers_AC_001_1_AC_001_2() throws Exception {
        perform(get("/api/v1/projects/" + PROJECT))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(PROJECT.toString()))
                .andExpect(jsonPath("$.projectManagers[0]").value("Zed Manager"))
                .andExpect(jsonPath("$.state").value("ACTIVE"));
        perform(get("/api/v1/projects/" + PROJECT + "/members"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(4));
    }

    @Test
    @WithTSolveUser(id = ADMIN_ID, roles = Role.ADMIN)
    void refusesDeactivatedAdminOnProjectDetailAndMembers_AC_001_3() throws Exception {
        db.update("UPDATE app_user SET status = 'DEACTIVATED' WHERE id = ?", ADMIN_USER);
        perform(get("/api/v1/projects/" + PROJECT))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MSG08"));
        perform(get("/api/v1/projects/" + PROJECT + "/members"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MSG08"));
    }

    @Test
    @WithTSolveUser(id = ADMIN_ID, roles = Role.ADMIN)
    void returnsWaitingStateAndReasonWhenDepartmentIsNull_AC_001_1() throws Exception {
        db.update("UPDATE project SET department_id = NULL WHERE public_id = ?", PROJECT);
        perform(get("/api/v1/projects/" + PROJECT))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.departmentName").isEmpty())
                .andExpect(jsonPath("$.state").value("WAITING_TO_COMPLETE"))
                .andExpect(jsonPath("$.waitingReason.code").value("PROJECT_MANAGER_WITHOUT_DEPARTMENT"))
                .andExpect(jsonPath("$.waitingReason.people[0].fullName").value("Zed Manager"));
    }

    @Test
    @WithTSolveUser(id = ADMIN_ID, roles = Role.ADMIN)
    void answersNotFoundForAdminOnUnknownProject_AC_001_4() throws Exception {
        UUID unknown = UUID.randomUUID();
        perform(get("/api/v1/projects/" + unknown)).andExpect(status().isNotFound());
        perform(get("/api/v1/projects/" + unknown + "/members")).andExpect(status().isNotFound());
    }

    @Test
    void listsManagerFirstThenMembersByNameIgnoringCaseNamelessLast_AC_001_2() throws Exception {
        JsonNode body =
                json(perform(get("/api/v1/projects/" + PROJECT + "/members")).andExpect(status().isOk()));
        assertThat(ids(body, "userId")).containsExactly(PM, ALICE, BOB, NAMELESS_MEMBER);
        JsonNode manager = body.get(0);
        assertThat(manager.get("fullName").asText()).isEqualTo("Zed Manager");
        assertThat(manager.get("email").asText()).isEqualTo("pm" + FIXTURE);
        assertThat(manager.get("role").asText()).isEqualTo("PROJECT_MANAGER");
        assertThat(Instant.parse(manager.get("dateAdded").asText())).isNotNull();
        assertThat(body.get(1).get("role").asText()).isEqualTo("MEMBER");
        assertThat(body.get(3).get("fullName").isNull()).isTrue();
    }

    @Test
    @WithTSolveUser(
            id = ALICE_ID,
            roles = {Role.PROJECT_MANAGER, Role.TICKET_RESOLVER})
    void refusesMemberOfTheProject_AC_001_3() throws Exception {
        // Design E1: a MEMBER of the Project, even one whose session carries the Project Manager role.
        expectForbiddenEverywhere(PROJECT);
    }

    @Test
    @WithTSolveUser(id = OTHER_PM_ID, roles = Role.PROJECT_MANAGER)
    void refusesManagerOfAnotherProjectInSameDepartment_AC_001_3() throws Exception {
        // Design E2.
        expectForbiddenEverywhere(PROJECT);
    }

    @Test
    void refusesDeactivatedManagerOrManagerWithoutRole_AC_001_3() throws Exception {
        // Design E3: the membership row is left behind.
        db.update("UPDATE app_user SET status = 'DEACTIVATED' WHERE id = ?", PM);
        expectForbiddenEverywhere(PROJECT);
        db.update("UPDATE app_user SET status = 'ACTIVE' WHERE id = ?", PM);
        db.update("DELETE FROM project_membership WHERE user_id = ? AND project_id = ?", PM, PROJECT);
        perform(get("/api/v1/projects/" + PROJECT)).andExpect(status().isForbidden());
        perform(get("/api/v1/projects/" + PROJECT + "/members")).andExpect(status().isForbidden());
    }

    @Test
    @WithTSolveUser(id = PM_ID, roles = Role.TICKET_RESOLVER)
    void refusesCallerWithoutProjectManagerRole_AC_001_3() throws Exception {
        expectForbiddenEverywhere(PROJECT);
    }

    @Test
    void answersNotFoundForUnknownProject_AC_001_4() throws Exception {
        // Design E11: unknown id → 404; malformed id → 400 from the framework.
        UUID unknown = UUID.randomUUID();
        perform(get("/api/v1/projects/" + unknown)).andExpect(status().isNotFound());
        perform(get("/api/v1/projects/" + unknown + "/members")).andExpect(status().isNotFound());
        perform(get("/api/v1/projects/not-a-uuid/members")).andExpect(status().isBadRequest());
        assertThat(memberCount(unknown)).isZero();
    }

    private void expectForbiddenEverywhere(UUID project) throws Exception {
        perform(get("/api/v1/projects/" + project))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MSG08"))
                .andExpect(jsonPath("$.jiraProjectKey").doesNotExist());
        perform(get("/api/v1/projects/" + project + "/members"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$[0]").doesNotExist());
        assertThat(memberCount(project)).isEqualTo(4);
        assertThat(auditCount(project)).isZero();
    }

    private ResultActions perform(MockHttpServletRequestBuilder request) {
        return scope.runIn(TwoTenantDatabases.ACME, () -> {
            try {
                return mvc.perform(request);
            } catch (Exception e) {
                throw new AssertionError(e);
            }
        });
    }

    private JsonNode json(ResultActions result) throws Exception {
        return mapper.readTree(result.andReturn().getResponse().getContentAsString());
    }

    private static List<UUID> ids(JsonNode body, String field) {
        List<UUID> ids = new ArrayList<>();
        body.forEach(node -> ids.add(UUID.fromString(node.get(field).asText())));
        return ids;
    }

    private int memberCount(UUID project) {
        return db.queryForObject(
                "SELECT count(*) FROM project_membership WHERE project_id = ?", Integer.class, project);
    }

    private int auditCount(UUID project) {
        return db.queryForObject("SELECT count(*) FROM audit_log_entry WHERE target_id = ?", Integer.class, project);
    }

    private void project(UUID id, String key, String status) {
        db.update(
                "INSERT INTO project(public_id,department_id,jira_project_key,status) SELECT ?,department_id,?,? FROM"
                        + " department WHERE public_id = ?",
                id,
                key,
                status,
                DEPARTMENT);
    }

    private static void user(JdbcTemplate db, UUID id, String fullName, String email, String status, String... roles) {
        db.update(
                "INSERT INTO app_user(id,email,full_name,status,created_at) VALUES (?,?,?,?,now())",
                id,
                email + FIXTURE,
                fullName,
                status);
        for (String role : roles) {
            db.update("INSERT INTO user_role(user_id,role,assigned_at) VALUES (?,?,now())", id, role);
        }
    }

    private void membership(UUID account, UUID project, String role) {
        db.update(
                "INSERT INTO project_membership(user_id,project_id,role_in_project) VALUES (?,?,?)",
                account,
                project,
                role);
    }
}
