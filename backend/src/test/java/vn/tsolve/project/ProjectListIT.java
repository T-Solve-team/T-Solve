package vn.tsolve.project;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.common.security.WithTSolveUser;
import vn.tsolve.identity.TwoTenantDatabases;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.project.ProjectApiITConfiguration.FakeTrackerProjectService;

/** Integration tests for {@code GET /api/v1/projects} ({@code listMyProjects}, STORY-017). */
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
@WithTSolveUser(
        id = "00000000-0000-007f-0000-000000000511",
        email = "pm@pls-fixture.test",
        roles = Role.PROJECT_MANAGER)
class ProjectListIT {
    private static final UUID OWN = new UUID(127, 0x501);
    private static final UUID OTHER = new UUID(127, 0x503);
    private static final UUID CALLER = new UUID(127, 0x511);
    private static final UUID SECOND_PM = new UUID(127, 0x512);
    private static final UUID MEMBER = new UUID(127, 0x514);
    private static final UUID LEFT = new UUID(127, 0x515);
    private static final UUID LONELY = new UUID(127, 0x516);

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper mapper;

    @Autowired
    private TenantScope scope;

    @Autowired
    private FakeTrackerProjectService tracker;

    private final Map<String, UUID> ids = new HashMap<>();

    @BeforeEach
    void seed() {
        tracker.reset();
        ids.clear();
        for (JdbcTemplate db : List.of(TwoTenantDatabases.tenantA(), TwoTenantDatabases.tenantB())) {
            db.update("DELETE FROM project_membership WHERE project_id IN"
                    + " (SELECT public_id FROM project WHERE jira_project_key LIKE 'PLS%')");
            db.update("DELETE FROM app_user WHERE email LIKE '%@pls-fixture.test'");
            db.update("DELETE FROM project WHERE jira_project_key LIKE 'PLS%'");
            db.update("DELETE FROM department WHERE public_id IN (?, ?)", OWN, OTHER);
            db.update(
                    "INSERT INTO department(public_id,name,status) VALUES (?, 'PLS Operations', 'ACTIVE'),"
                            + " (?, 'PLS Support', 'ACTIVE')",
                    OWN,
                    OTHER);
            user(db, CALLER, OWN, "PLS Caller", true);
            user(db, SECOND_PM, OTHER, "PLS Second", true);
            user(db, MEMBER, OWN, "PLS Member", false);
            user(db, LEFT, OWN, "PLS Left", false);
            user(db, LONELY, OWN, "PLS Lonely", true);
        }
        JdbcTemplate acme = TwoTenantDatabases.tenantA();
        acme.update("UPDATE app_user SET status = 'DEACTIVATED' WHERE id = ?", LEFT);
        // Inserted out of order; COLLATE "C" order is PLSA, PLSB, PLS_A.
        project(acme, "PLSB", OWN, "ACTIVE", List.of(CALLER, SECOND_PM), List.of(MEMBER, LEFT));
        project(acme, "PLS_A", null, "ACTIVE", List.of(CALLER, SECOND_PM), List.of());
        project(acme, "PLSA", OWN, "REMOVED", List.of(CALLER), List.of(MEMBER));
        project(acme, "PLSOTHER", OTHER, "ACTIVE", List.of(SECOND_PM), List.of(CALLER));
    }

    @Test
    void listsOnlyProjectsWhereCallerIsProjectManagerOrderedByKey_AC_017_1() throws Exception {
        String body = perform(TwoTenantDatabases.ACME, CALLER, list())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").doesNotExist())
                .andReturn()
                .getResponse()
                .getContentAsString();

        var array = mapper.readTree(body);
        assertThat(array.size()).isEqualTo(3);
        assertThat(array.get(0).get("projectId").asText())
                .isEqualTo(ids.get("PLSA").toString());
        assertThat(array.get(0).get("jiraProjectKey").asText()).isEqualTo("PLSA");
        assertThat(array.get(0).get("departmentName").asText()).isEqualTo("PLS Operations");
        assertThat(array.get(0).get("resolverCount").asInt()).isEqualTo(1);
        assertThat(array.get(0).get("status").asText()).isEqualTo("REMOVED");
        assertThat(array.get(0).get("state").asText()).isEqualTo("REMOVED");
        assertThat(array.get(0).get("waitingReason").isNull()).isTrue();

        assertThat(array.get(1).get("projectId").asText())
                .isEqualTo(ids.get("PLSB").toString());
        assertThat(array.get(1).get("jiraProjectKey").asText()).isEqualTo("PLSB");
        assertThat(array.get(1).get("projectManagers")).hasSize(2);
        assertThat(array.get(1).get("projectManagers").get(0).asText()).isEqualTo("PLS Caller");
        assertThat(array.get(1).get("projectManagers").get(1).asText()).isEqualTo("PLS Second");
        // Only active resolvers count (MEMBER active, LEFT deactivated).
        assertThat(array.get(1).get("resolverCount").asInt()).isEqualTo(1);
        assertThat(array.get(1).get("state").asText()).isEqualTo("ACTIVE");

        assertThat(array.get(2).get("projectId").asText())
                .isEqualTo(ids.get("PLS_A").toString());
        assertThat(array.get(2).get("departmentName").isNull()).isTrue();
        assertThat(array.get(2).get("state").asText()).isEqualTo("WAITING_TO_COMPLETE");
        assertThat(array.get(2).get("waitingReason").get("code").asText())
                .isEqualTo("PROJECT_MANAGERS_IN_SEVERAL_DEPARTMENTS");
        assertThat(tracker.calls()).isEmpty();
    }

    @Test
    void returnsEmptyArrayForManagerWithNoProjects_AC_017_1() throws Exception {
        perform(TwoTenantDatabases.ACME, LONELY, list())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray())
                .andExpect(jsonPath("$").isEmpty());
        assertThat(tracker.calls()).isEmpty();
    }

    @Test
    void returnsNoDuplicateRowsForAdminWhoIsAlsoProjectManager_AC_017_1_W_E11() throws Exception {
        TwoTenantDatabases.tenantA()
                .update("INSERT INTO user_role(user_id,role,assigned_at) VALUES (?,'ADMIN',now())", CALLER);
        TSolveUser both = new TSolveUser(
                CALLER, CALLER + "@pls-fixture.test", "PLS Caller", Set.of(Role.ADMIN, Role.PROJECT_MANAGER));
        var token = UsernamePasswordAuthenticationToken.authenticated(both, null, both.authorities());
        scope.runIn(TwoTenantDatabases.ACME, () -> {
            try {
                mvc.perform(list().with(authentication(token)))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.length()").value(3));
            } catch (Exception e) {
                throw new AssertionError(e);
            }
            return null;
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"account", "role"})
    void refusesDeactivatedOrRolelessCaller_AC_017_2(String change) throws Exception {
        JdbcTemplate db = TwoTenantDatabases.tenantA();
        if ("account".equals(change)) {
            db.update("UPDATE app_user SET status = 'DEACTIVATED' WHERE id = ?", CALLER);
        } else {
            db.update("DELETE FROM user_role WHERE user_id = ? AND role = 'PROJECT_MANAGER'", CALLER);
        }
        perform(TwoTenantDatabases.ACME, CALLER, list())
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MSG08"));
        assertThat(tracker.calls()).isEmpty();
    }

    @Test
    void listsOnlyTheBoundWorkspaceDatabase_AC_017_1() throws Exception {
        UUID beta = project(TwoTenantDatabases.tenantB(), "PLSB", OWN, "ACTIVE", List.of(CALLER), List.of());
        perform(TwoTenantDatabases.BETA, CALLER, list())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].projectId").value(beta.toString()))
                .andExpect(jsonPath("$[0].resolverCount").value(0));
        perform(TwoTenantDatabases.ACME, CALLER, list())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3));
    }

    @Test
    void failsUnboundWithoutTouchingMainDatabase_AC_017_1() throws Exception {
        List<Map<String, Object>> main = snapshot(TwoTenantDatabases.main());
        mvc.perform(list())
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("MSG06"));
        assertThat(snapshot(TwoTenantDatabases.main())).isEqualTo(main);
    }

    private MockHttpServletRequestBuilder list() {
        return get("/api/v1/projects");
    }

    private ResultActions perform(UUID workspace, UUID caller, MockHttpServletRequestBuilder request) {
        TSolveUser user =
                new TSolveUser(caller, caller + "@pls-fixture.test", "PLS fixture", Set.of(Role.PROJECT_MANAGER));
        var token = UsernamePasswordAuthenticationToken.authenticated(user, null, user.authorities());
        return scope.runIn(workspace, () -> {
            try {
                return mvc.perform(request.with(authentication(token)));
            } catch (Exception e) {
                throw new AssertionError(e);
            }
        });
    }

    private UUID project(
            JdbcTemplate db, String key, UUID department, String status, List<UUID> managers, List<UUID> members) {
        UUID id;
        if (department == null) {
            id = db.queryForObject(
                    "INSERT INTO project(department_id, jira_project_key, done_status, review_range, status)"
                            + " VALUES (NULL, ?, CAST('[\"10002\"]' AS jsonb), 3, ?) RETURNING public_id",
                    UUID.class,
                    key,
                    status);
        } else {
            id = db.queryForObject(
                    "INSERT INTO project(department_id, jira_project_key, done_status, review_range, status)"
                            + " SELECT department_id, ?, CAST('[\"10002\"]' AS jsonb), 3, ? FROM department"
                            + " WHERE public_id = ? RETURNING public_id",
                    UUID.class,
                    key,
                    status,
                    department);
        }
        for (UUID manager : managers) {
            db.update(
                    "INSERT INTO project_membership(user_id, project_id, role_in_project) VALUES (?, ?, 'PROJECT_MANAGER')",
                    manager,
                    id);
        }
        for (UUID member : members) {
            db.update(
                    "INSERT INTO project_membership(user_id, project_id, role_in_project) VALUES (?, ?, 'MEMBER')",
                    member,
                    id);
        }
        ids.putIfAbsent(key, id);
        return id;
    }

    private List<Map<String, Object>> snapshot(JdbcTemplate db) {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (String table : List.of("department", "app_user", "user_role", "project", "project_membership")) {
            rows.addAll(db.queryForList("SELECT '" + table + "' AS table_name, row_to_json(t)::text AS data FROM "
                    + table + " t ORDER BY row_to_json(t)::text"));
        }
        return rows;
    }

    private void user(JdbcTemplate db, UUID id, UUID department, String name, boolean manager) {
        db.update(
                "INSERT INTO app_user(id,email,full_name,status,created_at,department_id)"
                        + " SELECT ?,?,?,'ACTIVE',now(),department_id FROM department WHERE public_id=?",
                id,
                id + "@pls-fixture.test",
                name,
                department);
        if (manager) {
            db.update("INSERT INTO user_role(user_id,role,assigned_at) VALUES (?,'PROJECT_MANAGER',now())", id);
        }
    }
}
