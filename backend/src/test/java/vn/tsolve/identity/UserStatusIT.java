package vn.tsolve.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.common.security.WithTSolveUser;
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
@WithTSolveUser(roles = Role.ADMIN)
class UserStatusIT {
    private static final UUID TARGET = new UUID(109, 1);
    private static final UUID RECIPIENT = new UUID(109, 2);
    private static final UUID SECOND = new UUID(109, 3);
    private static final UUID BETA_USER = new UUID(109, 4);
    private static final UUID DEPARTMENT = new UUID(109, 10);
    private static final UUID OTHER_DEPARTMENT = new UUID(109, 11);
    private static final UUID BETA_DEPARTMENT = new UUID(109, 12);
    private static final UUID PROJECT = new UUID(109, 20);
    private static final UUID OLD_PROJECT = new UUID(109, 21);
    private static final UUID MEMBER_PROJECT = new UUID(109, 22);
    private static final UUID BETA_PROJECT = new UUID(109, 23);
    private static final UUID SPACE = new UUID(109, 30);
    private static final UUID FREE_SPACE = new UUID(109, 31);
    private static final UUID BETA_SPACE = new UUID(109, 32);
    private static final String DOMAIN = "@status-fixture.test";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private TenantScope scope;

    @Autowired
    private ObjectMapper mapper;

    @BeforeEach
    void seed() {
        for (JdbcTemplate db : List.of(TwoTenantDatabases.tenantA(), TwoTenantDatabases.tenantB())) {
            db.update(
                    "DELETE FROM project_membership WHERE project_id IN (?, ?, ?, ?)",
                    PROJECT,
                    OLD_PROJECT,
                    MEMBER_PROJECT,
                    BETA_PROJECT);
            db.update(
                    "DELETE FROM space_manager WHERE space_id IN (SELECT space_id FROM space WHERE public_id IN (?, ?, ?))",
                    SPACE,
                    FREE_SPACE,
                    BETA_SPACE);
            db.update("DELETE FROM space WHERE public_id IN (?, ?, ?)", SPACE, FREE_SPACE, BETA_SPACE);
            db.update(
                    "DELETE FROM project WHERE public_id IN (?, ?, ?, ?)",
                    PROJECT,
                    OLD_PROJECT,
                    MEMBER_PROJECT,
                    BETA_PROJECT);
            db.update("DELETE FROM app_user WHERE email LIKE ?", "%" + DOMAIN);
            db.update(
                    "DELETE FROM department WHERE public_id IN (?, ?, ?)",
                    DEPARTMENT,
                    OTHER_DEPARTMENT,
                    BETA_DEPARTMENT);
        }
        JdbcTemplate db = TwoTenantDatabases.tenantA();
        department(db, DEPARTMENT, "Status fixture Support");
        department(db, OTHER_DEPARTMENT, "Status fixture Operations");
        account(db, TARGET, "Outgoing", DEPARTMENT, "PROJECT_MANAGER", "TICKET_RESOLVER", "KNOWLEDGE_MANAGER");
        account(db, RECIPIENT, "Replacement", DEPARTMENT, "PROJECT_MANAGER", "KNOWLEDGE_MANAGER");
        account(db, SECOND, "Second", OTHER_DEPARTMENT);
        project(db, PROJECT, DEPARTMENT, "K109-SUP", "ACTIVE", TARGET);
        project(db, OLD_PROJECT, DEPARTMENT, "K109-OLD", "REMOVED", TARGET);
        project(db, MEMBER_PROJECT, OTHER_DEPARTMENT, "K109-MEMBER", "ACTIVE", SECOND);
        membership(db, TARGET, MEMBER_PROJECT, "MEMBER");
        space(db, SPACE, DEPARTMENT, "Status fixture Space", TARGET);
        space(db, FREE_SPACE, OTHER_DEPARTMENT, "Status fixture Free", null);
        JdbcTemplate beta = TwoTenantDatabases.tenantB();
        department(beta, BETA_DEPARTMENT, "Status fixture Beta");
        account(beta, BETA_USER, "Beta secret", BETA_DEPARTMENT, "PROJECT_MANAGER", "KNOWLEDGE_MANAGER");
        project(beta, BETA_PROJECT, BETA_DEPARTMENT, "K109-BETA", "ACTIVE", BETA_USER);
        space(beta, BETA_SPACE, BETA_DEPARTMENT, "Beta secret Space", BETA_USER);
    }

    @Test
    void completesOpenHandoverForDeactivatedAccount_AC_013_14() throws Exception {
        JdbcTemplate db = openJiraHandover();
        int audits = auditCount();
        ObjectNode request = update("DEACTIVATED");
        spaceHandover(request, RECIPIENT);

        perform(TARGET, request)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DEACTIVATED"))
                .andExpect(jsonPath("$.deactivationReason").value("REMOVED_FROM_JIRA"))
                .andExpect(jsonPath("$.handoverOpen").value(false))
                .andExpect(jsonPath("$.managedSpaces").isEmpty());
        assertThat(db.queryForList(
                        "SELECT user_id FROM space_manager sm JOIN space s USING (space_id) WHERE s.public_id = ?",
                        UUID.class,
                        SPACE))
                .containsExactly(RECIPIENT);
        assertThat(db.queryForList("SELECT project_id FROM project_membership WHERE user_id = ?", UUID.class, TARGET))
                .containsExactlyInAnyOrder(PROJECT, OLD_PROJECT, MEMBER_PROJECT);
        assertThat(auditCount()).isEqualTo(audits + 1);
        perform(TARGET, update("DEACTIVATED")).andExpect(status().isOk());
        assertThat(auditCount()).isEqualTo(audits + 1);
    }

    @Test
    void refusesStaleRecipientAndKeepsHandoverOpen_AC_013_14() throws Exception {
        JdbcTemplate db = openJiraHandover();
        db.update("INSERT INTO user_role(user_id, role, assigned_at) VALUES (?, 'KNOWLEDGE_MANAGER', now())", SECOND);
        db.update("UPDATE app_user SET status = 'DEACTIVATED', deactivation_reason = 'ADMIN' WHERE id = ?", RECIPIENT);
        var before = snapshot();
        int audits = auditCount();
        ObjectNode request = update("DEACTIVATED");
        spaceHandover(request, RECIPIENT);

        perform(TARGET, request)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MSG01"));
        assertThat(snapshot()).isEqualTo(before);
        assertThat(auditCount()).isEqualTo(audits);
        assertThat(db.queryForObject("SELECT count(*) FROM account_handover WHERE user_id = ?", Integer.class, TARGET))
                .isEqualTo(1);
    }

    private JdbcTemplate openJiraHandover() {
        JdbcTemplate db = TwoTenantDatabases.tenantA();
        db.update("""
                UPDATE app_user SET source = 'JIRA', status = 'DEACTIVATED', deactivation_reason = 'REMOVED_FROM_JIRA'
                WHERE id = ?
                """, TARGET);
        db.update(
                "INSERT INTO account_handover(user_id, space_id) SELECT ?, space_id FROM space WHERE public_id = ?",
                TARGET,
                SPACE);
        return db;
    }

    @Test
    void rejectsJiraRemovalActivationAfterShapeValidation_AC_013_16() throws Exception {
        TwoTenantDatabases.tenantA()
                .update(
                        "UPDATE app_user SET source = 'JIRA', status = 'DEACTIVATED', deactivation_reason = 'REMOVED_FROM_JIRA' WHERE id = ?",
                        TARGET);
        var before = snapshot();
        int audits = auditCount();
        perform(TARGET, update("ACTIVE").put("spaceHandovers", "bad"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MSG06"));
        perform(TARGET, update("ACTIVE"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MSG_NEW_IDENTITY_1"));
        assertThat(snapshot()).isEqualTo(before);
        assertThat(auditCount()).isEqualTo(audits);
    }

    @Test
    void locksAndBlocksOnlyActiveManager_AC_006_14() throws Exception {
        JdbcTemplate db = TwoTenantDatabases.tenantA();
        db.update("UPDATE project SET status = 'ACTIVE' WHERE public_id = ?", OLD_PROJECT);
        membership(db, RECIPIENT, PROJECT, "PROJECT_MANAGER");
        db.update("UPDATE app_user SET status = 'DEACTIVATED' WHERE id = ?", RECIPIENT);
        var before = snapshot();
        perform(TARGET, update("DEACTIVATED"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MSG_NEW_IDENTITY_2"))
                .andExpect(jsonPath("$.params.project_names").value("K109-OLD, K109-SUP"));
        assertThat(snapshot()).isEqualTo(before);

        db.update("UPDATE project SET status = 'REMOVED' WHERE public_id = ?", OLD_PROJECT);
        db.update("UPDATE app_user SET status = 'ACTIVE' WHERE id = ?", RECIPIENT);
        try (var workers = Executors.newSingleThreadExecutor()) {
            java.util.concurrent.Future<MvcResult> result;
            try (var writer = db.getDataSource().getConnection();
                    var statement = writer.prepareStatement(
                            "DELETE FROM project_membership WHERE project_id = ? AND user_id = ?")) {
                writer.setAutoCommit(false);
                statement.setObject(1, PROJECT);
                statement.setObject(2, RECIPIENT);
                assertThat(statement.executeUpdate()).isEqualTo(1);
                int writerPid = writer.unwrap(org.postgresql.PGConnection.class).getBackendPID();
                ObjectNode request = update("DEACTIVATED");
                spaceHandover(request, RECIPIENT);
                result = workers.submit(
                        () -> performAs(TARGET, request, new UUID(0, 1)).andReturn());
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
                boolean waiting = false;
                while (!result.isDone() && System.nanoTime() < deadline) {
                    waiting = Boolean.TRUE.equals(db.queryForObject("""
                            SELECT EXISTS (
                                SELECT 1 FROM pg_stat_activity
                                WHERE ? = ANY (pg_blocking_pids(pid)))
                            """, Boolean.class, writerPid));
                    if (waiting) break;
                    Thread.sleep(25);
                }
                assertThat(waiting)
                        .as("the deactivation waits for the membership writer")
                        .isTrue();
                writer.commit();
            }
            MvcResult rejected = result.get(10, TimeUnit.SECONDS);
            assertThat(rejected.getResponse().getStatus()).isEqualTo(409);
            JsonNode problem = mapper.readTree(rejected.getResponse().getContentAsString());
            assertThat(problem.path("code").asText()).isEqualTo("MSG_NEW_IDENTITY_2");
            assertThat(problem.at("/params/project_names").asText()).isEqualTo("K109-SUP");
        }
    }

    @Test
    void keepsMembershipOnAdminDeactivation_AC_006_15() throws Exception {
        membership(TwoTenantDatabases.tenantA(), RECIPIENT, PROJECT, "PROJECT_MANAGER");
        var memberships = snapshot().get(2);
        ObjectNode body = update("DEACTIVATED");
        spaceHandover(body, RECIPIENT);
        perform(TARGET, body)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deactivationReason").value("ADMIN"))
                .andExpect(jsonPath("$.managedSpaces").isEmpty());
        assertThat(snapshot().get(2)).isEqualTo(memberships);
        assertThat(TwoTenantDatabases.tenantA()
                        .queryForList(
                                "SELECT user_id FROM space_manager WHERE space_id = (SELECT space_id FROM space WHERE public_id = ?)",
                                UUID.class,
                                SPACE))
                .containsExactly(RECIPIENT);
    }

    @Test
    void deactivatesWithHandoversKeepsAssignmentsAndAudits_AC_006_9_AC_006_15_AC_006_17() throws Exception {
        JdbcTemplate db = TwoTenantDatabases.tenantA();
        var roles = db.queryForList("SELECT * FROM user_role WHERE user_id = ? ORDER BY id", TARGET);
        membership(db, RECIPIENT, PROJECT, "PROJECT_MANAGER");
        var memberships = snapshot().get(2);
        var accountBefore = db.queryForMap("SELECT * FROM app_user WHERE id = ?", TARGET);
        var memberBefore = db.queryForMap(
                "SELECT * FROM project_membership WHERE user_id = ? AND project_id = ?", TARGET, MEMBER_PROJECT);
        var oldBefore = db.queryForMap(
                "SELECT * FROM project_membership WHERE user_id = ? AND project_id = ?", TARGET, OLD_PROJECT);
        int auditsBefore = auditCount();
        ObjectNode body = update("DEACTIVATED");
        spaceHandover(body, RECIPIENT);
        perform(TARGET, body)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DEACTIVATED"))
                .andExpect(jsonPath("$.managedSpaces").isEmpty());
        assertThat(snapshot().get(2)).isEqualTo(memberships);
        assertThat(db.queryForObject(
                        "SELECT user_id FROM space_manager WHERE space_id = (SELECT space_id FROM space WHERE public_id = ?)",
                        UUID.class,
                        SPACE))
                .isEqualTo(RECIPIENT);
        assertThat(db.queryForList("SELECT * FROM user_role WHERE user_id = ? ORDER BY id", TARGET))
                .isEqualTo(roles);
        accountBefore.put("status", "DEACTIVATED");
        accountBefore.put("deactivation_reason", "ADMIN");
        assertThat(db.queryForMap("SELECT * FROM app_user WHERE id = ?", TARGET))
                .isEqualTo(accountBefore);
        assertThat(db.queryForMap(
                        "SELECT * FROM project_membership WHERE user_id = ? AND project_id = ?",
                        TARGET,
                        MEMBER_PROJECT))
                .isEqualTo(memberBefore);
        assertThat(db.queryForMap(
                        "SELECT * FROM project_membership WHERE user_id = ? AND project_id = ?", TARGET, OLD_PROJECT))
                .isEqualTo(oldBefore);
        assertThat(auditCount()).isEqualTo(auditsBefore + 1);
        JsonNode event = mapper.readTree(db.queryForObject(
                "SELECT details::text FROM audit_log_entry WHERE target_id = ? ORDER BY created_at DESC LIMIT 1",
                String.class,
                TARGET));
        assertThat(event.path("statusBefore").asText()).isEqualTo("ACTIVE");
        assertThat(event.path("statusAfter").asText()).isEqualTo("DEACTIVATED");
        assertThat(event.path("projectHandovers").isEmpty()).isTrue();
        assertThat(event.at("/spaceHandovers/0/spaceId").asText()).isEqualTo(SPACE.toString());
        assertThat(event.at("/spaceHandovers/0/recipientId").asText()).isEqualTo(RECIPIENT.toString());
    }

    @Test
    void activationKeepsEverythingAndReturnsNoResponsibilities_AC_006_10() throws Exception {
        membership(TwoTenantDatabases.tenantA(), RECIPIENT, PROJECT, "PROJECT_MANAGER");
        ObjectNode body = update("DEACTIVATED");
        spaceHandover(body, RECIPIENT);
        perform(TARGET, body).andExpect(status().isOk());
        List<List<Map<String, Object>>> before = snapshot();
        perform(TARGET, update("ACTIVE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.managedSpaces").isEmpty());
        before.get(0).stream()
                .filter(row -> TARGET.equals(row.get("id")))
                .findFirst()
                .orElseThrow()
                .put("status", "ACTIVE");
        before.get(0).stream()
                .filter(row -> TARGET.equals(row.get("id")))
                .findFirst()
                .orElseThrow()
                .put("deactivation_reason", null);
        assertThat(snapshot()).isEqualTo(before);
    }

    @Test
    void rejectsNoSpaceRecipientBeforeMatching_AC_006_14_AC_006_16() throws Exception {
        JdbcTemplate db = TwoTenantDatabases.tenantA();
        List<UUID> others = db.queryForList(
                "SELECT u.id FROM app_user u JOIN user_role r ON r.user_id = u.id WHERE u.status = 'ACTIVE' AND r.role = 'KNOWLEDGE_MANAGER' AND u.id <> ?",
                UUID.class,
                TARGET);
        others.forEach(id -> db.update("UPDATE app_user SET status = 'DEACTIVATED' WHERE id = ?", id));
        membership(db, RECIPIENT, PROJECT, "PROJECT_MANAGER");
        db.update("DELETE FROM user_role WHERE user_id = ? AND role = 'KNOWLEDGE_MANAGER'", RECIPIENT);
        db.update("UPDATE app_user SET status = 'ACTIVE' WHERE id = ?", RECIPIENT);
        try {
            var before = snapshot();
            perform(TARGET, update("DEACTIVATED"))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("MSG118"));
            assertThat(snapshot()).isEqualTo(before);
        } finally {
            others.forEach(id -> db.update("UPDATE app_user SET status = 'ACTIVE' WHERE id = ?", id));
        }
    }

    @Test
    void rejectsBadChoicesWithoutWriting_AC_006_14_AC_006_16() throws Exception {
        membership(TwoTenantDatabases.tenantA(), RECIPIENT, PROJECT, "PROJECT_MANAGER");
        var before = snapshot();
        int audits = auditCount();
        List<ObjectNode> bodies = new ArrayList<>();
        bodies.add(update("DEACTIVATED"));
        ObjectNode duplicate = update("DEACTIVATED");
        spaceHandover(duplicate, RECIPIENT);
        duplicate
                .withArray("spaceHandovers")
                .add(duplicate.withArray("spaceHandovers").get(0).deepCopy());
        bodies.add(duplicate);
        ObjectNode ineligible = update("DEACTIVATED");
        spaceHandover(ineligible, SECOND);
        bodies.add(ineligible);
        ObjectNode unrelated = update("DEACTIVATED");
        spaceHandover(unrelated, RECIPIENT);
        ((ObjectNode) unrelated.withArray("spaceHandovers").get(0)).put("spaceId", FREE_SPACE.toString());
        bodies.add(unrelated);
        for (ObjectNode body : bodies) {
            perform(TARGET, body)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("MSG01"))
                    .andExpect(jsonPath("$.params.field_name").value("Hand Over Responsibilities"))
                    .andExpect(jsonPath("$.fieldErrors").doesNotExist());
            assertThat(snapshot()).isEqualTo(before);
            assertThat(auditCount()).isEqualTo(audits);
        }
    }

    @Test
    void malformedStatusChangesNothing_AC_006_12_AC_006_16() throws Exception {
        var before = snapshot();
        ObjectNode body = update("invalid");
        perform(TARGET, body)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MSG06"));
        assertThat(snapshot()).isEqualTo(before);
        body = update("ACTIVE");
        spaceHandover(body, RECIPIENT);
        perform(TARGET, body)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MSG06"));
        assertThat(snapshot()).isEqualTo(before);
    }

    @Test
    void lastAdminBeforeSelfAndSelfBeforeHandover_AC_006_13_AC_006_16() throws Exception {
        makeAdmin(SECOND);
        List<UUID> others = deactivateOtherAdmins(SECOND, null);
        try {
            var before = snapshot();
            performAs(SECOND, update("DEACTIVATED"), SECOND)
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("MSG56"));
            assertThat(snapshot()).isEqualTo(before);
            makeAdmin(RECIPIENT);
            before = snapshot();
            performAs(SECOND, update("DEACTIVATED"), SECOND)
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("MSG112"));
            assertThat(snapshot()).isEqualTo(before);
        } finally {
            restoreAdmins(others);
        }
    }

    @Test
    void betaRecipientsProjectsSpacesAndAccountRefused_AC_006_18() throws Exception {
        membership(TwoTenantDatabases.tenantA(), RECIPIENT, PROJECT, "PROJECT_MANAGER");
        var before = snapshot();
        var betaBefore = TwoTenantDatabases.tenantB().queryForList("SELECT * FROM app_user ORDER BY id");
        ObjectNode body = update("DEACTIVATED");
        spaceHandover(body, BETA_USER);
        perform(TARGET, body)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MSG01"));
        spaceHandover(body, RECIPIENT);
        body.putArray("projectHandovers")
                .addObject()
                .put("projectId", BETA_PROJECT.toString())
                .put("recipientId", RECIPIENT.toString());
        perform(TARGET, body)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MSG01"));
        spaceHandover(body, RECIPIENT);
        body.remove("projectHandovers");
        ((ObjectNode) body.withArray("spaceHandovers").get(0)).put("spaceId", BETA_SPACE.toString());
        perform(TARGET, body)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MSG01"));
        perform(BETA_USER, update("ACTIVE"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("MSG04"));
        assertThat(snapshot()).isEqualTo(before);
        assertThat(TwoTenantDatabases.tenantB().queryForList("SELECT * FROM app_user ORDER BY id"))
                .isEqualTo(betaBefore);
    }

    @Test
    void auditFailureRollsBackEveryWrite_AC_006_16_AC_006_17() throws Exception {
        membership(TwoTenantDatabases.tenantA(), RECIPIENT, PROJECT, "PROJECT_MANAGER");
        JdbcTemplate db = TwoTenantDatabases.tenantA();
        db.execute(
                "CREATE FUNCTION reject_k109_audit() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN IF NEW.target_id = '"
                        + TARGET + "'::uuid THEN RAISE EXCEPTION 'test audit failure'; END IF; RETURN NEW; END $$");
        db.execute(
                "CREATE TRIGGER reject_k109_audit BEFORE INSERT ON audit_log_entry FOR EACH ROW EXECUTE FUNCTION reject_k109_audit()");
        try {
            var before = snapshot();
            int audits = auditCount();
            ObjectNode body = update("DEACTIVATED");
            spaceHandover(body, RECIPIENT);
            perform(TARGET, body)
                    .andExpect(status().isInternalServerError())
                    .andExpect(jsonPath("$.code").value("MSG06"));
            assertThat(snapshot()).isEqualTo(before);
            assertThat(auditCount()).isEqualTo(audits);
        } finally {
            db.execute("DROP TRIGGER reject_k109_audit ON audit_log_entry");
            db.execute("DROP FUNCTION reject_k109_audit()");
        }
    }

    @Test
    void concurrentMutualAdminDeactivationsLeaveOneActiveAdmin_AC_006_13() throws Exception {
        makeAdmin(SECOND);
        makeAdmin(RECIPIENT);
        // Neither Admin has a responsibility, so only the Admin guard determines the loser.
        JdbcTemplate db = TwoTenantDatabases.tenantA();
        db.update("DELETE FROM project_membership WHERE user_id = ?", SECOND);
        List<UUID> others = deactivateOtherAdmins(SECOND, RECIPIENT);
        try {
            List<MvcResult> results = race(
                    () -> performAs(SECOND, update("DEACTIVATED"), RECIPIENT).andReturn(),
                    () -> performAs(RECIPIENT, update("DEACTIVATED"), SECOND).andReturn());
            assertThat(results.stream()
                            .map(result -> result.getResponse().getStatus())
                            .sorted()
                            .toList())
                    .containsExactly(200, 409);
            MvcResult rejected = results.stream()
                    .filter(result -> result.getResponse().getStatus() == 409)
                    .findFirst()
                    .orElseThrow();
            assertThat(mapper.readTree(rejected.getResponse().getContentAsString())
                            .path("code")
                            .asText())
                    .isEqualTo("MSG56");
            assertThat(db.queryForObject(
                            "SELECT count(*) FROM app_user u JOIN user_role r ON r.user_id = u.id WHERE u.status = 'ACTIVE' AND r.role = 'ADMIN'",
                            Integer.class))
                    .isEqualTo(1);
        } finally {
            restoreAdmins(others);
        }
    }

    @Test
    void noOpHasNoWritesOrAudit_AC_006_16_AC_006_17() throws Exception {
        var before = snapshot();
        int audits = auditCount();
        perform(TARGET, update("ACTIVE")).andExpect(status().isOk());
        assertThat(snapshot()).isEqualTo(before);
        assertThat(auditCount()).isEqualTo(audits);
        // A deactivated account with no managed responsibility is also a no-op.
        TwoTenantDatabases.tenantA().update("UPDATE app_user SET status = 'DEACTIVATED' WHERE id = ?", RECIPIENT);
        int recipientAudits = TwoTenantDatabases.tenantA()
                .queryForObject("SELECT count(*) FROM audit_log_entry WHERE target_id = ?", Integer.class, RECIPIENT);
        before = snapshot();
        perform(RECIPIENT, update("DEACTIVATED")).andExpect(status().isOk());
        assertThat(snapshot()).isEqualTo(before);
        assertThat(TwoTenantDatabases.tenantA()
                        .queryForObject(
                                "SELECT count(*) FROM audit_log_entry WHERE target_id = ?", Integer.class, RECIPIENT))
                .isEqualTo(recipientAudits);
    }

    @Test
    void unboundWorkspaceReturnsInternalError_AC_006_18() throws Exception {
        var before = snapshot();
        mvc.perform(put("/api/v1/users/{id}/status", TARGET)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"ACTIVE\"}"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("MSG06"));
        assertThat(snapshot()).isEqualTo(before);
    }

    @Test
    void statusAndRoleUpdatesShareAdminSerialization_AC_006_13() throws Exception {
        makeAdmin(SECOND);
        makeAdmin(RECIPIENT);
        JdbcTemplate db = TwoTenantDatabases.tenantA();
        db.update("DELETE FROM project_membership WHERE user_id = ?", SECOND);
        List<UUID> others = deactivateOtherAdmins(SECOND, RECIPIENT);
        try {
            ObjectNode roles = mapper.createObjectNode();
            roles.putArray("roles").add("PROJECT_MANAGER");
            roles.put("departmentId", DEPARTMENT.toString());
            roles.putArray("spaceIds");
            TSolveUser actor = new TSolveUser(SECOND, "admin" + DOMAIN, "Admin", Set.of(Role.ADMIN));
            List<MvcResult> results = race(
                    () -> performAs(SECOND, update("DEACTIVATED"), RECIPIENT).andReturn(),
                    () -> scope.runIn(TwoTenantDatabases.ACME, () -> {
                        try {
                            var authentication =
                                    UsernamePasswordAuthenticationToken.authenticated(actor, null, actor.authorities());
                            return mvc.perform(put("/api/v1/users/{id}", RECIPIENT)
                                            .with(org.springframework.security.test.web.servlet.request
                                                    .SecurityMockMvcRequestPostProcessors.authentication(
                                                    authentication))
                                            .with(csrf())
                                            .contentType(MediaType.APPLICATION_JSON)
                                            .content(roles.toString()))
                                    .andReturn();
                        } catch (Exception error) {
                            throw new AssertionError(error);
                        }
                    }));
            assertThat(results.stream()
                            .map(result -> result.getResponse().getStatus())
                            .sorted()
                            .toList())
                    .containsExactly(200, 409);
            var rejected = results.stream()
                    .filter(result -> result.getResponse().getStatus() == 409)
                    .findFirst()
                    .orElseThrow();
            assertThat(mapper.readTree(rejected.getResponse().getContentAsString())
                            .path("code")
                            .asText())
                    .isEqualTo("MSG56");
            assertThat(db.queryForObject(
                            "SELECT count(*) FROM app_user u JOIN user_role r ON r.user_id = u.id WHERE u.status = 'ACTIVE' AND r.role = 'ADMIN'",
                            Integer.class))
                    .isEqualTo(1);
        } finally {
            restoreAdmins(others);
        }
    }

    private ObjectNode update(String status) {
        return mapper.createObjectNode().put("status", status);
    }

    private void spaceHandover(ObjectNode body, UUID spaceRecipient) {
        body.putArray("spaceHandovers")
                .addObject()
                .put("spaceId", SPACE.toString())
                .put("recipientId", spaceRecipient.toString());
    }

    private ResultActions perform(UUID target, ObjectNode body) {
        return scope.runIn(TwoTenantDatabases.ACME, () -> {
            try {
                return mvc.perform(put("/api/v1/users/{id}/status", target)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body.toString()));
            } catch (Exception e) {
                throw new AssertionError(e);
            }
        });
    }

    private ResultActions performAs(UUID target, ObjectNode body, UUID actorId) {
        TSolveUser actor = new TSolveUser(actorId, "admin" + DOMAIN, "Admin", Set.of(Role.ADMIN));
        return scope.runIn(TwoTenantDatabases.ACME, () -> {
            try {
                var authentication =
                        UsernamePasswordAuthenticationToken.authenticated(actor, null, actor.authorities());
                return mvc.perform(put("/api/v1/users/{id}/status", target)
                        .with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors
                                .authentication(authentication))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body.toString()));
            } catch (Exception e) {
                throw new AssertionError(e);
            }
        });
    }

    private List<MvcResult> race(Callable<MvcResult> first, Callable<MvcResult> second) throws Exception {
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var one = executor.submit(() -> {
                ready.countDown();
                assertThat(start.await(10, TimeUnit.SECONDS)).isTrue();
                return first.call();
            });
            var two = executor.submit(() -> {
                ready.countDown();
                assertThat(start.await(10, TimeUnit.SECONDS)).isTrue();
                return second.call();
            });
            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            return List.of(one.get(30, TimeUnit.SECONDS), two.get(30, TimeUnit.SECONDS));
        }
    }

    private List<List<Map<String, Object>>> snapshot() {
        JdbcTemplate db = TwoTenantDatabases.tenantA();
        return List.of(
                db.queryForList("SELECT * FROM app_user ORDER BY id"),
                db.queryForList("SELECT * FROM user_role ORDER BY id"),
                db.queryForList("SELECT * FROM project_membership ORDER BY user_id, project_id"),
                db.queryForList("SELECT * FROM space_manager ORDER BY space_id, user_id"));
    }

    private int auditCount() {
        return TwoTenantDatabases.tenantA()
                .queryForObject(
                        "SELECT count(*) FROM audit_log_entry WHERE target_id = ? AND action = 'ROLE_CHANGE'",
                        Integer.class,
                        TARGET);
    }

    private void makeAdmin(UUID userId) {
        TwoTenantDatabases.tenantA()
                .update(
                        "INSERT INTO user_role(user_id, role, assigned_at) VALUES (?, 'ADMIN', now()) ON CONFLICT (user_id, role) DO NOTHING",
                        userId);
    }

    private List<UUID> deactivateOtherAdmins(UUID one, UUID two) {
        JdbcTemplate db = TwoTenantDatabases.tenantA();
        List<UUID> ids = db
                .queryForList(
                        "SELECT u.id FROM app_user u JOIN user_role r ON r.user_id = u.id WHERE u.status = 'ACTIVE' AND r.role = 'ADMIN'",
                        UUID.class)
                .stream()
                .filter(id -> !id.equals(one) && !id.equals(two))
                .toList();
        ids.forEach(id -> db.update("UPDATE app_user SET status = 'DEACTIVATED' WHERE id = ?", id));
        return ids;
    }

    private void restoreAdmins(List<UUID> ids) {
        ids.forEach(
                id -> TwoTenantDatabases.tenantA().update("UPDATE app_user SET status = 'ACTIVE' WHERE id = ?", id));
    }

    private void department(JdbcTemplate db, UUID id, String name) {
        db.update("INSERT INTO department(public_id, name, status) VALUES (?, ?, 'ACTIVE')", id, name);
    }

    private void account(JdbcTemplate db, UUID id, String name, UUID department, String... roles) {
        db.update(
                "INSERT INTO app_user(id, email, full_name, status, created_at, department_id) SELECT ?, ?, ?, 'ACTIVE', now(), department_id FROM department WHERE public_id = ?",
                id,
                id + DOMAIN,
                name,
                department);
        for (String role : roles) {
            db.update("INSERT INTO user_role(user_id, role, assigned_at) VALUES (?, ?, now())", id, role);
        }
    }

    private void project(JdbcTemplate db, UUID id, UUID department, String key, String status, UUID manager) {
        db.update(
                "INSERT INTO project(public_id, department_id, jira_project_key, status) SELECT ?, department_id, ?, ? FROM department WHERE public_id = ?",
                id,
                key,
                status,
                department);
        membership(db, manager, id, "PROJECT_MANAGER");
    }

    private void membership(JdbcTemplate db, UUID userId, UUID projectId, String role) {
        db.update(
                "INSERT INTO project_membership(user_id, project_id, role_in_project) VALUES (?, ?, ?)",
                userId,
                projectId,
                role);
    }

    private void space(JdbcTemplate db, UUID id, UUID department, String name, UUID manager) {
        db.update(
                "INSERT INTO space(public_id, department_id, name) SELECT ?, department_id, ? FROM department WHERE public_id = ?",
                id,
                name,
                department);
        if (manager != null) {
            db.update(
                    "INSERT INTO space_manager(space_id, user_id, assigned_at) SELECT space_id, ?, now() FROM space WHERE public_id = ?",
                    manager,
                    id);
        }
    }

    private void addManager(UUID space, UUID user) {
        TwoTenantDatabases.tenantA()
                .update(
                        "INSERT INTO space_manager(space_id,user_id,assigned_at) SELECT space_id,?,now() FROM space WHERE public_id = ?",
                        user,
                        space);
    }

    @Test
    void deactivatesCoManagerAndRemovesEveryOwnSpaceRow_AC_006_14_AC_006_15() throws Exception {
        membership(TwoTenantDatabases.tenantA(), RECIPIENT, PROJECT, "PROJECT_MANAGER");
        addManager(SPACE, RECIPIENT);
        addManager(FREE_SPACE, TARGET);
        addManager(FREE_SPACE, RECIPIENT);
        ObjectNode body = update("DEACTIVATED");
        perform(TARGET, body)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.managedSpaces").isEmpty());
        assertThat(TwoTenantDatabases.tenantA()
                        .queryForObject("SELECT count(*) FROM space_manager WHERE user_id = ?", Integer.class, TARGET))
                .isZero();
        assertThat(TwoTenantDatabases.tenantA()
                        .queryForObject(
                                "SELECT count(*) FROM space_manager WHERE user_id = ?", Integer.class, RECIPIENT))
                .isEqualTo(2);
    }

    @Test
    void concurrentCoManagerDeactivationsCannotBothSucceedWithoutHandover_AC_006_14() throws Exception {
        JdbcTemplate db = TwoTenantDatabases.tenantA();
        db.update("DELETE FROM project_membership WHERE user_id IN (?, ?)", TARGET, RECIPIENT);
        addManager(SPACE, RECIPIENT);
        List<MvcResult> results = race(
                () -> performAs(TARGET, update("DEACTIVATED"), new UUID(0, 1)).andReturn(),
                () -> performAs(RECIPIENT, update("DEACTIVATED"), new UUID(0, 1))
                        .andReturn());
        assertThat(results.stream()
                        .filter(result -> result.getResponse().getStatus() == 200)
                        .count())
                .isEqualTo(1);
        MvcResult rejected = results.stream()
                .filter(result -> result.getResponse().getStatus() != 200)
                .findFirst()
                .orElseThrow();
        assertThat(mapper.readTree(rejected.getResponse().getContentAsString())
                        .path("code")
                        .asText())
                .isIn("MSG01", "MSG118");
        assertThat(db.queryForObject(
                        "SELECT count(*) FROM space_manager sm JOIN app_user u ON u.id = sm.user_id WHERE sm.space_id = (SELECT space_id FROM space WHERE public_id = ?) AND u.status = 'ACTIVE'",
                        Integer.class,
                        SPACE))
                .isEqualTo(1);
    }
}
