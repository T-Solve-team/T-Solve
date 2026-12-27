package vn.tsolve.project;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Connection;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.common.tenant.ThreadLocalTenantContext;
import vn.tsolve.identity.TwoTenantDatabases;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.project.ProjectApiITConfiguration.FakeJiraSyncRequests;

/** Members chosen in T-Solve: project-integration STORY-023 and identity STORY-017 on a real database. */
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
@Import(ProjectApiITConfiguration.class)
class ProjectMemberChangesIT {
    private static final String FIXTURE = "@kan675-fixture.test";
    private static final UUID PROJECT = new UUID(675, 101);
    private static final UUID OTHER_PROJECT = new UUID(675, 102);
    private static final UUID ADMIN = new UUID(675, 201);
    private static final UUID MANAGER = new UUID(675, 202);
    private static final UUID LINKED = new UUID(675, 203);
    private static final UUID UNLINKED = new UUID(675, 204);
    private static final UUID NAMELESS = new UUID(675, 205);
    private static final UUID INACTIVE = new UUID(675, 206);

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper mapper;

    @Autowired
    private TenantScope scope;

    @Autowired
    private ThreadLocalTenantContext tenants;

    @Autowired
    private FakeJiraSyncRequests syncRequests;

    private final JdbcTemplate db = TwoTenantDatabases.tenantA();

    @BeforeEach
    void seed() {
        cleanUp();
        syncRequests.reset();
        project(PROJECT, "K675A");
        project(OTHER_PROJECT, "K675B");
        user(ADMIN, "Kan Admin", "admin", "ACTIVE", "ADMIN");
        user(MANAGER, "Kan Manager", "manager", "ACTIVE", "PROJECT_MANAGER");
        user(LINKED, "Kan Bob 50%_done", "bob", "ACTIVE", "KNOWLEDGE_MANAGER");
        user(UNLINKED, "kan alice", "alice", "ACTIVE");
        user(NAMELESS, null, "nameless", "ACTIVE");
        user(INACTIVE, "Kan Gone", "gone", "DEACTIVATED");
        membership(MANAGER, PROJECT, "PROJECT_MANAGER");
        for (UUID account : List.of(LINKED, NAMELESS, INACTIVE)) {
            db.update(
                    "INSERT INTO jira_account_links(tracker_account_id, account_id, linked_at) VALUES (?, ?, now())",
                    "jira-" + account,
                    account);
        }
    }

    @AfterEach
    void cleanUp() {
        new TransactionTemplate(new DataSourceTransactionManager(db.getDataSource())).executeWithoutResult(tx -> {
            db.execute("ALTER TABLE audit_log_entry DISABLE TRIGGER audit_log_entry_no_update_delete");
            db.update("DELETE FROM audit_log_entry WHERE target_id IN (?, ?)", PROJECT, OTHER_PROJECT);
            db.execute("ALTER TABLE audit_log_entry ENABLE TRIGGER audit_log_entry_no_update_delete");
        });
        db.update("DELETE FROM jira_role_mapping");
        db.update("DELETE FROM notification WHERE recipient_account_id = ?", MANAGER);
        db.update("DELETE FROM project_handover_pending WHERE project_id IN (?, ?)", PROJECT, OTHER_PROJECT);
        db.update("DELETE FROM project_membership WHERE project_id IN (?, ?)", PROJECT, OTHER_PROJECT);
        db.update("DELETE FROM project WHERE public_id IN (?, ?)", PROJECT, OTHER_PROJECT);
        db.update(
                "DELETE FROM jira_account_links WHERE account_id IN (SELECT id FROM app_user WHERE email LIKE ?)",
                "%" + FIXTURE);
        db.update("DELETE FROM app_user WHERE email LIKE ?", "%" + FIXTURE);
    }

    @Test
    void listsActiveNonMembersByNameAndOnlyLinkedOnesForAResolver_AC_023_1_AC_023_2_AC_017_2() throws Exception {
        assertThat(candidates("PROJECT_MANAGER", FIXTURE)).containsExactly(ADMIN, UNLINKED, LINKED, NAMELESS);
        assertThat(candidates("MEMBER", FIXTURE)).containsExactly(LINKED, NAMELESS);
        assertThat(candidates("PROJECT_MANAGER", "  KAN ALICE ")).containsExactly(UNLINKED);
        // Matched literally: % and _ are not wildcards.
        assertThat(candidates("PROJECT_MANAGER", "50%_d")).containsExactly(LINKED);
        assertThat(candidates("PROJECT_MANAGER", "kan_bob")).isEmpty();
    }

    @Test
    void addsMembersWithTheirRoleAndOneAuditEntry_AC_023_4_AC_023_9_AC_023_13_AC_017_5() throws Exception {
        perform(ADMIN, Role.ADMIN, add("MEMBER", LINKED, NAMELESS))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].userId").value(MANAGER.toString()))
                .andExpect(jsonPath("$[1].userId").value(LINKED.toString()))
                .andExpect(jsonPath("$[1].role").value("MEMBER"));

        assertThat(roles(LINKED)).containsExactly("KNOWLEDGE_MANAGER", "TICKET_RESOLVER");
        assertThat(roles(NAMELESS)).containsExactly("TICKET_RESOLVER");
        JsonNode detail = audit("PROJECT_MEMBER_CHANGE");
        assertThat(detail.get("role").asText()).isEqualTo("MEMBER");
        assertThat(detail.get("added")).hasSize(2);
        assertThat(syncRequests.callCount()).isZero();
    }

    @Test
    void addsNobodyWhenOneIsNotACandidate_AC_023_6_AC_017_4() throws Exception {
        for (UUID other : List.of(UNLINKED, INACTIVE, MANAGER, UUID.randomUUID())) {
            perform(ADMIN, Role.ADMIN, add("MEMBER", LINKED, other))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("MSG06"));
        }
        assertThat(members()).containsExactly(MANAGER);
        assertThat(roles(LINKED)).containsExactly("KNOWLEDGE_MANAGER");
        assertThat(auditCount()).isZero();
    }

    @Test
    void removesAResolverAndKeepsTheRoleWhileAnotherProjectNeedsIt_AC_023_7_AC_023_9() throws Exception {
        membership(LINKED, PROJECT, "MEMBER");
        membership(LINKED, OTHER_PROJECT, "MEMBER");
        db.update("INSERT INTO user_role(user_id, role, assigned_at) VALUES (?, 'TICKET_RESOLVER', now())", LINKED);

        perform(MANAGER, Role.PROJECT_MANAGER, remove(PROJECT, LINKED))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));
        assertThat(roles(LINKED)).containsExactly("KNOWLEDGE_MANAGER", "TICKET_RESOLVER");
        assertThat(audit("PROJECT_MEMBER_CHANGE").get("removed").get(0).asText())
                .isEqualTo(LINKED.toString());

        perform(ADMIN, Role.ADMIN, remove(OTHER_PROJECT, LINKED)).andExpect(status().isOk());
        assertThat(roles(LINKED)).containsExactly("KNOWLEDGE_MANAGER");

        perform(ADMIN, Role.ADMIN, remove(PROJECT, LINKED))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MSG06"));
    }

    @Test
    void keepsTheOnlyProjectManagerThenHandsOverWhenAnotherExists_AC_023_8_AC_023_15_AC_017_6() throws Exception {
        perform(ADMIN, Role.ADMIN, remove(PROJECT, MANAGER))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MSG_NEW_PI_12"))
                .andExpect(jsonPath("$.params.project_key").value("K675A"));
        assertThat(members()).containsExactly(MANAGER);

        perform(ADMIN, Role.ADMIN, add("PROJECT_MANAGER", UNLINKED)).andExpect(status().isCreated());
        assertThat(syncRequests.callCount()).isEqualTo(1);
        perform(ADMIN, Role.ADMIN, remove(PROJECT, MANAGER)).andExpect(status().isOk());

        assertThat(syncRequests.callCount()).isEqualTo(2);
        assertThat(members()).containsExactly(UNLINKED);
        assertThat(roles(MANAGER)).isEmpty();
        assertThat(roles(UNLINKED)).containsExactly("PROJECT_MANAGER");
        assertThat(db.queryForList(
                        "SELECT previous_account_id FROM project_handover_pending WHERE project_id = ?",
                        UUID.class,
                        PROJECT))
                .containsExactly(MANAGER);
    }

    @Test
    void aProjectManagerCannotTouchTheRoleProjectManager_AC_023_10() throws Exception {
        perform(MANAGER, Role.PROJECT_MANAGER, add("PROJECT_MANAGER", UNLINKED))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MSG08"));
        perform(MANAGER, Role.PROJECT_MANAGER, remove(PROJECT, MANAGER))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MSG08"));
        assertThat(members()).containsExactly(MANAGER);
        assertThat(auditCount()).isZero();
    }

    @Test
    void clearsTheDefaultResolverInTheSameTransaction_AC_023_14() throws Exception {
        membership(LINKED, PROJECT, "MEMBER");
        db.update("UPDATE project SET default_resolver_id = ? WHERE public_id = ?", LINKED, PROJECT);

        // The notification reads the real TenantContext, which the routing TenantScope of the tests does not bind.
        try (var bound = tenants.bindRequest(TwoTenantDatabases.ACME)) {
            perform(ADMIN, Role.ADMIN, remove(PROJECT, LINKED)).andExpect(status().isOk());
        }

        assertThat(db.queryForObject(
                        "SELECT default_resolver_id FROM project WHERE public_id = ?", UUID.class, PROJECT))
                .isNull();
        assertThat(audit("TRACKER_CONFIGURATION_CHANGE").get("operation").asText())
                .isEqualTo("DEFAULT_RESOLVER_CLEARED");
        assertThat(db.queryForList(
                        "SELECT type FROM notification WHERE recipient_account_id = ?", String.class, MANAGER))
                .containsExactly("DEFAULT_RESOLVER_CLEARED");
    }

    @Test
    void refusesChangesWhileAJiraRoleIsMappedAndNamesTheSource_AC_023_11_AC_017_1() throws Exception {
        perform(ADMIN, Role.ADMIN, get("/api/v1/projects/" + PROJECT))
                .andExpect(jsonPath("$.membersSource").value("T_SOLVE"));
        mapRole(db);
        perform(ADMIN, Role.ADMIN, get("/api/v1/projects/" + PROJECT))
                .andExpect(jsonPath("$.membersSource").value("JIRA"));
        perform(ADMIN, Role.ADMIN, add("MEMBER", LINKED))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MSG_NEW_PI_13"));
        perform(ADMIN, Role.ADMIN, remove(PROJECT, MANAGER))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MSG_NEW_PI_13"));
        assertThat(members()).containsExactly(MANAGER);
    }

    @Test
    void waitsForAMappingSavedAtTheSameTime_AC_023_11_AC_017_3() throws Exception {
        try (Connection holder = db.getDataSource().getConnection();
                var executor = Executors.newSingleThreadExecutor()) {
            holder.setAutoCommit(false);
            try (var statement = holder.createStatement()) {
                statement.execute("SELECT pg_advisory_xact_lock(110, 7)");
                statement.execute("INSERT INTO jira_role_mapping(jira_id, jira_name, project_role)"
                        + " VALUES ('k675', 'Members', 'RESOLVER')");
            }
            Future<MockHttpServletResponse> waiting =
                    executor.submit(() -> perform(ADMIN, Role.ADMIN, add("MEMBER", LINKED))
                            .andReturn()
                            .getResponse());
            ProjectApiITConfiguration.awaitBlockedBy(db, holder);
            holder.commit();

            MockHttpServletResponse response = waiting.get(10, TimeUnit.SECONDS);
            assertThat(response.getStatus()).isEqualTo(409);
            assertThat(mapper.readTree(response.getContentAsString())
                            .get("code")
                            .asText())
                    .isEqualTo("MSG_NEW_PI_13");
        }
        assertThat(members()).containsExactly(MANAGER);
    }

    @Test
    void refusesChangesOfARemovedProject_AC_023_12() throws Exception {
        db.update("UPDATE project SET status = 'REMOVED' WHERE public_id = ?", PROJECT);
        perform(ADMIN, Role.ADMIN, add("MEMBER", LINKED))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MSG06"));
        perform(ADMIN, Role.ADMIN, remove(PROJECT, MANAGER))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MSG06"));
        assertThat(members()).containsExactly(MANAGER);
    }

    private List<UUID> candidates(String role, String q) throws Exception {
        JsonNode body = mapper.readTree(perform(
                        ADMIN,
                        Role.ADMIN,
                        get("/api/v1/projects/" + PROJECT + "/member-candidates")
                                .param("role", role)
                                .param("q", q))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString());
        List<UUID> ids = new ArrayList<>();
        body.forEach(row -> ids.add(UUID.fromString(row.get("userId").asText())));
        return ids;
    }

    private static MockHttpServletRequestBuilder add(String role, UUID... accounts) {
        StringBuilder ids = new StringBuilder();
        for (UUID account : accounts) {
            ids.append(ids.isEmpty() ? "" : ",").append('"').append(account).append('"');
        }
        return post("/api/v1/projects/" + PROJECT + "/members")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"role\":\"" + role + "\",\"userIds\":[" + ids + "]}");
    }

    private static MockHttpServletRequestBuilder remove(UUID project, UUID account) {
        return delete("/api/v1/projects/" + project + "/members/" + account).with(csrf());
    }

    private ResultActions perform(UUID caller, Role role, MockHttpServletRequestBuilder request) {
        TSolveUser user = new TSolveUser(caller, caller + FIXTURE, "Caller", Set.of(role));
        var token = UsernamePasswordAuthenticationToken.authenticated(user, null, user.authorities());
        return scope.runIn(TwoTenantDatabases.ACME, () -> {
            try {
                return mvc.perform(request.with(authentication(token)));
            } catch (Exception e) {
                throw new AssertionError(e);
            }
        });
    }

    private List<UUID> members() {
        return db.queryForList(
                "SELECT user_id FROM project_membership WHERE project_id = ? ORDER BY user_id", UUID.class, PROJECT);
    }

    private List<String> roles(UUID account) {
        return db.queryForList(
                "SELECT role FROM user_role WHERE user_id = ? AND role <> 'EMPLOYEE' ORDER BY role",
                String.class,
                account);
    }

    private JsonNode audit(String action) throws Exception {
        return mapper.readTree(db.queryForObject(
                "SELECT details::text FROM audit_log_entry WHERE target_id = ? AND action = ?",
                String.class,
                PROJECT,
                action));
    }

    private int auditCount() {
        return db.queryForObject("SELECT count(*) FROM audit_log_entry WHERE target_id = ?", Integer.class, PROJECT);
    }

    private static void mapRole(JdbcTemplate db) {
        db.update("INSERT INTO jira_role_mapping(jira_id, jira_name, project_role) VALUES ('k675', 'Members',"
                + " 'RESOLVER')");
    }

    private void project(UUID id, String key) {
        db.update("INSERT INTO project(public_id, jira_project_key, status) VALUES (?, ?, 'ACTIVE')", id, key);
    }

    private void user(UUID id, String fullName, String email, String status, String... roles) {
        db.update(
                "INSERT INTO app_user(id, email, full_name, status, created_at) VALUES (?, ?, ?, ?, now())",
                id,
                email + FIXTURE,
                fullName,
                status);
        for (String role : roles) {
            db.update("INSERT INTO user_role(user_id, role, assigned_at) VALUES (?, ?, now())", id, role);
        }
    }

    private void membership(UUID account, UUID project, String role) {
        db.update(
                "INSERT INTO project_membership(user_id, project_id, role_in_project) VALUES (?, ?, ?)",
                account,
                project,
                role);
    }
}
