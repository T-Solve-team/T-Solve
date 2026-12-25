package vn.tsolve.review;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasItem;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Connection;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.postgresql.PGConnection;
import org.postgresql.PGNotification;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.test.web.servlet.ResultActions;
import vn.tsolve.ai.client.LlmClient;
import vn.tsolve.common.audit.AuditService;
import vn.tsolve.common.security.JiraAppAuthentication;
import vn.tsolve.common.security.JiraAppPrincipal;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.WithTSolveUser;
import vn.tsolve.identity.TwoTenantDatabases;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.notification.dto.NotificationType;
import vn.tsolve.notification.service.NotificationService;
import vn.tsolve.review.service.ReviewExpiryService;
import vn.tsolve.review.service.ReviewJiraAccess;
import vn.tsolve.review.service.ReviewWorkspaceAccess;
import vn.tsolve.ticket.dto.TicketReviewView.Project;
import vn.tsolve.ticket.dto.TicketReviewView.ProjectAccess;

/** New versions (source UPDATE) reviewed like Solution Form tickets (STORY-016, Task 25). */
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
@Import({TwoTenantDatabases.class, ReviewUpdateVersionIT.WorkspaceAccessConfiguration.class})
@WithTSolveUser(id = ReviewUpdateVersionIT.MANAGER_ID, roles = Role.PROJECT_MANAGER)
class ReviewUpdateVersionIT {

    static final String MANAGER_ID = "d2b74a18-4c0f-4f92-9f31-1e6c90a40025";
    private static final UUID MANAGER = UUID.fromString(MANAGER_ID);
    private static final UUID WRITER = UUID.fromString("d2b74a18-4c0f-4f92-9f31-1e6c90a40026");
    private static final UUID PROJECT = UUID.fromString("d2b74a18-4c0f-4f92-9f31-1e6c90a40125");
    private static final UUID DEPARTMENT = UUID.fromString("d2b74a18-4c0f-4f92-9f31-1e6c90a40225");

    @MockBean
    private AuditService audit;

    @MockBean
    private NotificationService notifications;

    @MockBean
    private LlmClient llmClient;

    @Autowired
    private MockMvc mvc;

    @Autowired
    private TenantScope workspace;

    @Autowired
    private ReviewExpiryService expiryService;

    @TestConfiguration(proxyBeanMethods = false)
    static class WorkspaceAccessConfiguration {

        @Bean
        @Primary
        ReviewWorkspaceAccess reviewWorkspaceAccess(TwoTenantDatabases.RoutingTenantScope scope) {
            return new ReviewWorkspaceAccess() {
                @Override
                public Optional<Set<UUID>> managedProjectIds(UUID accountId) {
                    return readableProjects(accountId).map(ignored -> Set.of(PROJECT));
                }

                @Override
                public Optional<Map<UUID, ProjectAccess>> readableProjects(UUID accountId) {
                    try {
                        if (!scope.currentWorkspaceId().equals(TwoTenantDatabases.ACME) || !accountId.equals(MANAGER)) {
                            return Optional.empty();
                        }
                    } catch (IllegalStateException unbound) {
                        return Optional.empty();
                    }
                    return Optional.of(
                            Map.of(PROJECT, new ProjectAccess(new Project(PROJECT, "UpdateProj"), DEPARTMENT, true)));
                }
            };
        }

        @Bean
        @Primary
        ReviewJiraAccess reviewJiraAccess(TwoTenantDatabases.RoutingTenantScope scope) {
            return new ReviewJiraAccess() {
                @Override
                public <T> T inWriterIssue(JiraAppPrincipal caller, String issueKey, Function<WriterIssue, T> read) {
                    if (!"acme-upd".equals(caller.cloudId()) || !"jira-upd-writer".equals(caller.accountId())) {
                        throw new AccessDeniedException("Unverified Jira caller");
                    }
                    return scope.runIn(TwoTenantDatabases.ACME, () -> read.apply(new WriterIssue(WRITER, PROJECT)));
                }

                @Override
                public Optional<String> accountName(UUID accountId) {
                    return TwoTenantDatabases.tenantA()
                            .queryForList("select full_name from app_user where id = ?", String.class, accountId)
                            .stream()
                            .filter(Objects::nonNull)
                            .findFirst();
                }
            };
        }
    }

    @BeforeAll
    static void seedWorkspace() {
        JdbcTemplate db = TwoTenantDatabases.tenantA();
        db.update("""
                insert into app_user (id, email, full_name, status, created_at)
                values (?, 'upd-pm@example.test', 'Update Manager', 'ACTIVE', now())
                on conflict (id) do nothing
                """, MANAGER);
        // Ticket Detail needs the global role too, not only the membership row (BUG-442)
        db.update("""
                insert into user_role(user_id, role, assigned_at) values (?, 'PROJECT_MANAGER', now())
                on conflict do nothing
                """, MANAGER);
        db.update("""
                insert into app_user (id, email, full_name, status, created_at)
                values (?, 'upd-writer@example.test', 'Update Writer', 'ACTIVE', now())
                on conflict (id) do nothing
                """, WRITER);
        Long departmentId = db.queryForObject(
                "insert into department (name, public_id) values ('Update Review IT', ?) returning department_id",
                Long.class,
                DEPARTMENT);
        db.update(
                "insert into project (department_id, jira_project_key, public_id, review_range) values (?, 'UPD', ?, 4)",
                departmentId,
                PROJECT);
        // Ticket Detail reads a non-Published ticket's Project Manager from project_membership (AC-008.2)
        db.update(
                "insert into project_membership(user_id, project_id, role_in_project) values (?, ?, 'PROJECT_MANAGER')",
                MANAGER,
                PROJECT);
    }

    @BeforeEach
    void resetMocks() {
        clearInvocations(audit, notifications, llmClient);
    }

    @Test
    void updateVersionEntersQueueRecordsEntryTimeNotifiesAndWorksInDetailAndAiCheck_AC_016_1_E6() throws Exception {
        JdbcTemplate db = TwoTenantDatabases.tenantA();
        String key = "UPD-" + Math.abs(UUID.randomUUID().hashCode() % 90000 + 1000);
        UUID v1 = insertTicket(db, key, 1, "SOLUTION_FORM", "UNPUBLISHED", null, "2026-11-12");
        UUID v2 = insertTicket(db, key, 2, "UPDATE", "DRAFT", v1, "2026-11-14");
        try {
            assertThat(db.queryForObject(
                            "select review_queue_entered_at from ticket where ticket_id = ?", OffsetDateTime.class, v2))
                    .isNull();

            try (Connection listen = db.getDataSource().getConnection();
                    Statement stmt = listen.createStatement()) {
                stmt.execute("LISTEN review_queue");
                db.update("update ticket set status = 'PENDING_REVIEW' where ticket_id = ?", v2);
                PGNotification[] received = listen.unwrap(PGConnection.class).getNotifications(2000);
                assertThat(received).isNotNull();
                assertThat(received).extracting(PGNotification::getParameter).contains(PROJECT.toString());
            }

            assertThat(db.queryForObject(
                            "select review_queue_entered_at from ticket where ticket_id = ?", OffsetDateTime.class, v2))
                    .isNotNull();

            inAcme(get("/api/v1/review-queue").param("departmentId", DEPARTMENT.toString()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.content[?(@.ticketId=='" + v2 + "')].source")
                            .value(contains("UPDATE")))
                    .andExpect(jsonPath("$.content[?(@.ticketId=='" + v2 + "')].version")
                            .value(contains(2)))
                    .andExpect(jsonPath("$.content[?(@.ticketId=='" + v2 + "')].replacesTicketId")
                            .value(contains(v1.toString())))
                    .andExpect(jsonPath("$.content[?(@.ticketId=='" + v2 + "')].solutionScope")
                            .value(contains("DEPARTMENT")));

            inAcme(get("/api/v1/review-queue/ticket-ids").param("departmentId", DEPARTMENT.toString()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.ticketIds", hasItem(v2.toString())));

            inAcme(get("/api/v1/tickets/{ticketId}", v2))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.source").value("UPDATE"))
                    .andExpect(jsonPath("$.canDecide").value(true))
                    .andExpect(jsonPath("$.version").value(2))
                    .andExpect(jsonPath("$.replacesTicketId").value(v1.toString()));

            when(llmClient.chat(anyList(), anyMap())).thenReturn("{\"findings\":[]}");
            inAcme(post("/api/v1/tickets/{ticketId}/ai-review", v2).with(csrf()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.findings").isEmpty());
        } finally {
            clean(db, v2, v1);
        }
    }

    @Test
    void namesTheVersionReallyReplacedAfterARejectedVersion_AC_016_6_BUG_613() throws Exception {
        JdbcTemplate db = TwoTenantDatabases.tenantA();
        String key = "UPD-" + Math.abs(UUID.randomUUID().hashCode() % 90000 + 1000);
        UUID v1 = insertTicket(db, key, 1, "SOLUTION_FORM", "NEEDS_UPDATE", null, "2026-11-12");
        UUID v2 = insertTicket(db, key, 2, "UPDATE", "REJECTED", v1, "2026-11-14");
        UUID v3 = insertTicket(db, key, 3, "UPDATE", "PENDING_REVIEW", v1, "2026-11-16");
        try {
            inAcme(get("/api/v1/review-queue").param("departmentId", DEPARTMENT.toString()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.content[?(@.ticketId=='" + v3 + "')].replacesVersion")
                            .value(contains(1)))
                    .andExpect(jsonPath("$.content[?(@.ticketId=='" + v3 + "')].replacesTicketId")
                            .value(contains(v1.toString())));

            inAcme(get("/api/v1/tickets/{ticketId}", v3))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.replacesTicketId").value(v1.toString()))
                    .andExpect(jsonPath("$.versions[?(@.ticketId=='" + v1 + "')].version")
                            .value(contains(1)));
        } finally {
            clean(db, v3, v2, v1);
        }
    }

    @Test
    void updateVersionWorksInJob02ExpiredSendBackHistoryAndNotifications_AC_016_1_E6() throws Exception {
        JdbcTemplate db = TwoTenantDatabases.tenantA();
        String key = "UPD-" + Math.abs(UUID.randomUUID().hashCode() % 90000 + 1000);
        UUID v1 = insertTicket(db, key, 1, "SOLUTION_FORM", "UNPUBLISHED", null, "2026-11-01");
        UUID v2 = insertTicket(db, key, 2, "UPDATE", "PENDING_REVIEW", v1, "2026-11-05");
        try {
            workspace.runIn(TwoTenantDatabases.ACME, () -> {
                expiryService.expireOverdue(LocalDate.of(2026, 11, 10));
                return null;
            });
            assertThat(statusOf(db, v2)).isEqualTo("EXPIRED");

            inAcme(get("/api/v1/expired-tickets").param("departmentId", DEPARTMENT.toString()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.content[?(@.ticketId=='" + v2 + "')].source")
                            .value(contains("UPDATE")));
            inAcme(get("/api/v1/expired-tickets/ticket-ids").param("departmentId", DEPARTMENT.toString()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.ticketIds", hasItem(v2.toString())));

            inAcme(post("/api/v1/reviews/send-back")
                            .with(csrf())
                            .contentType("application/json")
                            .content("{\"ticketIds\":[\"" + v2 + "\"]}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.count").value(1));
            assertThat(statusOf(db, v2)).isEqualTo("PENDING_REVIEW");

            inAcme(post("/api/v1/reviews/request-changes")
                            .with(csrf())
                            .contentType("application/json")
                            .content("{\"ticketIds\":[\"" + v2 + "\"],\"comment\":\"Clarify step 2\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.count").value(1));
            assertThat(statusOf(db, v2)).isEqualTo("CHANGES_REQUESTED");

            verify(notifications)
                    .notify(
                            eq(Set.of(WRITER)),
                            eq(NotificationType.SOLUTION_CHANGES_REQUESTED),
                            any(),
                            eq("Clarify step 2"),
                            any());

            inAcme(get("/api/v1/review-history").param("departmentId", DEPARTMENT.toString()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.content[?(@.ticketId=='" + v2 + "')].decision")
                            .value(hasItem("REQUEST_CHANGES")))
                    .andExpect(jsonPath("$.content[?(@.ticketId=='" + v2 + "')].decision")
                            .value(hasItem("SEND_BACK")));
        } finally {
            clean(db, v2, v1);
        }
    }

    @Test
    void jiraFeedbackPicksHighestVersionForUpdateTicket_AC_016_1_E6() throws Exception {
        JdbcTemplate db = TwoTenantDatabases.tenantA();
        String key = "UPD-" + Math.abs(UUID.randomUUID().hashCode() % 90000 + 1000);
        UUID v1 = insertTicket(db, key, 1, "SOLUTION_FORM", "CHANGES_REQUESTED", null, "2026-11-10");
        UUID v2 = insertTicket(db, key, 2, "UPDATE", "CHANGES_REQUESTED", v1, "2026-11-12");
        try {
            db.update("""
                    insert into ticket_decision (ticket_id, reviewer_id, decision, feedback, decided_at)
                    values (?, ?, 'CHANGES_REQUESTED', 'Old v1 comment', now())
                    """, v1, MANAGER);
            db.update("""
                    insert into ticket_decision (ticket_id, reviewer_id, decision, feedback, decided_at)
                    values (?, ?, 'CHANGES_REQUESTED', 'New v2 comment', now() - interval '1 hour')
                    """, v2, MANAGER);

            jiraFeedback(key)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.feedback.code").value("MSG64"))
                    .andExpect(jsonPath("$.feedback.params.comment").value("New v2 comment"));

            db.update("update ticket set status = 'UNPUBLISHED' where ticket_id = ?", v1);
            db.update("update ticket set status = 'PENDING_REVIEW' where ticket_id = ?", v2);
            inAcme(post("/api/v1/reviews/reject")
                            .with(csrf())
                            .contentType("application/json")
                            .content("{\"ticketIds\":[\"" + v2 + "\"],\"reason\":\"Update v2 rejected\"}"))
                    .andExpect(status().isOk());

            jiraFeedback(key)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.feedback.code").value("REJECTED"))
                    .andExpect(jsonPath("$.feedback.params.reason").value("Update v2 rejected"));
        } finally {
            clean(db, v2, v1);
        }
    }

    @Test
    void rejectingMixedBatchReturnsReplacedTicketToNeedsUpdate_AC_016_2_E2() throws Exception {
        JdbcTemplate db = TwoTenantDatabases.tenantA();
        String updateKey = "UPD-" + Math.abs(UUID.randomUUID().hashCode() % 90000 + 1000);
        String sfKey = "UPD-" + Math.abs(UUID.randomUUID().hashCode() % 90000 + 1000);
        UUID v1 = insertTicket(db, updateKey, 1, "SOLUTION_FORM", "UNPUBLISHED", null, "2026-11-10");
        UUID v2 = insertTicket(db, updateKey, 2, "UPDATE", "PENDING_REVIEW", v1, "2026-11-12");
        UUID sf = insertTicket(db, sfKey, 1, "SOLUTION_FORM", "PENDING_REVIEW", null, "2026-11-12");
        try {
            inAcme(post("/api/v1/reviews/reject")
                            .with(csrf())
                            .contentType("application/json")
                            .content("{\"ticketIds\":[\"" + v2 + "\",\"" + sf + "\"],\"reason\":\"Incomplete steps\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.count").value(2));

            assertThat(statusOf(db, v2)).isEqualTo("REJECTED");
            assertThat(statusOf(db, sf)).isEqualTo("REJECTED");
            assertThat(statusOf(db, v1)).isEqualTo("NEEDS_UPDATE");
            assertThat(db.queryForObject(
                            "select count(*) from ticket_decision where ticket_id in (?, ?)", Integer.class, v2, sf))
                    .isEqualTo(2);
        } finally {
            clean(db, v2, sf, v1);
        }
    }

    @Test
    void rejectRollsBackWhenReplacedTicketCannotReturnToNeedsUpdate_AC_016_7_E1() throws Exception {
        JdbcTemplate db = TwoTenantDatabases.tenantA();
        String updateKey = "UPD-" + Math.abs(UUID.randomUUID().hashCode() % 90000 + 1000);
        String sfKey = "UPD-" + Math.abs(UUID.randomUUID().hashCode() % 90000 + 1000);
        // REJECTED cannot move to NEEDS_UPDATE, so onVersionRejected throws MSG06 inside the Reject transaction.
        UUID v1 = insertTicket(db, updateKey, 1, "SOLUTION_FORM", "REJECTED", null, "2026-11-10");
        UUID v2 = insertTicket(db, updateKey, 2, "UPDATE", "PENDING_REVIEW", v1, "2026-11-12");
        UUID sf = insertTicket(db, sfKey, 1, "SOLUTION_FORM", "PENDING_REVIEW", null, "2026-11-12");
        try {
            inAcme(post("/api/v1/reviews/reject")
                            .with(csrf())
                            .contentType("application/json")
                            .content("{\"ticketIds\":[\"" + v2 + "\",\"" + sf + "\"],\"reason\":\"Must roll back\"}"))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("MSG06"));

            assertThat(statusOf(db, v2)).isEqualTo("PENDING_REVIEW");
            assertThat(statusOf(db, sf)).isEqualTo("PENDING_REVIEW");
            assertThat(statusOf(db, v1)).isEqualTo("REJECTED");
            assertThat(db.queryForObject(
                            "select count(*) from ticket_decision where ticket_id in (?, ?)", Integer.class, v2, sf))
                    .isZero();
            verifyNoInteractions(notifications);
        } finally {
            clean(db, v2, sf, v1);
        }
    }

    private ResultActions inAcme(RequestBuilder request) {
        return workspace.runIn(TwoTenantDatabases.ACME, () -> {
            try {
                return mvc.perform(request);
            } catch (Exception e) {
                throw new AssertionError(e);
            }
        });
    }

    private ResultActions jiraFeedback(String issueKey) throws Exception {
        return mvc.perform(get("/api/v1/jira-app/issues/{issueKey}/review-feedback", issueKey)
                .with(authentication(new JiraAppAuthentication(
                        new JiraAppPrincipal("acme-upd", "jira-upd-writer", null),
                        List.of(new SimpleGrantedAuthority("ROLE_JIRA_APP"))))));
    }

    private static UUID insertTicket(
            JdbcTemplate db,
            String key,
            int version,
            String source,
            String status,
            UUID replacesTicketId,
            String reviewDueDate) {
        return db.queryForObject(
                """
                insert into ticket (source_ticket_id, project_id, source, status, version, replaces_ticket_id,
                                    writer, writer_id, title, symptoms, root_cause, resolution_steps, scope,
                                    review_due_date)
                values (?, ?, ?, ?, ?, ?, 'Update Writer', ?, 'Update solution title', 'Symptoms', 'Root cause',
                        'Resolution steps', 'Scope', cast(? as date))
                returning ticket_id
                """, UUID.class, key, PROJECT, source, status, version, replacesTicketId, WRITER, reviewDueDate);
    }

    private static String statusOf(JdbcTemplate db, UUID ticketId) {
        return db.queryForObject("select status from ticket where ticket_id = ?", String.class, ticketId);
    }

    private static void clean(JdbcTemplate db, UUID... ids) {
        for (UUID id : ids) {
            db.update("delete from ticket_decision where ticket_id = ?", id);
            db.update("delete from ticket where ticket_id = ?", id);
        }
    }
}
