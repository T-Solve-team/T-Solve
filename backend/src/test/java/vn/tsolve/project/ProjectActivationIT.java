package vn.tsolve.project;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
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
import vn.tsolve.identity.TwoTenantDatabases;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.project.ProjectApiITConfiguration.FakeJiraSyncRequests;
import vn.tsolve.project.ProjectApiITConfiguration.FakeTrackerProjectService;
import vn.tsolve.tracker.dto.TrackerProjectLookup;

/** Race and two-tenant integration tests for Project activation and deactivation (STORY-014, STORY-016). */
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
class ProjectActivationIT {
    private static final UUID DEPT = new UUID(574, 0x701);
    private static final UUID ADMIN_A = new UUID(574, 0x711);
    private static final UUID ADMIN_B = new UUID(574, 0x712);
    private static final UUID MEMBER = new UUID(574, 0x713);

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper mapper;

    @Autowired
    private TenantScope scope;

    @Autowired
    private FakeTrackerProjectService tracker;

    @Autowired
    private FakeJiraSyncRequests syncRequests;

    @BeforeEach
    void seed() {
        tracker.reset();
        syncRequests.reset();
        for (JdbcTemplate db : List.of(TwoTenantDatabases.tenantA(), TwoTenantDatabases.tenantB())) {
            String keys = " (SELECT public_id FROM project WHERE jira_project_key LIKE 'ACT%')";
            new TransactionTemplate(new DataSourceTransactionManager(db.getDataSource())).executeWithoutResult(tx -> {
                db.execute("ALTER TABLE audit_log_entry DISABLE TRIGGER audit_log_entry_no_update_delete");
                db.update("DELETE FROM audit_log_entry WHERE target_id IN" + keys);
                db.execute("ALTER TABLE audit_log_entry ENABLE TRIGGER audit_log_entry_no_update_delete");
            });
            db.update("DELETE FROM ticket WHERE project_id IN" + keys);
            db.update("DELETE FROM project_membership WHERE project_id IN" + keys);
            db.update("DELETE FROM project WHERE jira_project_key LIKE 'ACT%'");
            db.update("DELETE FROM app_user WHERE email LIKE '%@act-fixture.test'");
            db.update("DELETE FROM department WHERE public_id = ?", DEPT);
            db.update("INSERT INTO department(public_id, name, status) VALUES (?, 'ACT Operations', 'ACTIVE')", DEPT);
            admin(db, ADMIN_A, "Admin A");
            admin(db, ADMIN_B, "Admin B");
            member(db, MEMBER, "Resolver M");
        }
        for (String key : List.of("ACTNEW", "ACTRACE", "ACTTEN", "ACTSYNC", "ACTCANON")) {
            tracker.stub(key, TrackerProjectLookup.found(key, List.of()));
        }
        tracker.stub("ACTOLD", TrackerProjectLookup.found("ACTCANON", List.of()));
    }

    @Test
    void activatesNewProjectWithDefaultsSingleTxAuditAndPostCommitSync_AC_014_1_AC_014_3_AC_014_4_AC_014_8()
            throws Exception {
        JdbcTemplate db = TwoTenantDatabases.tenantA();
        String body = perform(TwoTenantDatabases.ACME, ADMIN_A, activate(" actnew "))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.jiraProjectKey").value("ACTNEW"))
                .andExpect(jsonPath("$.state").value("WAITING_TO_COMPLETE"))
                .andExpect(jsonPath("$.departmentName").isEmpty())
                .andExpect(jsonPath("$.waitingReason.code").value("NO_PROJECT_MANAGER"))
                .andReturn()
                .getResponse()
                .getContentAsString();
        UUID projectId = UUID.fromString(mapper.readTree(body).get("projectId").asText());

        Map<String, Object> row = db.queryForMap(
                "SELECT department_id IS NULL AS no_dept, assist_enabled, confidence_threshold IS NULL AS no_thresh,"
                        + " auto_close_enabled, auto_close_reminder_hours, auto_close_close_hours,"
                        + " default_resolver_id IS NULL AS no_resolver, review_range, status, xmin::text AS tx"
                        + " FROM project WHERE public_id = ?",
                projectId);
        assertThat(row)
                .containsEntry("no_dept", true)
                .containsEntry("assist_enabled", true)
                .containsEntry("no_thresh", true)
                .containsEntry("auto_close_enabled", false)
                .containsEntry("auto_close_reminder_hours", 8)
                .containsEntry("auto_close_close_hours", 16)
                .containsEntry("no_resolver", true)
                .containsEntry("review_range", 3)
                .containsEntry("status", "ACTIVE");
        assertThat(db.queryForObject(
                        "SELECT count(*) FROM project_membership WHERE project_id = ?", Integer.class, projectId))
                .isZero();

        Map<String, Object> auditRow = db.queryForMap(
                "SELECT action, target_type, actor_id, details::text AS details, xmin::text AS tx"
                        + " FROM audit_log_entry WHERE target_id = ?",
                projectId);
        assertThat(auditRow)
                .containsEntry("action", "TRACKER_CONFIGURATION_CHANGE")
                .containsEntry("target_type", "PROJECT")
                .containsEntry("actor_id", ADMIN_A)
                .containsEntry("tx", row.get("tx"));
        JsonNode details = mapper.readTree((String) auditRow.get("details"));
        assertThat(details.get("operation").asText()).isEqualTo("ACTIVATE");
        assertThat(details.get("jiraProjectKey").asText()).isEqualTo("ACTNEW");
        assertThat(syncRequests.callCount()).isEqualTo(1);
    }

    @Test
    void keepsActivationWhenPostCommitSyncRequestFails_AC_014_5() throws Exception {
        syncRequests.failWith(new IllegalStateException("queue unavailable"));

        String body = perform(TwoTenantDatabases.ACME, ADMIN_A, activate("ACTSYNC"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.jiraProjectKey").value("ACTSYNC"))
                .andReturn()
                .getResponse()
                .getContentAsString();
        UUID projectId = UUID.fromString(mapper.readTree(body).get("projectId").asText());

        assertThat(TwoTenantDatabases.tenantA()
                        .queryForObject("SELECT status FROM project WHERE public_id = ?", String.class, projectId))
                .isEqualTo("ACTIVE");
        assertThat(syncRequests.callCount()).isEqualTo(1);
    }

    @Test
    void competingActivationsCommitOneAndRefuseTheOtherWithMsgNewPi7_AC_014_7_W_E1() throws Exception {
        var barrier = new CyclicBarrier(2);
        tracker.beforeAnswer(() -> {
            try {
                barrier.await(10, TimeUnit.SECONDS);
            } catch (Exception e) {
                throw new AssertionError(e);
            }
        });
        var start = new CountDownLatch(1);
        List<MockHttpServletResponse> responses = new ArrayList<>();
        try (var pool = Executors.newFixedThreadPool(2)) {
            List<Future<MockHttpServletResponse>> futures = List.of(
                    pool.submit(() -> raceActivate(start, ADMIN_A, "ACTRACE")),
                    pool.submit(() -> raceActivate(start, ADMIN_B, "ACTRACE")));
            start.countDown();
            for (Future<MockHttpServletResponse> future : futures) {
                responses.add(future.get(30, TimeUnit.SECONDS));
            }
        }

        assertThat(responses).extracting(MockHttpServletResponse::getStatus).containsExactlyInAnyOrder(201, 409);
        for (MockHttpServletResponse response : responses) {
            if (response.getStatus() == 409) {
                assertThat(mapper.readTree(response.getContentAsString())
                                .get("code")
                                .asText())
                        .isEqualTo("MSG_NEW_PI_7");
            }
        }
        JdbcTemplate db = TwoTenantDatabases.tenantA();
        UUID id = db.queryForObject("SELECT public_id FROM project WHERE jira_project_key = 'ACTRACE'", UUID.class);
        assertThat(db.queryForObject("SELECT count(*) FROM project WHERE jira_project_key = 'ACTRACE'", Integer.class))
                .isEqualTo(1);
        assertThat(db.queryForObject("SELECT count(*) FROM audit_log_entry WHERE target_id = ?", Integer.class, id))
                .isEqualTo(1);
        assertThat(syncRequests.callCount()).isEqualTo(1);
    }

    @Test
    void deactivatesAndReactivatesKeepingSolutionsMembershipsSettingsAndCanonicalKey_AC_014_2_AC_016_1_AC_016_2_W_E2()
            throws Exception {
        JdbcTemplate db = TwoTenantDatabases.tenantA();
        UUID id = db.queryForObject(
                "INSERT INTO project(department_id, jira_project_key, review_range, status, assist_enabled,"
                        + " confidence_threshold, auto_close_enabled, auto_close_reminder_hours, auto_close_close_hours)"
                        + " SELECT department_id, 'ACTOLD', 7, 'ACTIVE', FALSE, 0.85, TRUE, 4, 12"
                        + " FROM department WHERE public_id = ? RETURNING public_id",
                UUID.class,
                DEPT);
        db.update(
                "INSERT INTO project_membership(user_id, project_id, role_in_project) VALUES (?, ?, 'MEMBER')",
                MEMBER,
                id);
        db.update("""
                INSERT INTO ticket(ticket_id, source_ticket_id, project_id, source, status, title,
                    symptoms, root_cause, resolution_steps, scope, updated_at)
                VALUES (?, 'ACTOLD-1', ?, 'CSV', 'PUBLISHED', 'Title', 'Sym', 'Cause', 'Fix', 'Scope', now())
                """, UUID.randomUUID(), id);

        perform(
                        TwoTenantDatabases.ACME,
                        ADMIN_A,
                        post("/api/v1/projects/" + id + "/deactivation").with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.projectId").value(id.toString()))
                .andExpect(jsonPath("$.state").value("REMOVED"));
        assertThat(syncRequests.callCount()).isZero();

        // Already REMOVED -> 409 MSG06.
        perform(
                        TwoTenantDatabases.ACME,
                        ADMIN_A,
                        post("/api/v1/projects/" + id + "/deactivation").with(csrf()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MSG06"));

        // Reactivate under renamed canonical key ACTCANON -> 200 keeping id, ticket, membership and settings.
        perform(TwoTenantDatabases.ACME, ADMIN_A, activate("ACTOLD"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.projectId").value(id.toString()))
                .andExpect(jsonPath("$.jiraProjectKey").value("ACTCANON"));
        assertThat(syncRequests.callCount()).isEqualTo(1);

        Map<String, Object> kept = db.queryForMap(
                "SELECT jira_project_key, status, review_range, assist_enabled, confidence_threshold,"
                        + " auto_close_enabled, auto_close_reminder_hours, auto_close_close_hours"
                        + " FROM project WHERE public_id = ?",
                id);
        assertThat(kept)
                .containsEntry("jira_project_key", "ACTCANON")
                .containsEntry("status", "ACTIVE")
                .containsEntry("review_range", 7)
                .containsEntry("assist_enabled", false)
                .containsEntry("auto_close_enabled", true)
                .containsEntry("auto_close_reminder_hours", 4)
                .containsEntry("auto_close_close_hours", 12);
        assertThat(db.queryForObject("SELECT count(*) FROM ticket WHERE project_id = ?", Integer.class, id))
                .isEqualTo(1);
        assertThat(db.queryForObject(
                        "SELECT count(*) FROM project_membership WHERE project_id = ? AND user_id = ?",
                        Integer.class,
                        id,
                        MEMBER))
                .isEqualTo(1);
        assertThat(db.queryForList(
                        "SELECT details ->> 'operation' FROM audit_log_entry WHERE target_id = ?"
                                + " ORDER BY created_at, audit_log_entry_id",
                        String.class,
                        id))
                .containsExactly("DEACTIVATE", "ACTIVATE");
        // Assist is off for this Project, so its history has not started (AC-022.9).
        assertThat(firstEnabledAt(db, id)).isNull();
    }

    @Test
    void startsTheAssistHistoryOnActivationAndKeepsItOnReactivation_AC_022_9() throws Exception {
        JdbcTemplate db = TwoTenantDatabases.tenantA();
        UUID id = db.queryForObject(
                "INSERT INTO project(jira_project_key, status, assist_enabled) VALUES ('ACTOLD', 'REMOVED', TRUE)"
                        + " RETURNING public_id",
                UUID.class);
        assertThat(firstEnabledAt(db, id)).isNull();

        perform(TwoTenantDatabases.ACME, ADMIN_A, activate("ACTOLD")).andExpect(status().isOk());
        var first = firstEnabledAt(db, id);
        assertThat(first).isNotNull();

        perform(
                        TwoTenantDatabases.ACME,
                        ADMIN_A,
                        post("/api/v1/projects/" + id + "/deactivation").with(csrf()))
                .andExpect(status().isOk());
        perform(TwoTenantDatabases.ACME, ADMIN_A, activate("ACTCANON")).andExpect(status().isOk());
        assertThat(firstEnabledAt(db, id)).isEqualTo(first);
    }

    private static java.sql.Timestamp firstEnabledAt(JdbcTemplate db, UUID projectId) {
        return db.queryForObject(
                "SELECT assist_first_enabled_at FROM project WHERE public_id = ?", java.sql.Timestamp.class, projectId);
    }

    @Test
    void isolatesActivationAndDeactivationBetweenWorkspaces_AC_014_1_AC_016_1() throws Exception {
        String acmeBody = perform(TwoTenantDatabases.ACME, ADMIN_A, activate("ACTTEN"))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        String betaBody = perform(TwoTenantDatabases.BETA, ADMIN_A, activate("ACTTEN"))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        UUID acmeId = UUID.fromString(mapper.readTree(acmeBody).get("projectId").asText());
        UUID betaId = UUID.fromString(mapper.readTree(betaBody).get("projectId").asText());

        // Deactivate ACME's project; BETA's project with the same key stays ACTIVE and main DB has neither.
        perform(
                        TwoTenantDatabases.ACME,
                        ADMIN_A,
                        post("/api/v1/projects/" + acmeId + "/deactivation").with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("REMOVED"));
        assertThat(TwoTenantDatabases.tenantB()
                        .queryForObject("SELECT status FROM project WHERE public_id = ?", String.class, betaId))
                .isEqualTo("ACTIVE");
        assertThat(TwoTenantDatabases.main()
                        .queryForObject(
                                "SELECT count(*) FROM project WHERE jira_project_key = 'ACTTEN'", Integer.class))
                .isZero();
    }

    private MockHttpServletResponse raceActivate(CountDownLatch start, UUID admin, String key) throws Exception {
        if (!start.await(10, TimeUnit.SECONDS)) {
            throw new AssertionError("start timed out");
        }
        return perform(TwoTenantDatabases.ACME, admin, activate(key))
                .andReturn()
                .getResponse();
    }

    private MockHttpServletRequestBuilder activate(String key) {
        return post("/api/v1/projects/activations")
                .with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"jiraProjectKey\":\"" + key + "\"}");
    }

    private ResultActions perform(UUID workspace, UUID adminId, MockHttpServletRequestBuilder request) {
        TSolveUser user = new TSolveUser(adminId, adminId + "@act-fixture.test", "Admin", Set.of(Role.ADMIN));
        var token = UsernamePasswordAuthenticationToken.authenticated(user, null, user.authorities());
        return scope.runIn(workspace, () -> {
            try {
                return mvc.perform(request.with(authentication(token)));
            } catch (Exception e) {
                throw new AssertionError(e);
            }
        });
    }

    private void admin(JdbcTemplate db, UUID id, String name) {
        db.update(
                "INSERT INTO app_user(id, email, full_name, status, created_at) VALUES (?, ?, ?, 'ACTIVE', now())",
                id,
                id + "@act-fixture.test",
                name);
        db.update("INSERT INTO user_role(user_id, role, assigned_at) VALUES (?, 'ADMIN', now())", id);
    }

    private void member(JdbcTemplate db, UUID id, String name) {
        db.update(
                "INSERT INTO app_user(id, email, full_name, status, created_at) VALUES (?, ?, ?, 'ACTIVE', now())",
                id,
                id + "@act-fixture.test",
                name);
        db.update("INSERT INTO user_role(user_id, role, assigned_at) VALUES (?, 'TICKET_RESOLVER', now())", id);
    }
}
