package vn.tsolve.ticket.assist;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.WithTSolveUser;
import vn.tsolve.identity.TwoTenantDatabases;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.ticket.service.UpdateSolutionService;

/**
 * Update Solution: start, save, submit, abandon, and save and submit after Request Changes (AC-013.3 to AC-013.7,
 * AC-013.10, AC-013.11, AC-013.17).
 */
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
@WithTSolveUser(id = UpdateSolutionApiIT.WRITER, fullName = "Minh Writer", roles = Role.TICKET_RESOLVER)
class UpdateSolutionApiIT {

    static final String WRITER = "00000000-0036-4000-8000-000000000001";
    static final String MANAGER = "00000000-0036-4000-8000-000000000002";
    static final String OUTSIDER = "00000000-0036-4000-8000-000000000003";
    static final String ASSIGNEE = "00000000-0036-4000-8000-000000000004";
    private static final UUID WRITER_ID = UUID.fromString(WRITER);
    private static final UUID MANAGER_ID = UUID.fromString(MANAGER);
    private static final UUID OUTSIDER_ID = UUID.fromString(OUTSIDER);
    private static final UUID ASSIGNEE_ID = UUID.fromString(ASSIGNEE);

    @Autowired
    private MockMvc mvc;

    @Autowired
    private TenantScope scope;

    @Autowired
    private UpdateSolutionService updateSolutions;

    private final JdbcTemplate db = TwoTenantDatabases.tenantA();
    private UUID project;
    private UUID old;

    @BeforeAll
    static void accounts() {
        JdbcTemplate db = TwoTenantDatabases.tenantA();
        account(db, WRITER_ID, "Minh Writer", "TICKET_RESOLVER");
        account(db, MANAGER_ID, "Lan Manager", "PROJECT_MANAGER");
        account(db, OUTSIDER_ID, "Outsider User", "TICKET_RESOLVER");
        account(db, ASSIGNEE_ID, "Assigned Updater", "TICKET_RESOLVER");
    }

    private static void account(JdbcTemplate db, UUID id, String name, String role) {
        db.update(
                "insert into app_user(id, email, full_name, status, created_at) values (?, ?, ?, 'ACTIVE', now())",
                id,
                id + "@example.test",
                name);
        db.update("insert into user_role(user_id, role, assigned_at) values (?, ?, now())", id, role);
    }

    @BeforeEach
    void fixture() {
        Long departmentKey = db.queryForObject(
                "insert into department(name) values (?) returning department_id",
                Long.class,
                "Update IT " + UUID.randomUUID());
        project = UUID.randomUUID();
        db.update(
                "insert into project(department_id, jira_project_key, public_id) values (?, ?, ?)",
                departmentKey,
                "U" + project.toString().substring(0, 12),
                project);
        db.update(
                "insert into project_membership(user_id, project_id, role_in_project) values (?, ?, 'PROJECT_MANAGER')",
                MANAGER_ID,
                project);
        old = db.queryForObject("""
                insert into ticket(source_ticket_id, project_id, source, status, title, description, writer, writer_id,
                                   symptoms, root_cause, resolution_steps, workaround, scope, solution_scope,
                                   resolved_date, source_link)
                values (?, ?, 'MANUAL', 'NEEDS_UPDATE', 'Login restored', 'Users cannot log in', 'Minh Writer', ?,
                        'Login failed', 'Token', 'Refresh token', 'Relogin', 'Users', 'COMPANY',
                        date '2026-11-01', 'https://jira.example/KAN-1')
                returning ticket_id
                """, UUID.class, "KAN-" + UUID.randomUUID(), project, WRITER_ID);
    }

    @Test
    void startsADraftCopyingTheOldTicketAndUnpublishingIt_AC_013_3_AC_013_17() throws Exception {
        String body = call(post("/api/v1/tickets/{id}/versions", old))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.ticketId").isNotEmpty())
                .andReturn()
                .getResponse()
                .getContentAsString();
        UUID draft = UUID.fromString(body.replaceAll(".*\"ticketId\":\"([^\"]+)\".*", "$1"));

        Map<String, Object> row = db.queryForMap("select * from ticket where ticket_id = ?", draft);
        assertThat(row)
                .containsEntry("status", "DRAFT")
                .containsEntry("source", "UPDATE")
                .containsEntry("version", 2)
                .containsEntry("replaces_ticket_id", old)
                .containsEntry("writer_id", WRITER_ID)
                .containsEntry("writer", "Minh Writer")
                .containsEntry("title", "Login restored")
                .containsEntry("description", "Users cannot log in")
                .containsEntry("symptoms", "Login failed")
                .containsEntry("root_cause", "Token")
                .containsEntry("resolution_steps", "Refresh token")
                .containsEntry("workaround", "Relogin")
                .containsEntry("scope", "Users")
                .containsEntry("solution_scope", "COMPANY")
                .containsEntry("source_link", "https://jira.example/KAN-1");
        assertThat(row.get("source_ticket_id")).isEqualTo(sourceId(old));
        assertThat(row.get("review_due_date")).isNull();
        assertThat(statusOf(old)).isEqualTo("UNPUBLISHED");
        assertThat(db.queryForList(
                        "select decision || ':' || reviewer_id from ticket_decision where ticket_id = ?",
                        String.class,
                        old))
                .containsExactly("UNPUBLISH:" + WRITER_ID);
        assertThat(db.queryForList("select count(*) from ticket_decision where ticket_id = ?", Integer.class, draft))
                .containsExactly(0);
        assertAudit("CREATE", draft, old);
    }

    @Test
    @WithTSolveUser(id = UpdateSolutionApiIT.ASSIGNEE, roles = Role.TICKET_RESOLVER)
    void letsTheAssigneeStart_AC_013_3() throws Exception {
        db.update("update ticket set update_assignee_id = ? where ticket_id = ?", ASSIGNEE_ID, old);

        call(post("/api/v1/tickets/{id}/versions", old)).andExpect(status().isCreated());

        assertThat(statusOf(old)).isEqualTo("UNPUBLISHED");
    }

    @Test
    @WithTSolveUser(id = UpdateSolutionApiIT.MANAGER, roles = Role.PROJECT_MANAGER)
    void letsAProjectManagerStart_AC_013_3() throws Exception {
        call(post("/api/v1/tickets/{id}/versions", old)).andExpect(status().isCreated());

        assertThat(db.queryForObject("select writer_id from ticket where replaces_ticket_id = ?", UUID.class, old))
                .isEqualTo(MANAGER_ID);
    }

    @Test
    void refusesAStartOnATicketThatIsNotInNeedsUpdateOrHasAnOpenVersion_AC_013_4() throws Exception {
        call(post("/api/v1/tickets/{id}/versions", old)).andExpect(status().isCreated());

        // The old Ticket is Unpublished now, so a second start is a conflict and adds no Draft.
        call(post("/api/v1/tickets/{id}/versions", old))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MSG06"));
        // Needs update again but a Draft is still open (set by hand): the open version also refuses.
        db.update("update ticket set status = 'NEEDS_UPDATE' where ticket_id = ?", old);
        call(post("/api/v1/tickets/{id}/versions", old))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MSG06"));

        assertThat(count("select count(*) from ticket where replaces_ticket_id = ?", old))
                .isEqualTo(1);
        assertThat(count("select count(*) from ticket_decision where ticket_id = ?", old))
                .isEqualTo(1);
    }

    @Test
    void refusesAStartOnAPublishedTicket_AC_013_4() throws Exception {
        db.update("update ticket set status = 'PUBLISHED' where ticket_id = ?", old);

        call(post("/api/v1/tickets/{id}/versions", old))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MSG06"));

        assertThat(count("select count(*) from ticket where replaces_ticket_id = ?", old))
                .isZero();
    }

    @Test
    @WithTSolveUser(id = UpdateSolutionApiIT.OUTSIDER, roles = Role.TICKET_RESOLVER)
    void refusesAStartByAnyoneNotAllowedAndAnUnknownTicket_AC_013_4() throws Exception {
        call(post("/api/v1/tickets/{id}/versions", old))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MSG08"));
        call(post("/api/v1/tickets/{id}/versions", UUID.randomUUID()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("MSG04"));

        assertThat(statusOf(old)).isEqualTo("NEEDS_UPDATE");
        assertThat(count("select count(*) from ticket where replaces_ticket_id = ?", old))
                .isZero();
    }

    @Test
    void savesADraftWithoutRequiredSectionsAndKeepsItADraft_AC_013_5_AC_013_17() throws Exception {
        UUID draft = startDraft();

        call(put("/api/v1/tickets/{id}/draft", draft)
                        .contentType("application/json")
                        .content("""
                                {"title":"  New title ","description":"New description","resolvedDate":"2026-12-01",
                                 "symptoms":"Symptom text","rootCause":"","resolutionSteps":"  ","workaround":"w",
                                 "scope":""}
                                """))
                .andExpect(status().isNoContent());

        Map<String, Object> row = db.queryForMap("select * from ticket where ticket_id = ?", draft);
        assertThat(row)
                .containsEntry("status", "DRAFT")
                .containsEntry("title", "New title")
                .containsEntry("description", "New description")
                .containsEntry("symptoms", "Symptom text")
                .containsEntry("root_cause", null)
                .containsEntry("resolution_steps", null)
                .containsEntry("workaround", "w")
                .containsEntry("scope", null);
        assertThat(row.get("resolved_date").toString()).isEqualTo("2026-12-01");
        assertAudit("SAVE", draft, old);
    }

    @Test
    void submitsAValidDraftToPendingReviewWithADueDateAndPublishesNothing_AC_013_6_AC_013_17() throws Exception {
        UUID draft = startDraft();

        call(post("/api/v1/tickets/{id}/submit", draft)).andExpect(status().isNoContent());

        Map<String, Object> row = db.queryForMap("select * from ticket where ticket_id = ?", draft);
        assertThat(row).containsEntry("status", "PENDING_REVIEW");
        assertThat(row.get("review_due_date")).isNotNull();
        assertThat(statusOf(old)).isEqualTo("UNPUBLISHED");
        assertAudit("SUBMIT", draft, old);
    }

    @Test
    void refusesASubmitWithoutRootCauseResolutionStepsOrOverTheLimit_AC_013_6() throws Exception {
        UUID draft = startDraft();
        call(put("/api/v1/tickets/{id}/draft", draft)
                        .contentType("application/json")
                        .content("{\"title\":\"T\",\"symptoms\":\"only symptoms\"}"))
                .andExpect(status().isNoContent());

        call(post("/api/v1/tickets/{id}/submit", draft))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("rootCause"))
                .andExpect(jsonPath("$.fieldErrors[1].field").value("resolutionSteps"))
                .andExpect(jsonPath("$.fieldErrors[0].code").value("MSG01"));

        call(put("/api/v1/tickets/{id}/draft", draft)
                        .contentType("application/json")
                        .content("{\"rootCause\":\"" + "x".repeat(6000) + "\",\"resolutionSteps\":\"" + "y".repeat(4001)
                                + "\"}"))
                .andExpect(status().isNoContent());
        call(post("/api/v1/tickets/{id}/submit", draft))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].code").value("MSG02"));

        assertThat(statusOf(draft)).isEqualTo("DRAFT");
        assertThat(count(
                        "select count(*) from audit_log_entry where target_id = ? and details->>'step' = 'SUBMIT'",
                        draft))
                .isZero();
    }

    @Test
    void abandonDeletesTheDraftAndReturnsTheOldTicketToNeedsUpdate_AC_013_7_AC_013_17() throws Exception {
        UUID draft = startDraft();

        call(delete("/api/v1/tickets/{id}/draft", draft)).andExpect(status().isNoContent());

        assertThat(count("select count(*) from ticket where ticket_id = ?", draft))
                .isZero();
        assertThat(statusOf(old)).isEqualTo("NEEDS_UPDATE");
        assertAudit("ABANDON", draft, old);
        // The Ticket can be updated again after an abandon.
        call(post("/api/v1/tickets/{id}/versions", old)).andExpect(status().isCreated());
    }

    @Test
    @WithTSolveUser(id = UpdateSolutionApiIT.MANAGER, roles = Role.PROJECT_MANAGER)
    void aProjectManagerMayAbandonAnotherWritersDraft_AC_013_7() throws Exception {
        UUID draft = draftBy(WRITER_ID);

        call(delete("/api/v1/tickets/{id}/draft", draft)).andExpect(status().isNoContent());

        assertThat(count("select count(*) from ticket where ticket_id = ?", draft))
                .isZero();
        assertThat(statusOf(old)).isEqualTo("NEEDS_UPDATE");
    }

    @Test
    @WithTSolveUser(id = UpdateSolutionApiIT.OUTSIDER, roles = Role.TICKET_RESOLVER)
    void refusesSaveSubmitAndAbandonByAnyoneButTheWriterOrAManager_AC_013_10() throws Exception {
        UUID draft = draftBy(WRITER_ID);

        call(put("/api/v1/tickets/{id}/draft", draft)
                        .contentType("application/json")
                        .content("{\"title\":\"Hijack\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MSG08"));
        call(post("/api/v1/tickets/{id}/submit", draft))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MSG08"));
        call(delete("/api/v1/tickets/{id}/draft", draft))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MSG08"));

        assertThat(db.queryForObject("select title from ticket where ticket_id = ?", String.class, draft))
                .isEqualTo("Login restored");
        assertThat(statusOf(draft)).isEqualTo("DRAFT");
    }

    @Test
    @WithTSolveUser(id = UpdateSolutionApiIT.MANAGER, roles = Role.PROJECT_MANAGER)
    void aProjectManagerMayNotSaveOrSubmitAnotherWritersDraft_AC_013_10() throws Exception {
        UUID draft = draftBy(WRITER_ID);

        call(put("/api/v1/tickets/{id}/draft", draft)
                        .contentType("application/json")
                        .content("{\"title\":\"Manager edit\"}"))
                .andExpect(status().isForbidden());
        call(post("/api/v1/tickets/{id}/submit", draft)).andExpect(status().isForbidden());

        assertThat(statusOf(draft)).isEqualTo("DRAFT");
    }

    @Test
    void refusesSaveSubmitAndAbandonOnATicketThatIsNotADraft_AC_013_11() throws Exception {
        UUID draft = startDraft();
        call(post("/api/v1/tickets/{id}/submit", draft)).andExpect(status().isNoContent());

        call(put("/api/v1/tickets/{id}/draft", draft)
                        .contentType("application/json")
                        .content("{\"title\":\"Late edit\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MSG06"));
        call(post("/api/v1/tickets/{id}/submit", draft))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MSG06"));
        call(delete("/api/v1/tickets/{id}/draft", draft))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MSG06"));

        assertThat(statusOf(draft)).isEqualTo("PENDING_REVIEW");
        assertThat(db.queryForObject("select title from ticket where ticket_id = ?", String.class, draft))
                .isEqualTo("Login restored");
    }

    @Test
    void startsVersionThreeAfterARejectedVersion_BUG_433_AC_013_8() throws Exception {
        UUID version2 = startDraft();
        call(post("/api/v1/tickets/{id}/submit", version2)).andExpect(status().isNoContent());
        db.update("update ticket set status = 'REJECTED' where ticket_id = ?", version2);
        scope.runIn(TwoTenantDatabases.ACME, () -> {
            updateSolutions.onVersionRejected(List.of(version2));
            return null;
        });
        assertThat(statusOf(old)).isEqualTo("NEEDS_UPDATE");

        UUID version3 = startDraft();

        Map<String, Object> row = db.queryForMap("select * from ticket where ticket_id = ?", version3);
        assertThat(row)
                .containsEntry("status", "DRAFT")
                .containsEntry("source", "UPDATE")
                .containsEntry("version", 3)
                .containsEntry("replaces_ticket_id", old);
        assertThat(statusOf(version2)).isEqualTo("REJECTED");
        assertThat(statusOf(old)).isEqualTo("UNPUBLISHED");
    }

    @Test
    void refusesSaveAndSubmitOnADraftWithoutAReplacedTicket_AC_013_11() throws Exception {
        UUID orphanDraft = db.queryForObject("""
                insert into ticket(source_ticket_id, project_id, source, status, title, writer_id, root_cause,
                                   resolution_steps)
                values (?, ?, 'UPDATE', 'DRAFT', 'Orphan draft', ?, 'Token', 'Refresh token')
                returning ticket_id
                """, UUID.class, "KAN-" + UUID.randomUUID(), project, WRITER_ID);

        call(put("/api/v1/tickets/{id}/draft", orphanDraft)
                        .contentType("application/json")
                        .content("{\"title\":\"Edited\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MSG06"));
        call(post("/api/v1/tickets/{id}/submit", orphanDraft))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MSG06"));

        assertThat(statusOf(orphanDraft)).isEqualTo("DRAFT");
    }

    @Test
    void savesAVersionInChangesRequestedAndKeepsItThere_AC_013_5() throws Exception {
        UUID version = versionInChangesRequested(WRITER_ID);

        call(put("/api/v1/tickets/{id}/draft", version)
                        .contentType("application/json")
                        .content("""
                                {"title":"Fixed title","rootCause":"Expired token","resolutionSteps":"Renew it"}
                                """))
                .andExpect(status().isNoContent());

        Map<String, Object> row = db.queryForMap("select * from ticket where ticket_id = ?", version);
        assertThat(row)
                .containsEntry("status", "CHANGES_REQUESTED")
                .containsEntry("title", "Fixed title")
                .containsEntry("root_cause", "Expired token")
                .containsEntry("resolution_steps", "Renew it")
                .containsEntry("change_request_comment", "Add the token step");
        assertAudit("SAVE", version, old);
    }

    @Test
    void refusesASaveInChangesRequestedThatEmptiesRootCauseOrResolutionSteps_AC_013_5() throws Exception {
        UUID version = versionInChangesRequested(WRITER_ID);

        call(put("/api/v1/tickets/{id}/draft", version)
                        .contentType("application/json")
                        .content("{\"title\":\"Fixed title\",\"rootCause\":\" \",\"resolutionSteps\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("rootCause"))
                .andExpect(jsonPath("$.fieldErrors[0].code").value("MSG01"))
                .andExpect(jsonPath("$.fieldErrors[1].field").value("resolutionSteps"));

        Map<String, Object> row = db.queryForMap("select * from ticket where ticket_id = ?", version);
        assertThat(row)
                .containsEntry("status", "CHANGES_REQUESTED")
                .containsEntry("title", "Login restored")
                .containsEntry("root_cause", "Token");
        assertThat(count(
                        "select count(*) from audit_log_entry where target_id = ? and details->>'step' = 'SAVE'",
                        version))
                .isZero();
    }

    @Test
    void submitsAVersionInChangesRequestedWithANewQueueEntryAndClearsTheComment_AC_013_6() throws Exception {
        UUID version = versionInChangesRequested(WRITER_ID);

        call(post("/api/v1/tickets/{id}/submit", version)).andExpect(status().isNoContent());

        Map<String, Object> row = db.queryForMap("select * from ticket where ticket_id = ?", version);
        assertThat(row).containsEntry("status", "PENDING_REVIEW").containsEntry("change_request_comment", null);
        assertThat(row.get("review_queue_entered_at").toString()).doesNotStartWith("2026-01-01");
        assertThat(row.get("review_due_date").toString()).isNotEqualTo("2026-01-02");
        assertThat(statusOf(old)).isEqualTo("UNPUBLISHED");
        assertAudit("SUBMIT", version, old);
    }

    @Test
    @WithTSolveUser(id = UpdateSolutionApiIT.MANAGER, roles = Role.PROJECT_MANAGER)
    void refusesSaveAndSubmitOfAVersionInChangesRequestedByAnyoneButItsWriter_AC_013_10() throws Exception {
        UUID version = versionInChangesRequested(WRITER_ID);

        call(put("/api/v1/tickets/{id}/draft", version)
                        .contentType("application/json")
                        .content("{\"title\":\"Manager edit\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MSG08"));
        call(post("/api/v1/tickets/{id}/submit", version))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("MSG08"));

        assertThat(statusOf(version)).isEqualTo("CHANGES_REQUESTED");
    }

    @Test
    void refusesSaveAndSubmitOfAnExpiredVersionOrASolutionFormTicketInChangesRequested_AC_013_11() throws Exception {
        UUID expired = versionInChangesRequested(WRITER_ID);
        db.update("update ticket set status = 'EXPIRED' where ticket_id = ?", expired);
        UUID solutionForm = db.queryForObject("""
                insert into ticket(source_ticket_id, project_id, source, status, title, writer_id, root_cause,
                                   resolution_steps, change_request_comment)
                values (?, ?, 'SOLUTION_FORM', 'CHANGES_REQUESTED', 'Form ticket', ?, 'Token', 'Refresh token',
                        'Fix it in Jira')
                returning ticket_id
                """, UUID.class, "KAN-" + UUID.randomUUID(), project, WRITER_ID);

        for (UUID id : List.of(expired, solutionForm)) {
            call(put("/api/v1/tickets/{id}/draft", id)
                            .contentType("application/json")
                            .content("{\"title\":\"Late edit\"}"))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("MSG06"));
            call(post("/api/v1/tickets/{id}/submit", id))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("MSG06"));
        }

        assertThat(statusOf(expired)).isEqualTo("EXPIRED");
        assertThat(statusOf(solutionForm)).isEqualTo("CHANGES_REQUESTED");
        assertThat(db.queryForObject("select title from ticket where ticket_id = ?", String.class, solutionForm))
                .isEqualTo("Form ticket");
    }

    @Test
    void auditEntriesCarryNoSolutionText_AC_013_17() throws Exception {
        UUID draft = startDraft();
        call(put("/api/v1/tickets/{id}/draft", draft)
                        .contentType("application/json")
                        .content("{\"rootCause\":\"SECRET-ROOT-CAUSE\"}"))
                .andExpect(status().isNoContent());

        List<String> details = db.queryForList(
                "select details::text from audit_log_entry where action = 'SOLUTION_VERSION_CHANGE' and target_id = ?",
                String.class,
                draft);
        assertThat(details).hasSize(2);
        assertThat(details).noneMatch(text -> text.contains("SECRET-ROOT-CAUSE") || text.contains("Login restored"));
    }

    private UUID startDraft() throws Exception {
        String body = call(post("/api/v1/tickets/{id}/versions", old))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return UUID.fromString(body.replaceAll(".*\"ticketId\":\"([^\"]+)\".*", "$1"));
    }

    /** A Draft written by the given account, inserted directly so the caller of the test can be someone else. */
    private UUID draftBy(UUID writerId) {
        db.update("update ticket set status = 'UNPUBLISHED' where ticket_id = ?", old);
        return db.queryForObject("""
                insert into ticket(source_ticket_id, project_id, source, status, title, writer_id, version,
                                   replaces_ticket_id, root_cause, resolution_steps)
                select source_ticket_id, project_id, 'UPDATE', 'DRAFT', title, ?, 2, ticket_id, root_cause,
                       resolution_steps
                from ticket where ticket_id = ?
                returning ticket_id
                """, UUID.class, writerId, old);
    }

    /** A new version the Project Manager sent back, with an old queue entry and due date to see them renewed. */
    private UUID versionInChangesRequested(UUID writerId) {
        UUID version = draftBy(writerId);
        db.update("""
                update ticket set status = 'CHANGES_REQUESTED', change_request_comment = 'Add the token step',
                                  review_queue_entered_at = timestamptz '2026-01-01 00:00:00+00',
                                  review_due_date = date '2026-01-02'
                where ticket_id = ?
                """, version);
        return version;
    }

    private ResultActions call(MockHttpServletRequestBuilder request) {
        return scope.runIn(TwoTenantDatabases.ACME, () -> {
            try {
                return mvc.perform(request.with(csrf()));
            } catch (Exception error) {
                throw new AssertionError(error);
            }
        });
    }

    private void assertAudit(String step, UUID ticket, UUID replaces) {
        List<Map<String, Object>> rows = db.queryForList(
                "select actor_id, details::text as details from audit_log_entry where action = 'SOLUTION_VERSION_CHANGE'"
                        + " and target_type = 'TICKET' and target_id = ? and details->>'step' = ?",
                ticket,
                step);
        assertThat(rows).hasSize(1);
        assertThat(rows.getFirst().get("actor_id")).isNotNull();
        assertThat((String) rows.getFirst().get("details"))
                .contains(ticket.toString())
                .contains(replaces.toString());
    }

    private String statusOf(UUID id) {
        return db.queryForObject("select status from ticket where ticket_id = ?", String.class, id);
    }

    private String sourceId(UUID id) {
        return db.queryForObject("select source_ticket_id from ticket where ticket_id = ?", String.class, id);
    }

    private int count(String sql, UUID id) {
        return db.queryForObject(sql, Integer.class, id);
    }
}
