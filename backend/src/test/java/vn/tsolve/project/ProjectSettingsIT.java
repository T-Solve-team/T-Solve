package vn.tsolve.project;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.identity.TwoTenantDatabases;
import vn.tsolve.identity.UserDepartmentFixtures;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.project.ProjectApiITConfiguration.FakeTrackerProjectService;
import vn.tsolve.tracker.dto.IssueTypeRef;
import vn.tsolve.tracker.dto.TrackerIssueType;
import vn.tsolve.tracker.dto.TrackerIssueTypes;
import vn.tsolve.tracker.dto.TrackerProjectLookup;
import vn.tsolve.tracker.dto.TrackerStatus;
import vn.tsolve.tracker.service.IssueTypeSettings;

/** Integration tests for Project settings GET/PUT (STORY-018 to STORY-021). */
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
class ProjectSettingsIT {
    private static final UUID DEPT = new UUID(574, 0x601);
    private static final UUID PM = new UUID(574, 0x611);
    private static final UUID ADMIN = new UUID(574, 0x612);
    private static final UUID RESOLVER = new UUID(574, 0x613);
    private static final UUID ACTIVE_PROJECT = new UUID(574, 0x621);
    private static final UUID REMOVED_PROJECT = new UUID(574, 0x622);

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper mapper;

    @Autowired
    private TenantScope scope;

    @Autowired
    private FakeTrackerProjectService tracker;

    @Autowired
    private IssueTypeSettings issueTypeSettings;

    @BeforeEach
    void seed() {
        tracker.reset();
        for (JdbcTemplate db : List.of(TwoTenantDatabases.tenantA(), TwoTenantDatabases.tenantB())) {
            new TransactionTemplate(new DataSourceTransactionManager(db.getDataSource())).executeWithoutResult(tx -> {
                db.execute("ALTER TABLE audit_log_entry DISABLE TRIGGER audit_log_entry_no_update_delete");
                db.update("DELETE FROM audit_log_entry WHERE target_id IN (?, ?)", ACTIVE_PROJECT, REMOVED_PROJECT);
                db.execute("ALTER TABLE audit_log_entry ENABLE TRIGGER audit_log_entry_no_update_delete");
            });
            db.update("DELETE FROM project_membership WHERE project_id IN (?, ?)", ACTIVE_PROJECT, REMOVED_PROJECT);
            db.update("DELETE FROM project WHERE public_id IN (?, ?)", ACTIVE_PROJECT, REMOVED_PROJECT);
            db.update("DELETE FROM app_user WHERE email LIKE '%@pst-fixture.test'");
            db.update("DELETE FROM department WHERE public_id = ?", DEPT);
            db.update("INSERT INTO department(public_id, name, status) VALUES (?, 'PST Dept', 'ACTIVE')", DEPT);
            user(db, PM, "PM User", "PROJECT_MANAGER");
            user(db, ADMIN, "Admin User", "ADMIN");
            user(db, RESOLVER, "Resolver User", "TICKET_RESOLVER");
        }
        JdbcTemplate acme = TwoTenantDatabases.tenantA();
        insertProject(acme, ACTIVE_PROJECT, "PSTACT", "ACTIVE");
        insertProject(acme, REMOVED_PROJECT, "PSTREM", "REMOVED");
        acme.update(
                "INSERT INTO project_membership(user_id, project_id, role_in_project) VALUES (?, ?, 'PROJECT_MANAGER')",
                PM,
                ACTIVE_PROJECT);
        acme.update(
                "INSERT INTO project_membership(user_id, project_id, role_in_project) VALUES (?, ?, 'MEMBER')",
                RESOLVER,
                ACTIVE_PROJECT);
        acme.update(
                "INSERT INTO project_membership(user_id, project_id, role_in_project) VALUES (?, ?, 'PROJECT_MANAGER')",
                PM,
                REMOVED_PROJECT);
    }

    @Test
    void readsAndUpdatesSettingsWithSingleTransactionAuditAndNoOpSkipsAudit_AC_018_1_AC_018_2_AC_019_3()
            throws Exception {
        JdbcTemplate db = TwoTenantDatabases.tenantA();
        tracker.stub(
                "PSTACT",
                TrackerProjectLookup.found(
                        "PSTACT",
                        List.of(new TrackerStatus("1", "Open", false), new TrackerStatus("2", "Done", true))));

        perform(
                        TwoTenantDatabases.ACME,
                        PM,
                        Set.of(Role.PROJECT_MANAGER),
                        get("/api/v1/projects/" + ACTIVE_PROJECT + "/settings"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.assistEnabled").value(true))
                .andExpect(jsonPath("$.confidenceThreshold").isEmpty())
                .andExpect(jsonPath("$.autoClose.enabled").value(false))
                .andExpect(jsonPath("$.autoClose.reminderHours").value(8))
                .andExpect(jsonPath("$.autoClose.closeHours").value(16))
                .andExpect(jsonPath("$.reviewRange").value(3));

        String payload = """
            {
              "assistEnabled": true,
              "confidenceThreshold": 0.8,
              "autoClose": {"enabled": true, "reminderHours": 6, "closeHours": 12},
              "defaultResolverId": "%s",
              "needsUpdate": {"helpfulRate": 0.45, "minRatings": 8, "wrongMarks": 3, "wrongDays": 21},
              "reviewRange": 5
            }
            """.formatted(RESOLVER);

        perform(
                        TwoTenantDatabases.ACME,
                        PM,
                        Set.of(Role.PROJECT_MANAGER),
                        put("/api/v1/projects/" + ACTIVE_PROJECT + "/settings")
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(payload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.confidenceThreshold").value(0.80))
                .andExpect(jsonPath("$.autoClose.enabled").value(true))
                .andExpect(jsonPath("$.autoClose.reminderHours").value(6))
                .andExpect(jsonPath("$.autoClose.closeHours").value(12))
                .andExpect(jsonPath("$.defaultResolverId").value(RESOLVER.toString()))
                .andExpect(jsonPath("$.needsUpdate.helpfulRate").value(0.45))
                .andExpect(jsonPath("$.needsUpdate.minRatings").value(8))
                .andExpect(jsonPath("$.needsUpdate.wrongMarks").value(3))
                .andExpect(jsonPath("$.needsUpdate.wrongDays").value(21))
                .andExpect(jsonPath("$.reviewRange").value(5));

        assertThat(tracker.calls()).containsExactly("PSTACT");
        List<Map<String, Object>> audits = db.queryForList(
                "SELECT action, target_type, actor_id, details::text AS details"
                        + " FROM audit_log_entry WHERE target_id = ?",
                ACTIVE_PROJECT);
        assertThat(audits).hasSize(1);
        assertThat(audits.get(0))
                .containsEntry("action", "TRACKER_CONFIGURATION_CHANGE")
                .containsEntry("target_type", "PROJECT")
                .containsEntry("actor_id", PM);
        JsonNode details = mapper.readTree((String) audits.get(0).get("details"));
        assertThat(details.get("operation").asText()).isEqualTo("SETTINGS");
        assertThat(details.get("changes").has("autoClose.enabled")).isTrue();
        assertThat(details.get("changes").has("reviewRange")).isTrue();

        // Same PUT again: no Jira call (autoClose already on) and no second audit entry.
        perform(
                        TwoTenantDatabases.ACME,
                        ADMIN,
                        Set.of(Role.ADMIN),
                        put("/api/v1/projects/" + ACTIVE_PROJECT + "/settings")
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(payload))
                .andExpect(status().isOk());
        assertThat(tracker.calls()).containsExactly("PSTACT");
        assertThat(db.queryForObject(
                        "SELECT count(*) FROM audit_log_entry WHERE target_id = ?", Integer.class, ACTIVE_PROJECT))
                .isEqualTo(1);
        // One threshold change, not a second one for the unchanged save (AC-022.9).
        assertThat(db.queryForList(
                        "SELECT old_value, new_value FROM project_threshold_change WHERE project_id = ?",
                        ACTIVE_PROJECT))
                .singleElement()
                .satisfies(change -> {
                    assertThat(change.get("old_value")).isNull();
                    assertThat(change.get("new_value")).isEqualTo(new BigDecimal("0.80"));
                });
    }

    @Test
    void refusesPutOnRemovedProjectAndIsolatesWorkspaces_AC_018_6_AC_018_10() throws Exception {
        String payload = """
            {
              "assistEnabled": false,
              "confidenceThreshold": null,
              "autoClose": {"enabled": false, "reminderHours": 8, "closeHours": 16},
              "defaultResolverId": null,
              "needsUpdate": {"helpfulRate": null, "minRatings": null, "wrongMarks": null, "wrongDays": null},
              "reviewRange": 3
            }
            """;
        perform(
                        TwoTenantDatabases.ACME,
                        PM,
                        Set.of(Role.PROJECT_MANAGER),
                        put("/api/v1/projects/" + REMOVED_PROJECT + "/settings")
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(payload))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MSG06"));

        // Project exists in ACME only: BETA answers 404.
        perform(
                        TwoTenantDatabases.BETA,
                        ADMIN,
                        Set.of(Role.ADMIN),
                        get("/api/v1/projects/" + ACTIVE_PROJECT + "/settings"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("MSG04"));
    }

    @Test
    void storesTheChosenIssueTypesAndTheDefaultAgain_AC_024_1_AC_024_3_AC_024_4_AC_022_10() throws Exception {
        JdbcTemplate db = TwoTenantDatabases.tenantA();
        tracker.stubIssueTypes(
                "PSTACT",
                TrackerIssueTypes.found(List.of(
                        new TrackerIssueType("10015", "Task", false, 0),
                        new TrackerIssueType("10000", "Epic", false, 1))));
        perform(
                        TwoTenantDatabases.ACME,
                        PM,
                        Set.of(Role.PROJECT_MANAGER),
                        get("/api/v1/projects/" + ACTIVE_PROJECT + "/issue-types"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value("10015"))
                .andExpect(jsonPath("$[0].name").value("Task"))
                .andExpect(jsonPath("$[0].standard").value(true))
                .andExpect(jsonPath("$[1].standard").value(false));
        assertThat(supports("10000", 1)).isFalse();

        putIssueTypes("[\"10000\"]")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.issueTypeIds[0]").value("10000"));

        assertThat(supports("10000", 1)).isTrue();
        assertThat(supports("10015", 0)).isFalse();
        JsonNode change = mapper.readTree(db.queryForObject(
                        "SELECT details::text FROM audit_log_entry WHERE target_id = ?", String.class, ACTIVE_PROJECT))
                .at("/changes/issueTypeIds");
        assertThat(change.get("before").asText()).isEqualTo("Default");
        assertThat(change.get("after").get(0).asText()).isEqualTo("Epic");

        putIssueTypes("[\"99999\"]")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].code").value("MSG_NEW_PI_15"));
        assertThat(supports("10000", 1)).isTrue();

        putIssueTypes("null")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.issueTypeIds").isEmpty());
        assertThat(supports("10015", 0)).isTrue();
    }

    private boolean supports(String id, int level) {
        return scope.runIn(
                TwoTenantDatabases.ACME,
                () -> issueTypeSettings.supports(ACTIVE_PROJECT, new IssueTypeRef(id, false, level)));
    }

    private ResultActions putIssueTypes(String ids) {
        return perform(
                TwoTenantDatabases.ACME,
                PM,
                Set.of(Role.PROJECT_MANAGER),
                put("/api/v1/projects/" + ACTIVE_PROJECT + "/settings")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"assistEnabled\":true,\"autoClose\":{\"enabled\":false,\"reminderHours\":8,"
                                + "\"closeHours\":16},\"reviewRange\":3,\"issueTypeIds\":" + ids + "}"));
    }

    private ResultActions perform(UUID workspace, UUID caller, Set<Role> roles, MockHttpServletRequestBuilder request) {
        TSolveUser user = new TSolveUser(caller, caller + "@pst-fixture.test", "PST User", roles);
        var token = UsernamePasswordAuthenticationToken.authenticated(user, null, user.authorities());
        return scope.runIn(workspace, () -> {
            try {
                return mvc.perform(request.with(authentication(token)));
            } catch (Exception e) {
                throw new AssertionError(e);
            }
        });
    }

    private void insertProject(JdbcTemplate db, UUID id, String key, String status) {
        db.update(
                "INSERT INTO project(public_id, department_id, jira_project_key, review_range, status)"
                        + " SELECT ?, department_id, ?, 3, ? FROM department WHERE public_id = ?",
                id,
                key,
                status,
                DEPT);
    }

    private void user(JdbcTemplate db, UUID id, String name, String role) {
        db.update(
                "INSERT INTO app_user(id, email, full_name, status, created_at) VALUES (?, ?, ?, 'ACTIVE', now())",
                id,
                id + "@pst-fixture.test",
                name);
        UserDepartmentFixtures.set(db, id, DEPT);
        db.update("INSERT INTO user_role(user_id, role, assigned_at) VALUES (?, ?, now())", id, role);
    }
}
