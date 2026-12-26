package vn.tsolve.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static vn.tsolve.identity.TwoTenantDatabases.ACME;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import vn.tsolve.common.event.JiraSyncFinished;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.common.security.WithTSolveUser;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.identity.TwoTenantDatabases;
import vn.tsolve.identity.dto.ProjectHandedOver;
import vn.tsolve.knowledgegap.dto.AssignKnowledgeGapRequest;
import vn.tsolve.knowledgegap.event.KnowledgeGapAssignedEvent;
import vn.tsolve.knowledgegap.event.KnowledgeGapReopenedEvent;
import vn.tsolve.knowledgegap.repository.GapVectors;
import vn.tsolve.knowledgegap.service.GapGroupingService;
import vn.tsolve.knowledgegap.service.GapHandoverService;
import vn.tsolve.knowledgegap.service.KnowledgeGapCommandService;
import vn.tsolve.notification.dto.NotificationTargetType;
import vn.tsolve.notification.dto.NotificationType;
import vn.tsolve.notification.service.NotificationReadService;
import vn.tsolve.project.service.impl.ProjectSyncListener;
import vn.tsolve.review.dto.ReviewExpiryJobRequest;
import vn.tsolve.review.service.ReviewDeadlineNotifier;
import vn.tsolve.review.service.ReviewDeadlineService;
import vn.tsolve.review.service.ReviewExpiryService;
import vn.tsolve.review.service.impl.ReviewExpiryJobHandler;
import vn.tsolve.support.FixedWorkingHours;
import vn.tsolve.ticket.dto.SolutionFormSubmission;
import vn.tsolve.ticket.dto.SolutionSections;
import vn.tsolve.ticket.entity.SolutionScope;
import vn.tsolve.ticket.service.SolutionFormTicketService;
import vn.tsolve.ticket.service.TicketDecisionService;
import vn.tsolve.ticket.service.TicketDecisionService.Action;
import vn.tsolve.ticket.service.TicketReportService;
import vn.tsolve.tracker.dto.IssueNotice;
import vn.tsolve.tracker.service.IssueAssistNotifier;
import vn.tsolve.worker.config.JobRunrRuntime;
import vn.tsolve.worker.service.WorkerTenantService;

/**
 * The producers of ticket-review wired to {@code NotificationService.notify} (Task 6): real tenant database for the
 * tickets and the stored rows, the real worker outbox for the queued mail. Shares the context of
 * {@link NotificationEmailOutboxIT}.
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
            "TSOLVE_SITE_ORIGIN_TEMPLATE=https://{slug}.tsolve.test"
        })
@Import({TwoTenantDatabases.class, NotificationEmailOutboxIT.Fixtures.class})
@WithTSolveUser(id = NotificationSenderPortsIT.REVIEWER, roles = Role.PROJECT_MANAGER)
class NotificationSenderPortsIT {

    static final String REVIEWER = "00000000-0557-4000-8000-000000000001";
    private static final UUID REVIEWER_ID = UUID.fromString(REVIEWER);
    private static final ZoneId WORKSPACE_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final String DEFAULT_RESOLVER_CLEARED_TEXT =
            "The default Resolver was cleared because they are no longer a Resolver of the Project";

    private final JdbcTemplate db = TwoTenantDatabases.tenantA();
    private final UUID writer = UUID.randomUUID();
    private final UUID manager = UUID.randomUUID();
    private final String writerEmail = writer + "@example.test";
    private final String managerEmail = manager + "@example.test";
    private final String projectKey = "P" + UUID.randomUUID().toString().substring(0, 8);
    private UUID project;
    private Long department;
    private UUID departmentPublicId;
    private String departmentName;

    @Autowired
    private TenantContext tenant;

    @Autowired
    private TicketDecisionService decisions;

    @Autowired
    private SolutionFormTicketService submissions;

    @Autowired
    private TicketReportService reports;

    @Autowired
    private KnowledgeGapCommandService gapCommands;

    @Autowired
    private GapHandoverService gapHandover;

    @Autowired
    private GapGroupingService gapGrouping;

    @Autowired
    private IssueAssistNotifier issueAssist;

    @Autowired
    private ProjectSyncListener projectSync;

    @Autowired
    private PlatformTransactionManager transactions;

    @Autowired
    private ApplicationContext context;

    @Autowired
    private NotificationReadService readNotifications;

    @Autowired
    private NotificationEmailOutboxIT.Fixtures.MutableJira jira;

    @Autowired
    private NotificationEmailOutboxIT.Fixtures.JobsDb jobsDb;

    private JdbcTemplate jobs;

    @BeforeEach
    void seed() {
        jobs = jobsDb.jdbc();
        jobs.update("DELETE FROM email_outbox");
        jira.site = "https://jira.example.test/";
        db.update(
                "INSERT INTO app_user (id, email, full_name, status, created_at) VALUES (?, 'pm557@example.test',"
                        + " 'Reviewer', 'ACTIVE', now()) ON CONFLICT (id) DO NOTHING",
                REVIEWER_ID);
        account(writer, writerEmail, "Linh");
        account(manager, managerEmail, "Mai");
        departmentName = "Senders " + UUID.randomUUID();
        department = db.queryForObject(
                "INSERT INTO department (name) VALUES (?) RETURNING department_id", Long.class, departmentName);
        departmentPublicId =
                db.queryForObject("SELECT public_id FROM department WHERE department_id = ?", UUID.class, department);
        project = UUID.randomUUID();
        db.update(
                "INSERT INTO project (department_id, jira_project_key, public_id) VALUES (?, ?, ?)",
                department,
                projectKey,
                project);
        db.update(
                "INSERT INTO project_membership (user_id, project_id, role_in_project) VALUES (?, ?,"
                        + " 'PROJECT_MANAGER')",
                manager,
                project);
    }

    @AfterEach
    void clean() {
        db.update("DELETE FROM notification WHERE recipient_account_id IN (?, ?)", writer, manager);
        db.update(
                "DELETE FROM knowledge_gap_signal WHERE department_id = ?"
                        + " OR topic_id IN"
                        + " (SELECT knowledge_gap_topic_id FROM knowledge_gap_topic WHERE department_id = ?)",
                departmentPublicId,
                departmentPublicId);
        db.update("DELETE FROM knowledge_gap_topic WHERE department_id = ?", departmentPublicId);
        db.update(
                "DELETE FROM ticket_decision WHERE ticket_id IN (SELECT ticket_id FROM ticket WHERE project_id = ?)",
                project);
        db.update(
                "DELETE FROM ticket_report WHERE ticket_id IN (SELECT ticket_id FROM ticket WHERE project_id = ?)",
                project);
        db.update("DELETE FROM ticket WHERE project_id = ?", project);
        db.update("DELETE FROM user_role WHERE user_id = ?", manager);
        db.update("DELETE FROM project_membership WHERE project_id = ?", project);
        db.update("DELETE FROM project WHERE public_id = ?", project);
        db.update("DELETE FROM department WHERE department_id = ?", department);
        jobs.update("DELETE FROM email_outbox");
    }

    @Test
    void AC_001_1_senderPortsStoreMappedTargets() {
        UUID rejected = ticket("SRC-557-R");
        UUID changes = ticket("SRC-557-C");
        UUID approved = ticket("SRC-557-A");

        decide(rejected, Action.REJECTED, "Too vague");
        decide(changes, Action.CHANGES_REQUESTED, "Add the steps");
        decide(approved, Action.APPROVED, null);

        assertThat(row(rejected))
                .containsEntry("recipient_account_id", writer)
                .containsEntry("type", "SOLUTION_REJECTED")
                .containsEntry("target_type", "SOLUTION")
                .containsEntry("target_id", rejected.toString())
                .containsEntry("target_title", "Login restored")
                .containsEntry("target_key", "SRC-557-R")
                .containsEntry("jira_issue_key", "SRC-557-R")
                .containsEntry("project_name", projectKey)
                .containsEntry("text", "Too vague")
                .containsEntry("event_key", decisionId(rejected).toString())
                .containsEntry("read_at", null);
        assertThat(row(changes))
                .containsEntry("type", "SOLUTION_CHANGES_REQUESTED")
                .containsEntry("text", "Add the steps");
        assertThat(row(approved)).containsEntry("type", "SOLUTION_APPROVED").containsEntry("text", null);
    }

    @Test
    void AC_001_1_submissionAndSendBackStoreWaitingReviewForProjectManagers() {
        var submitted = tenant.runIn(ACME, () -> submissions.submit(submission("SRC-557-W")));

        assertThat(row(submitted.id()))
                .containsEntry("recipient_account_id", manager)
                .containsEntry("type", "SOLUTION_WAITING_REVIEW")
                .containsEntry("target_type", "SOLUTION")
                .containsEntry("target_key", "SRC-557-W")
                .containsEntry("event_key", null);
        // A Solution that waits for review needs no email: the type is in-app only (AC-005.1).
        assertThat(queued()).isEmpty();

        db.update("DELETE FROM notification WHERE recipient_account_id = ?", manager);
        db.update("UPDATE ticket SET status = 'CHANGES_REQUESTED' WHERE ticket_id = ?", submitted.id());
        tenant.runIn(
                ACME,
                () -> submissions.resubmit(new SolutionFormSubmission(
                        project,
                        "SRC-557-W",
                        "Login restored",
                        writer,
                        "Linh",
                        "linh@example.test",
                        sections(),
                        SolutionScope.DEPARTMENT)));

        assertThat(row(submitted.id())).containsEntry("type", "SOLUTION_WAITING_REVIEW");
    }

    @Test
    void AC_001_2_senderRollbackDoesNotNotify() {
        UUID id = ticket("SRC-557-X");

        tenant.runIn(ACME, () -> new TransactionTemplate(transactions).executeWithoutResult(status -> {
            decisions.decide(REVIEWER_ID, Set.of(project), List.of(id), Action.REJECTED, "Too vague");
            status.setRollbackOnly();
        }));

        assertThat(notifications(id)).isZero();
        assertThat(queued()).isEmpty();
    }

    @Test
    void AC_005_1_reviewCutoverQueuesExactlyOneEmail() {
        UUID first = ticket("SRC-557-1");
        UUID second = ticket("SRC-557-2");

        tenant.runIn(ACME, () -> new TransactionTemplate(transactions).executeWithoutResult(status -> {
            decisions.decide(REVIEWER_ID, Set.of(project), List.of(first, second), Action.REJECTED, "No");
            assertThat(queued()).isEmpty();
        }));

        // One stored notification and one email per decision; the retired decision listener adds none.
        assertThat(queued()).hasSize(2);
        assertThat(queued()).extracting(mail -> mail.get("recipient")).containsOnly(writerEmail);
        assertThat(context.containsBean("reviewNotificationEnqueuer")).isFalse();

        // Approve is in-app only.
        jobs.update("DELETE FROM email_outbox");
        decide(ticket("SRC-557-3"), Action.APPROVED, null);
        assertThat(queued()).isEmpty();
    }

    @Test
    void AC_005_3_reviewCutoverUsesSharedLayoutWithBothAvailableButtons() {
        UUID rejected = ticket("SRC-557-4");
        UUID changes = ticket("SRC-557-5");

        decide(rejected, Action.REJECTED, "Too vague");
        decide(changes, Action.CHANGES_REQUESTED, "Add the steps");

        var mails = queued();
        assertThat(mails)
                .extracting(mail -> mail.get("subject"))
                .containsExactlyInAnyOrder(
                        "[SRC-557-4] Your ticket was rejected", "[SRC-557-5] Changes requested for your ticket");
        for (var mail : mails) {
            assertThat((String) mail.get("body_html"))
                    .contains("Hi Linh", projectKey, "Acme Corp")
                    .containsSubsequence("Update in Jira", "Open in T-Solve");
        }
        assertThat((String) mailOf("SRC-557-4").get("body_html")).contains("Rejection reason", "Too vague");
        assertThat((String) mailOf("SRC-557-5").get("body_html")).contains("Review comment", "Add the steps");
    }

    @Test
    void AC_005_10_reviewCutoverPassesSolutionJiraIssueKeyAndKeepsButtonOrderAndFallback() {
        UUID id = ticket("SRC-557-6");
        decide(id, Action.REJECTED, "Too vague");

        assertThat((String) queued().get(0).get("body_text"))
                .containsSubsequence(
                        "Update in Jira: https://jira.example.test/browse/SRC-557-6",
                        "Open in T-Solve: https://acme.tsolve.test/tickets/" + id);

        // No usable Jira site: the T-Solve link stays and "Update in Jira" goes.
        for (String site : new String[] {null, "http://jira.example.test"}) {
            jobs.update("DELETE FROM email_outbox");
            jira.site = site;
            UUID other = ticket("SRC-557-7" + (site == null ? "a" : "b"));
            decide(other, Action.REJECTED, "Too vague");
            assertThat((String) queued().get(0).get("body_text"))
                    .doesNotContain("Update in Jira")
                    .contains("Open in T-Solve: https://acme.tsolve.test/tickets/" + other);
        }
    }

    @Test
    void AC_001_1_BUG_213_findsTheProjectKeyOfATicketWithALegacyProjectId() {
        UUID legacyProject = db.queryForObject(
                "SELECT lpad(to_hex(project_id), 32, '0')::uuid FROM project WHERE public_id = ?", UUID.class, project);
        assertThat(legacyProject).isNotEqualTo(project);
        UUID id = ticket("SRC-557-L");
        db.update("UPDATE ticket SET project_id = ? WHERE ticket_id = ?", legacyProject, id);

        tenant.runIn(
                ACME, () -> decisions.decide(REVIEWER_ID, Set.of(legacyProject), List.of(id), Action.REJECTED, "No"));

        assertThat(row(id)).containsEntry("recipient_account_id", writer).containsEntry("project_name", projectKey);
        assertThat((String) queued().get(0).get("body_text")).contains(projectKey);
    }

    @Test
    void AC_001_1_BUG_213_aMissingProjectKeepsTheNotificationAndTheEmailWithoutAProjectSuffix() {
        UUID missingProject = UUID.randomUUID();
        UUID id = ticket("SRC-557-M");
        db.update("UPDATE ticket SET project_id = ? WHERE ticket_id = ?", missingProject, id);

        tenant.runIn(
                ACME, () -> decisions.decide(REVIEWER_ID, Set.of(missingProject), List.of(id), Action.REJECTED, "No"));

        assertThat(row(id)).containsEntry("recipient_account_id", writer).containsEntry("project_name", null);
        assertThat(queued()).hasSize(1);
        assertThat((String) queued().get(0).get("body_html"))
                .contains(">SRC-557-M</div>")
                .doesNotContain("SRC-557-M ·");
    }

    @Test
    void AC_001_1_AC_001_3_AC_016_2_projectHandoverStoresOncePerActiveRecipientWithReviewQueueLinkAndDedupesReplay() {
        UUID previous = UUID.randomUUID();
        UUID deactivated = UUID.randomUUID();
        account(previous, previous + "@example.test", "Previous");
        db.update(
                "INSERT INTO app_user (id, email, full_name, status, created_at)"
                        + " VALUES (?, ?, 'Inactive', 'DEACTIVATED', now())",
                deactivated,
                deactivated + "@example.test");
        String eventKey = UUID.randomUUID() + ":" + previous;
        var event = new ProjectHandedOver(
                project,
                previous,
                Set.of(manager, deactivated),
                Instant.parse("2026-12-08T10:00:00Z"),
                projectKey,
                "Support",
                "Handed over from Previous to Mai",
                eventKey);
        try {
            tenant.runIn(ACME, () -> context.publishEvent(event));

            var stored = db.queryForList("SELECT * FROM notification WHERE target_id = ?", project.toString());
            assertThat(stored).hasSize(2).allSatisfy(row -> assertThat(row)
                    .containsEntry("type", "PROJECT_HANDED_OVER")
                    .containsEntry("target_type", "PROJECT")
                    .containsEntry("target_id", project.toString())
                    .containsEntry("target_title", projectKey)
                    .containsEntry("target_key", null)
                    .containsEntry("jira_issue_key", null)
                    .containsEntry("project_name", "Support")
                    .containsEntry("text", "Handed over from Previous to Mai")
                    .containsEntry("event_key", eventKey)
                    .containsEntry("read_at", null));
            assertThat(stored)
                    .extracting(row -> row.get("recipient_account_id"))
                    .containsExactlyInAnyOrder(previous, manager);
            assertThat(queued()).isEmpty();

            var page = tenant.runIn(ACME, () -> readNotifications.list(manager, false, PageRequest.of(0, 10)));
            assertThat(page.getContent()).singleElement().satisfies(item -> {
                assertThat(item.type()).isEqualTo(NotificationType.PROJECT_HANDED_OVER);
                assertThat(item.targetType()).isEqualTo(NotificationTargetType.PROJECT);
                assertThat(item.targetId()).isEqualTo(project.toString());
                assertThat(item.targetTitle()).isEqualTo(projectKey);
                assertThat(item.text()).isEqualTo("Handed over from Previous to Mai");
                assertThat(item.link()).isEqualTo("/review-queue");
            });

            // Replaying the same event with the same eventKey stores nothing new.
            tenant.runIn(ACME, () -> context.publishEvent(event));
            assertThat(notifications(project)).isEqualTo(2);
        } finally {
            db.update("DELETE FROM notification WHERE target_id = ?", project.toString());
            db.update("DELETE FROM app_user WHERE id IN (?, ?)", previous, deactivated);
        }
    }

    @Test
    void AC_016_4_projectHandoverPropagatesNotifyFailureOutOfListener() {
        var event = new ProjectHandedOver(
                project,
                manager,
                Set.of(writer),
                Instant.parse("2026-12-08T10:00:00Z"),
                projectKey,
                "Support",
                "Handed over from Mai to Linh",
                UUID.randomUUID() + ":" + manager);

        // No Workspace bound: NotificationService.notify throws synchronously and the listener must not swallow it.
        assertThatThrownBy(() -> context.publishEvent(event)).isInstanceOf(IllegalArgumentException.class);
        assertThat(notifications(project)).isZero();
    }

    @Test
    void AC_001_1_AC_016_2_projectHandoverSkipsDeactivatedPreviousManagerAndNotifiesOnlyActiveNewManagers() {
        UUID previous = UUID.randomUUID();
        UUID secondManager = UUID.randomUUID();
        db.update(
                "INSERT INTO app_user (id, email, full_name, status, deactivation_reason, created_at)"
                        + " VALUES (?, ?, 'Previous', 'DEACTIVATED', 'REMOVED_FROM_JIRA', now())",
                previous,
                previous + "@example.test");
        account(secondManager, secondManager + "@example.test", "An");
        String eventKey = UUID.randomUUID() + ":" + previous;
        var event = new ProjectHandedOver(
                project,
                previous,
                Set.of(manager, secondManager),
                Instant.parse("2026-12-08T10:00:00Z"),
                projectKey,
                "Support",
                "Handed over from Previous to An, Mai",
                eventKey);
        try {
            tenant.runIn(ACME, () -> context.publishEvent(event));

            var stored = db.queryForList("SELECT * FROM notification WHERE target_id = ?", project.toString());
            assertThat(stored).hasSize(2).allSatisfy(row -> assertThat(row)
                    .containsEntry("type", "PROJECT_HANDED_OVER")
                    .containsEntry("target_type", "PROJECT")
                    .containsEntry("target_id", project.toString())
                    .containsEntry("target_title", projectKey)
                    .containsEntry("project_name", "Support")
                    .containsEntry("text", "Handed over from Previous to An, Mai")
                    .containsEntry("event_key", eventKey));
            assertThat(stored)
                    .extracting(row -> row.get("recipient_account_id"))
                    .containsExactlyInAnyOrder(manager, secondManager)
                    .doesNotContain(previous);
            assertThat(queued()).isEmpty();
            assertThat(db.queryForObject(
                            "SELECT count(*) FROM notification WHERE text = 'Missing key' AND recipient_account_id IN"
                                    + " (?, ?)",
                            Integer.class,
                            writer,
                            manager))
                    .isZero();
        } finally {
            db.update("DELETE FROM notification WHERE target_id = ?", project.toString());
            db.update("DELETE FROM app_user WHERE id IN (?, ?)", previous, secondManager);
        }
    }

    @Test
    void AC_001_1_needsUpdateSignalStoresNotificationForAuthorAndProjectManagersWithOneEmailEach() {
        UUID id = ticket("SRC-557-N1", "PUBLISHED");

        tenant.runIn(ACME, () -> reports.moveToNeedsUpdate(List.of(id), null, null, "Low helpful rate: 2 of 6"));

        var rows = db.queryForList("SELECT * FROM notification WHERE target_id = ?", id.toString());
        assertThat(rows).extracting(r -> r.get("recipient_account_id")).containsExactlyInAnyOrder(writer, manager);
        assertThat(rows).allSatisfy(r -> assertThat(r)
                .containsEntry("type", "SOLUTION_NEEDS_UPDATE")
                .containsEntry("target_type", "SOLUTION")
                .containsEntry("target_title", "Login restored")
                .containsEntry("target_key", "SRC-557-N1")
                .containsEntry("jira_issue_key", null)
                .containsEntry("project_name", projectKey)
                .containsEntry("text", "Low helpful rate: 2 of 6")
                .containsEntry("read_at", null));
        assertThat(rows.get(0).get("event_key")).isNotNull();
        // The type sends an email (N2): one per recipient, with the reason (AC-005.1).
        assertThat(queued())
                .extracting(mail -> mail.get("recipient"))
                .containsExactlyInAnyOrder(writerEmail, managerEmail);
        assertThat((String) mailOf("SRC-557-N1").get("body_text")).contains("Low helpful rate: 2 of 6");
    }

    @Test
    void AC_001_1_manualReportStoresNeedsUpdateNotificationWithTheStoredReason() {
        UUID id = ticket("SRC-557-N2", "PUBLISHED");
        db.update("INSERT INTO user_role (user_id, role, assigned_at) VALUES (?, 'PROJECT_MANAGER', now())", manager);

        tenant.runIn(ACME, () -> reports.report(manager, id, "The steps no longer work"));

        var rows = db.queryForList("SELECT * FROM notification WHERE target_id = ?", id.toString());
        assertThat(rows).extracting(r -> r.get("recipient_account_id")).containsExactlyInAnyOrder(writer, manager);
        assertThat(rows).allSatisfy(r -> assertThat(r)
                .containsEntry("type", "SOLUTION_NEEDS_UPDATE")
                .containsEntry("text", "The steps no longer work"));
    }

    @Test
    void AC_001_2_needsUpdateRollbackDoesNotNotify() {
        UUID id = ticket("SRC-557-N3", "PUBLISHED");

        tenant.runIn(ACME, () -> new TransactionTemplate(transactions).executeWithoutResult(status -> {
            reports.moveToNeedsUpdate(List.of(id), null, null, "Marked wrong by 2 Resolvers in 30 days");
            status.setRollbackOnly();
        }));

        assertThat(notifications(id)).isZero();
        assertThat(queued()).isEmpty();
    }

    @Test
    void AC_001_3_eachMoveToNeedsUpdateHasItsOwnKeySoARepeatedMoveNotifiesAgain() {
        UUID id = ticket("SRC-557-N4", "PUBLISHED");

        tenant.runIn(ACME, () -> reports.moveToNeedsUpdate(List.of(id), null, null, "First signal"));
        tenant.runIn(ACME, () -> reports.confirmStillRight(List.of(id), REVIEWER_ID, "Still correct"));
        tenant.runIn(ACME, () -> reports.moveToNeedsUpdate(List.of(id), null, null, "Second signal"));

        var rows = db.queryForList(
                "SELECT text, event_key FROM notification WHERE target_id = ? AND recipient_account_id = ? ORDER BY"
                        + " created_at",
                id.toString(),
                manager);
        assertThat(rows).extracting(r -> r.get("text")).containsExactly("First signal", "Second signal");
        assertThat(rows.stream().map(r -> r.get("event_key")).distinct()).hasSize(2);
    }

    @Test
    void AC_001_1_needsUpdateOfATicketWithoutAWriterAccountNotifiesOnlyTheProjectManagers() {
        UUID id = ticket("SRC-557-N5", "PUBLISHED");
        db.update("UPDATE ticket SET writer_id = NULL WHERE ticket_id = ?", id);

        tenant.runIn(ACME, () -> reports.moveToNeedsUpdate(List.of(id), null, null, null));

        var rows = db.queryForList("SELECT * FROM notification WHERE target_id = ?", id.toString());
        assertThat(rows).extracting(r -> r.get("recipient_account_id")).containsExactly(manager);
        assertThat(rows.get(0)).containsEntry("text", null);
    }

    @Test
    void AC_001_1_updateAssignmentNotifiesTheAssigneeOnceAndAReassignmentNotifiesTheNewAssignee() {
        UUID id = ticket("SRC-557-U1", "NEEDS_UPDATE");
        UUID first = resolver("Bao");
        UUID second = resolver("Chi");

        assign(id, first);

        var rows = db.queryForList("SELECT * FROM notification WHERE target_id = ?", id.toString());
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0))
                .containsEntry("recipient_account_id", first)
                .containsEntry("type", "SOLUTION_UPDATE_ASSIGNED")
                .containsEntry("target_type", "SOLUTION")
                .containsEntry("target_key", "SRC-557-U1")
                .containsEntry("target_title", "Login restored")
                .containsEntry("project_name", projectKey);
        assertThat(rows.get(0).get("event_key").toString()).startsWith("update-assigned:" + id + ":");
        assertThat(queued()).extracting(mail -> mail.get("recipient")).containsExactly(first + "@example.test");

        assign(id, second);

        assertThat(db.queryForList(
                        "SELECT recipient_account_id FROM notification WHERE target_id = ? ORDER BY created_at",
                        UUID.class,
                        id.toString()))
                .containsExactly(first, second);
        db.update("DELETE FROM notification WHERE recipient_account_id IN (?, ?)", first, second);
        db.update("DELETE FROM project_membership WHERE user_id IN (?, ?)", first, second);
        db.update("DELETE FROM user_role WHERE user_id IN (?, ?)", first, second);
        db.update("DELETE FROM app_user WHERE id IN (?, ?)", first, second);
    }

    @Test
    void AC_001_5_aFailingNotificationDoesNotUndoTheAssignment() {
        UUID id = ticket("SRC-557-U2", "NEEDS_UPDATE");
        UUID assignee = resolver("Dung");
        // A blank title makes notify reject the call after the assignment has committed (N9).
        db.update("UPDATE ticket SET title = ' ' WHERE ticket_id = ?", id);

        assign(id, assignee);

        assertThat(db.queryForObject("SELECT update_assignee_id FROM ticket WHERE ticket_id = ?", UUID.class, id))
                .isEqualTo(assignee);
        assertThat(notifications(id)).isZero();
        db.update("DELETE FROM project_membership WHERE user_id = ?", assignee);
        db.update("DELETE FROM user_role WHERE user_id = ?", assignee);
        db.update("DELETE FROM app_user WHERE id = ?", assignee);
    }

    @Test
    void AC_020_4_job02TellsTheProjectManagersOncePerDueDateAcrossRuns() {
        UUID near = dueTicket("SRC-557-D1", "PENDING_REVIEW", "2026-12-10");
        UUID far = dueTicket("SRC-557-D2", "PENDING_REVIEW", "2026-12-11");
        UUID today = dueTicket("SRC-557-D3", "PENDING_REVIEW", "2026-12-09");
        UUID notPending = dueTicket("SRC-557-D4", "CHANGES_REQUESTED", "2026-12-10");

        ReviewExpiryJobHandler handler = jobHandler(context.getBean(ReviewDeadlineNotifier.class));
        handler.run(new ReviewExpiryJobRequest(ACME, 1));
        handler.run(new ReviewExpiryJobRequest(ACME, 1));

        assertThat(row(near))
                .containsEntry("recipient_account_id", manager)
                .containsEntry("type", "REVIEW_DEADLINE_NEAR")
                .containsEntry("target_type", "SOLUTION")
                .containsEntry("target_key", "SRC-557-D1")
                .containsEntry("event_key", "deadline-near:" + near + ":2026-12-10");
        assertThat(notifications(near)).isEqualTo(1);
        assertThat(notifications(far)).isZero();
        assertThat(notifications(today)).isZero();
        assertThat(notifications(notPending)).isZero();
    }

    @Test
    void AC_020_5_job02KeepsTheExpiryWhenNotifyThrowsAndDoesNotRetry() {
        UUID overdue = dueTicket("SRC-557-D5", "PENDING_REVIEW", "2026-12-08");
        UUID near = dueTicket("SRC-557-D6", "PENDING_REVIEW", "2026-12-10");
        ReviewDeadlineNotifier failing = ticket -> {
            throw new IllegalStateException("notification store is down");
        };

        jobHandler(failing).run(new ReviewExpiryJobRequest(ACME, 1));

        assertThat(db.queryForObject("SELECT status FROM ticket WHERE ticket_id = ?", String.class, overdue))
                .isEqualTo("EXPIRED");
        assertThat(db.queryForObject("SELECT status FROM ticket WHERE ticket_id = ?", String.class, near))
                .isEqualTo("PENDING_REVIEW");
        assertThat(notifications(near)).isZero();
        verifyNoInteractions(runtime);
    }

    @Test
    void AC_001_1_knowledgeGapAssignmentAndHandoverStoresAssigneeNotifications() {
        db.update("INSERT INTO user_role (user_id, role, assigned_at) VALUES (?, 'PROJECT_MANAGER', now())", manager);
        Instant createdAt = Instant.now().minus(Duration.ofHours(1)).truncatedTo(ChronoUnit.SECONDS);
        LocalDate assignDue = LocalDate.now(WORKSPACE_ZONE).plusDays(7);
        LocalDate handoverDue = LocalDate.now(WORKSPACE_ZONE).plusDays(10);
        Instant handoverTime = Instant.parse("2026-12-10T09:15:00Z");
        UUID previousPm = UUID.randomUUID();
        account(previousPm, previousPm + "@example.test", "Previous PM");
        UUID assignedGap = insertOpenGap("VPN drops after sleep", null, null, createdAt);
        UUID handoverGap = insertOpenGap("SSO token loop on mobile", previousPm, handoverDue, createdAt);
        try {
            TSolveUser pmUser = new TSolveUser(manager, managerEmail, "Mai", Set.of(Role.PROJECT_MANAGER));
            tenant.runIn(
                    ACME,
                    () -> gapCommands.assign(
                            pmUser, assignedGap.toString(), new AssignKnowledgeGapRequest(writer, assignDue)));

            Map<String, Object> assignedRow = row(assignedGap);
            assertThat(assignedRow)
                    .containsEntry("recipient_account_id", writer)
                    .containsEntry("type", "KNOWLEDGE_GAP_ASSIGNED")
                    .containsEntry("target_type", "KNOWLEDGE_GAP")
                    .containsEntry("target_id", assignedGap.toString())
                    .containsEntry("target_title", "VPN drops after sleep")
                    .containsEntry("target_key", null)
                    .containsEntry("jira_issue_key", null)
                    .containsEntry("project_name", departmentName)
                    .containsEntry("text", "Due " + assignDue)
                    .containsEntry("read_at", null);
            String assignEventKey = (String) assignedRow.get("event_key");
            assertThat(assignEventKey).startsWith("assign:");
            Instant storedAssignedAt = db.queryForObject(
                            "SELECT assigned_at FROM knowledge_gap_topic WHERE knowledge_gap_topic_id = ?",
                            Timestamp.class,
                            assignedGap)
                    .toInstant();
            assertThat(Instant.parse(assignEventKey.substring("assign:".length())))
                    .isCloseTo(storedAssignedAt, within(1, ChronoUnit.MILLIS));

            var handoverEvent = new ProjectHandedOver(
                    project,
                    previousPm,
                    Set.of(manager),
                    handoverTime,
                    projectKey,
                    departmentName,
                    "Handed over from Previous PM to Mai",
                    "run-557:" + previousPm);
            tenant.runIn(ACME, () -> gapHandover.handOver(handoverEvent));

            assertThat(row(handoverGap))
                    .containsEntry("recipient_account_id", manager)
                    .containsEntry("type", "KNOWLEDGE_GAP_ASSIGNED")
                    .containsEntry("target_type", "KNOWLEDGE_GAP")
                    .containsEntry("target_id", handoverGap.toString())
                    .containsEntry("target_title", "SSO token loop on mobile")
                    .containsEntry("target_key", null)
                    .containsEntry("jira_issue_key", null)
                    .containsEntry("project_name", departmentName)
                    .containsEntry("text", "Due " + handoverDue)
                    .containsEntry("event_key", "handover:" + previousPm + ":" + handoverTime)
                    .containsEntry("read_at", null);

            // KNOWLEDGE_GAP_ASSIGNED is in-app only (N2 / AC-005.1).
            assertThat(queued()).isEmpty();
        } finally {
            db.update(
                    "DELETE FROM notification WHERE target_id IN (?, ?)",
                    assignedGap.toString(),
                    handoverGap.toString());
            db.update(
                    "DELETE FROM knowledge_gap_topic WHERE knowledge_gap_topic_id IN (?, ?)", assignedGap, handoverGap);
            db.update("DELETE FROM app_user WHERE id = ?", previousPm);
        }
    }

    @Test
    void AC_001_1_knowledgeGapReopeningStoresNotificationForRetainedActiveAssignee() {
        Instant closedAt = Instant.now().minus(Duration.ofDays(10)).truncatedTo(ChronoUnit.SECONDS);
        UUID gapId = insertClosedGapWithSignals("VPN drops after sleep", writer, closedAt, "VPN question");
        UUID triggerSignal = insertUngroupedGapSignal("Follow-up VPN question", closedAt.plus(Duration.ofDays(3)));
        try {
            tenant.runIn(ACME, () -> gapGrouping.group(triggerSignal));

            Map<String, Object> stored = row(gapId);
            assertThat(stored)
                    .containsEntry("recipient_account_id", writer)
                    .containsEntry("type", "KNOWLEDGE_GAP_REOPENED")
                    .containsEntry("target_type", "KNOWLEDGE_GAP")
                    .containsEntry("target_id", gapId.toString())
                    .containsEntry("target_title", "VPN drops after sleep")
                    .containsEntry("target_key", null)
                    .containsEntry("jira_issue_key", null)
                    .containsEntry("project_name", departmentName)
                    .containsEntry("text", "Reopened after 3 new signals")
                    .containsEntry("read_at", null);
            String eventKey = (String) stored.get("event_key");
            assertThat(eventKey).startsWith("reopen:");
            Instant storedReopenedAt = db.queryForObject(
                            "SELECT reopened_at FROM knowledge_gap_topic WHERE knowledge_gap_topic_id = ?",
                            Timestamp.class,
                            gapId)
                    .toInstant();
            assertThat(Instant.parse(eventKey.substring("reopen:".length())))
                    .isCloseTo(storedReopenedAt, within(1, ChronoUnit.MILLIS));
            assertThat(notifications(gapId)).isEqualTo(1);
        } finally {
            cleanGap(gapId, triggerSignal);
        }
    }

    @Test
    void AC_001_3_replayedKnowledgeGapEventsDoNotDuplicate() {
        UUID assignedGap = UUID.randomUUID();
        UUID reopenedGap = UUID.randomUUID();
        LocalDate dueDate = LocalDate.of(2026, 12, 20);
        Instant assignedAt = Instant.parse("2026-12-10T03:00:00Z");
        Instant reopenedAt = Instant.parse("2026-12-10T05:30:00Z");
        var assignedEvent = new KnowledgeGapAssignedEvent(
                assignedGap, writer, "VPN drops after sleep", departmentName, dueDate, "assign:" + assignedAt);
        var reopenedEvent = new KnowledgeGapReopenedEvent(
                reopenedGap, writer, "SSO token loop on mobile", departmentName, 3, reopenedAt);
        TransactionTemplate tx = new TransactionTemplate(transactions);
        try {
            tenant.runIn(ACME, () -> tx.executeWithoutResult(status -> context.publishEvent(assignedEvent)));
            tenant.runIn(ACME, () -> tx.executeWithoutResult(status -> context.publishEvent(assignedEvent)));

            assertThat(notifications(assignedGap)).isEqualTo(1);
            assertThat(row(assignedGap))
                    .containsEntry("recipient_account_id", writer)
                    .containsEntry("type", "KNOWLEDGE_GAP_ASSIGNED")
                    .containsEntry("event_key", "assign:" + assignedAt);

            tenant.runIn(ACME, () -> tx.executeWithoutResult(status -> context.publishEvent(reopenedEvent)));
            tenant.runIn(ACME, () -> tx.executeWithoutResult(status -> context.publishEvent(reopenedEvent)));

            assertThat(notifications(reopenedGap)).isEqualTo(1);
            assertThat(row(reopenedGap))
                    .containsEntry("recipient_account_id", writer)
                    .containsEntry("type", "KNOWLEDGE_GAP_REOPENED")
                    .containsEntry("event_key", "reopen:" + reopenedAt);
            assertThat(queued()).isEmpty();
        } finally {
            db.update(
                    "DELETE FROM notification WHERE target_id IN (?, ?)",
                    assignedGap.toString(),
                    reopenedGap.toString());
        }
    }

    @Test
    void AC_005_1_knowledgeGapReopeningStaysInApp() {
        Instant closedAt = Instant.now().minus(Duration.ofDays(10)).truncatedTo(ChronoUnit.SECONDS);
        UUID gapId = insertClosedGapWithSignals("VPN drops after sleep", writer, closedAt, "VPN question");
        UUID triggerSignal = insertUngroupedGapSignal("Follow-up VPN question", closedAt.plus(Duration.ofDays(3)));
        try {
            tenant.runIn(ACME, () -> gapGrouping.group(triggerSignal));

            assertThat(row(gapId))
                    .containsEntry("recipient_account_id", writer)
                    .containsEntry("type", "KNOWLEDGE_GAP_REOPENED")
                    .containsEntry("target_type", "KNOWLEDGE_GAP");
            assertThat(queued()).isEmpty();
        } finally {
            cleanGap(gapId, triggerSignal);
        }
    }

    @Test
    void AC_001_1_defaultResolverClearingStoresNotificationsForProjectManagers() {
        var fixture = seedStaleDefaultResolver();
        UUID runId = UUID.randomUUID();
        String expectedEventKey = runId + ":" + project;
        try {
            projectSync.onJiraSyncFinished(new JiraSyncFinished(ACME, runId));

            assertThat(defaultResolverId()).isNull();
            var stored = db.queryForList("SELECT * FROM notification WHERE target_id = ?", project.toString());
            assertThat(stored).hasSize(2).allSatisfy(row -> assertThat(row)
                    .containsEntry("type", "DEFAULT_RESOLVER_CLEARED")
                    .containsEntry("target_type", "PROJECT")
                    .containsEntry("target_id", project.toString())
                    .containsEntry("target_title", projectKey)
                    .containsEntry("target_key", null)
                    .containsEntry("jira_issue_key", null)
                    .containsEntry("project_name", null)
                    .containsEntry("text", DEFAULT_RESOLVER_CLEARED_TEXT)
                    .containsEntry("event_key", expectedEventKey)
                    .containsEntry("read_at", null));
            assertThat(stored)
                    .extracting(row -> row.get("recipient_account_id"))
                    .containsExactlyInAnyOrder(manager, fixture.secondManager());

            var page = tenant.runIn(ACME, () -> readNotifications.list(manager, false, PageRequest.of(0, 10)));
            assertThat(page.getContent()).singleElement().satisfies(item -> {
                assertThat(item.type()).isEqualTo(NotificationType.DEFAULT_RESOLVER_CLEARED);
                assertThat(item.targetType()).isEqualTo(NotificationTargetType.PROJECT);
                assertThat(item.targetId()).isEqualTo(project.toString());
                assertThat(item.targetTitle()).isEqualTo(projectKey);
                assertThat(item.text()).isEqualTo(DEFAULT_RESOLVER_CLEARED_TEXT);
                assertThat(item.link()).isEqualTo("/jira-integration/projects/" + project);
            });
        } finally {
            cleanStaleDefaultResolver(fixture);
        }
    }

    @Test
    void AC_001_3_replayedDefaultResolverEventsDoNotDuplicate() {
        var fixture = seedStaleDefaultResolver();
        UUID runId = UUID.randomUUID();
        String expectedEventKey = runId + ":" + project;
        var event = new JiraSyncFinished(ACME, runId);
        try {
            projectSync.onJiraSyncFinished(event);

            assertThat(defaultResolverId()).isNull();
            assertThat(notifications(project)).isEqualTo(2);

            // Replaying the same run with default_resolver_id already cleared stores nothing new.
            projectSync.onJiraSyncFinished(event);
            assertThat(notifications(project)).isEqualTo(2);

            // Even if the stale default Resolver is set again and the same run replays, event_key dedupes it.
            db.update(
                    "UPDATE project SET default_resolver_id = ? WHERE public_id = ?", fixture.staleResolver(), project);
            projectSync.onJiraSyncFinished(event);

            assertThat(defaultResolverId()).isNull();
            var stored = db.queryForList("SELECT * FROM notification WHERE target_id = ?", project.toString());
            assertThat(stored).hasSize(2).allSatisfy(row -> assertThat(row)
                    .containsEntry("type", "DEFAULT_RESOLVER_CLEARED")
                    .containsEntry("event_key", expectedEventKey));
            assertThat(stored)
                    .extracting(row -> row.get("recipient_account_id"))
                    .containsExactlyInAnyOrder(manager, fixture.secondManager());
            assertThat(queued()).isEmpty();
        } finally {
            cleanStaleDefaultResolver(fixture);
        }
    }

    @Test
    void AC_005_1_defaultResolverClearingStaysInApp() {
        var fixture = seedStaleDefaultResolver();
        UUID runId = UUID.randomUUID();
        try {
            projectSync.onJiraSyncFinished(new JiraSyncFinished(ACME, runId));

            var stored = db.queryForList("SELECT * FROM notification WHERE target_id = ?", project.toString());
            assertThat(stored).hasSize(2).allSatisfy(row -> assertThat(row)
                    .containsEntry("type", "DEFAULT_RESOLVER_CLEARED")
                    .containsEntry("target_type", "PROJECT"));
            assertThat(stored)
                    .extracting(row -> row.get("recipient_account_id"))
                    .containsExactlyInAnyOrder(manager, fixture.secondManager());
            assertThat(queued()).isEmpty();
        } finally {
            cleanStaleDefaultResolver(fixture);
        }
    }

    @Test
    void AC_005_9_issueSenderOmitsOpenInJiraWithoutUsableSiteOrKey() {
        List<String> keys = new ArrayList<>();
        try {
            String usableKey = "ITSUP-557-OK";
            keys.add(usableKey);
            tenant.runIn(
                    ACME,
                    () -> issueAssist.handedOver(
                            new IssueNotice(usableKey, "VPN drops", projectKey),
                            Set.of(writer),
                            "Assigned to you",
                            "handover:557:ok"));

            assertThat(queued()).singleElement().satisfies(mail -> {
                assertThat((String) mail.get("body_text"))
                        .contains("Open in T-Solve: https://acme.tsolve.test/issue-assist/" + usableKey)
                        .contains("Open in Jira: https://jira.example.test/browse/" + usableKey)
                        .doesNotContain("Update in Jira");
                assertThat((String) mail.get("body_html"))
                        .contains("Open in T-Solve", "Open in Jira")
                        .doesNotContain("Update in Jira");
            });

            String[] unusableSites = {null, "", "   ", "http://jira.example.test"};
            for (int i = 0; i < unusableSites.length; i++) {
                jobs.update("DELETE FROM email_outbox");
                jira.site = unusableSites[i];
                String issueKey = "ITSUP-557-S" + i;
                keys.add(issueKey);
                String eventKey = "handover:557:site-" + i;
                tenant.runIn(
                        ACME,
                        () -> issueAssist.handedOver(
                                new IssueNotice(issueKey, "VPN drops", projectKey),
                                Set.of(writer),
                                "Assigned to you",
                                eventKey));

                assertThat(db.queryForMap("SELECT * FROM notification WHERE target_id = ?", issueKey))
                        .containsEntry("recipient_account_id", writer)
                        .containsEntry("type", "ISSUE_HANDED_OVER")
                        .containsEntry("target_type", "ISSUE");
                assertThat(queued()).singleElement().satisfies(mail -> {
                    assertThat((String) mail.get("body_text"))
                            .contains("Open in T-Solve: https://acme.tsolve.test/issue-assist/" + issueKey)
                            .doesNotContain("Open in Jira", "Update in Jira", "/browse/");
                    assertThat((String) mail.get("body_html"))
                            .contains("Open in T-Solve", "https://acme.tsolve.test/issue-assist/" + issueKey)
                            .doesNotContain("Open in Jira", "Update in Jira", "/browse/");
                });
            }
        } finally {
            for (String key : keys) {
                db.update("DELETE FROM notification WHERE target_id = ?", key);
            }
        }
    }

    @Test
    void blankIssueKeyStoresLinklessNotificationsAndEmailsWithoutButtons_AC_005_11_BUG_459() {
        // A usable Jira site and Workspace origin: only the missing issue key removes both buttons.
        jira.site = "https://jira.example.test/";
        tenant.runIn(ACME, () -> {
            issueAssist.handedOver(
                    new IssueNotice("   ", "VPN drops", projectKey),
                    Set.of(writer, manager),
                    "Missing key",
                    "handover:557:blank");
            issueAssist.actionFailed(
                    new IssueNotice(null, "VPN drops", projectKey), Set.of(manager), "Missing key", "failed:557:null");
        });

        var handedOver = db.queryForList("SELECT * FROM notification WHERE target_id = ?", "handover:557:blank");
        assertThat(handedOver)
                .extracting(row -> row.get("recipient_account_id"))
                .containsExactlyInAnyOrder(writer, manager);
        assertThat(handedOver).allSatisfy(row -> assertThat(row)
                .containsEntry("type", "ISSUE_HANDED_OVER")
                .containsEntry("target_type", "ISSUE")
                .containsEntry("target_title", "VPN drops")
                .containsEntry("target_key", null)
                .containsEntry("jira_issue_key", null)
                .containsEntry("event_key", "handover:557:blank"));
        assertThat(db.queryForMap("SELECT * FROM notification WHERE target_id = ?", "failed:557:null"))
                .containsEntry("recipient_account_id", manager)
                .containsEntry("type", "ISSUE_ACTION_FAILED")
                .containsEntry("target_key", null);

        var writerPage = tenant.runIn(ACME, () -> readNotifications.list(writer, false, PageRequest.of(0, 10)));
        assertThat(writerPage.getContent()).singleElement().satisfies(item -> {
            assertThat(item.targetType()).isEqualTo(NotificationTargetType.ISSUE);
            assertThat(item.targetId()).isEqualTo("handover:557:blank");
            assertThat(item.link()).isNull();
        });
        var managerPage = tenant.runIn(ACME, () -> readNotifications.list(manager, false, PageRequest.of(0, 10)));
        assertThat(managerPage.getContent()).hasSize(2).allSatisfy(item -> assertThat(item.link())
                .isNull());

        assertThat(queued())
                .extracting(mail -> mail.get("recipient"))
                .containsExactlyInAnyOrder(writerEmail, managerEmail, managerEmail);
        assertThat(queued()).allSatisfy(mail -> {
            assertThat((String) mail.get("subject")).startsWith("[VPN drops] ");
            for (String part : List.of((String) mail.get("body_text"), (String) mail.get("body_html"))) {
                assertThat(part).doesNotContain("Open in Jira", "Open in T-Solve", "/browse/", "/issue-assist/");
            }
        });
    }

    @Test
    void AC_007_3_senderPassesOnlyNotificationSnapshot() {
        String secretSymptom = "SECRET-SYMPTOM customer SSN 123-45-6789";
        String secretRootCause = "SECRET-ROOT-CAUSE token-xyz-99";
        String secretSteps = "SECRET-STEPS reset for private-user@example.test";
        String secretScope = "SECRET-SCOPE payroll-only";
        String secretQuestion = "SECRET-QUESTION payroll ID 998877 asker@private.test";

        UUID ticketId = db.queryForObject(
                """
                INSERT INTO ticket (source_ticket_id, project_id, source, status, writer_id, title, symptoms,
                                    root_cause, resolution_steps, scope, review_due_date)
                VALUES (?, ?, 'SOLUTION_FORM', 'PENDING_REVIEW', ?, 'Login restored', ?, ?, ?, ?, '2026-12-31')
                RETURNING ticket_id
                """,
                UUID.class,
                "SRC-557-P1",
                project,
                writer,
                secretSymptom,
                secretRootCause,
                secretSteps,
                secretScope);
        Instant closedAt = Instant.now().minus(Duration.ofDays(10)).truncatedTo(ChronoUnit.SECONDS);
        UUID gapId = insertClosedGapWithSignals("VPN drops after sleep", writer, closedAt, secretQuestion);
        UUID triggerSignal = insertUngroupedGapSignal(secretQuestion, closedAt.plus(Duration.ofDays(3)));
        try {
            decide(ticketId, Action.REJECTED, "Add clear steps");
            tenant.runIn(ACME, () -> gapGrouping.group(triggerSignal));

            Map<String, Object> ticketRow = row(ticketId);
            assertThat(ticketRow)
                    .containsOnlyKeys(
                            "notification_id",
                            "recipient_account_id",
                            "type",
                            "target_type",
                            "target_id",
                            "target_title",
                            "target_key",
                            "jira_issue_key",
                            "project_name",
                            "text",
                            "event_key",
                            "created_at",
                            "read_at")
                    .containsEntry("type", "SOLUTION_REJECTED")
                    .containsEntry("target_title", "Login restored")
                    .containsEntry("target_key", "SRC-557-P1")
                    .containsEntry("jira_issue_key", "SRC-557-P1")
                    .containsEntry("project_name", projectKey)
                    .containsEntry("text", "Add clear steps");
            assertThat(ticketRow.values().toString())
                    .doesNotContain(secretSymptom, secretRootCause, secretSteps, secretScope, "123-45-6789");

            assertThat(queued()).singleElement().satisfies(mail -> {
                String combined = mail.get("subject") + "\n" + mail.get("body_text") + "\n" + mail.get("body_html");
                assertThat(combined)
                        .contains("Login restored", "Add clear steps", "SRC-557-P1", projectKey)
                        .doesNotContain(
                                secretSymptom,
                                secretRootCause,
                                secretSteps,
                                secretScope,
                                "123-45-6789",
                                "private-user@example.test",
                                secretQuestion);
            });

            Map<String, Object> gapRow = row(gapId);
            assertThat(gapRow)
                    .containsEntry("type", "KNOWLEDGE_GAP_REOPENED")
                    .containsEntry("target_type", "KNOWLEDGE_GAP")
                    .containsEntry("target_id", gapId.toString())
                    .containsEntry("target_title", "VPN drops after sleep")
                    .containsEntry("project_name", departmentName)
                    .containsEntry("text", "Reopened after 3 new signals");
            assertThat(gapRow.values().toString())
                    .doesNotContain(secretQuestion, "998877", "asker@private.test", "VPN Reconnect Solution");
        } finally {
            cleanGap(gapId, triggerSignal);
        }
    }

    private final JobRunrRuntime runtime = mock(JobRunrRuntime.class);

    private ReviewExpiryJobHandler jobHandler(ReviewDeadlineNotifier notifier) {
        WorkerTenantService workers = mock(WorkerTenantService.class);
        when(workers.isWorkspaceActive(ACME)).thenReturn(true);
        // 2026-12-09 12:00 UTC is Wednesday 19:00 in Asia/Ho_Chi_Minh.
        Clock clock = Clock.fixed(Instant.parse("2026-12-09T12:00:00Z"), ZoneOffset.UTC);
        return new ReviewExpiryJobHandler(
                workers,
                (workspace, action) -> tenant.runIn(workspace, action),
                context.getBean(ReviewExpiryService.class),
                context.getBean(ReviewDeadlineService.class),
                notifier,
                runtime,
                clock,
                FixedWorkingHours.DEFAULT);
    }

    private UUID dueTicket(String key, String status, String due) {
        UUID id = ticket(key, status);
        db.update("UPDATE ticket SET review_due_date = ?::date WHERE ticket_id = ?", due, id);
        return id;
    }

    private void assign(UUID ticket, UUID assignee) {
        tenant.runIn(ACME, () -> decisions.assignUpdate(REVIEWER_ID, Set.of(project), ticket, assignee));
    }

    /** An Active Resolver with a Project membership, so the assignee rules of AC-018.2 pass. */
    private UUID resolver(String name) {
        UUID id = UUID.randomUUID();
        account(id, id + "@example.test", name);
        db.update("INSERT INTO user_role (user_id, role, assigned_at) VALUES (?, 'TICKET_RESOLVER', now())", id);
        db.update(
                "INSERT INTO project_membership (user_id, project_id, role_in_project) VALUES (?, ?, 'MEMBER')",
                id,
                project);
        return id;
    }

    private void decide(UUID ticket, Action action, String feedback) {
        tenant.runIn(ACME, () -> decisions.decide(REVIEWER_ID, Set.of(project), List.of(ticket), action, feedback));
    }

    private SolutionFormSubmission submission(String key) {
        return new SolutionFormSubmission(
                project,
                key,
                "Login restored",
                writer,
                "Linh",
                "linh@example.test",
                sections(),
                SolutionScope.DEPARTMENT);
    }

    private static SolutionSections sections() {
        return new SolutionSections("Login failed", "Token", "Refresh token", "", "Users");
    }

    private UUID ticket(String key) {
        return ticket(key, "PENDING_REVIEW");
    }

    private UUID ticket(String key, String status) {
        return db.queryForObject("""
            INSERT INTO ticket (source_ticket_id, project_id, source, status, writer_id, title, symptoms,
                                root_cause, resolution_steps, scope, review_due_date)
            VALUES (?, ?, 'SOLUTION_FORM', ?, ?, 'Login restored', 'Login failed', 'Token',
                    'Refresh token', 'Users', '2026-12-31')
            RETURNING ticket_id
            """, UUID.class, key, project, status, writer);
    }

    private UUID decisionId(UUID ticket) {
        return db.queryForObject(
                "SELECT ticket_decision_id FROM ticket_decision WHERE ticket_id = ?", UUID.class, ticket);
    }

    private Map<String, Object> row(UUID ticket) {
        return db.queryForMap("SELECT * FROM notification WHERE target_id = ?", ticket.toString());
    }

    private int notifications(UUID ticket) {
        return db.queryForObject(
                "SELECT count(*) FROM notification WHERE target_id = ?", Integer.class, ticket.toString());
    }

    private List<Map<String, Object>> queued() {
        return jobs.queryForList("SELECT * FROM email_outbox ORDER BY created_at, email_outbox_id");
    }

    private Map<String, Object> mailOf(String key) {
        return queued().stream()
                .filter(mail -> ((String) mail.get("subject")).contains(key))
                .findFirst()
                .orElseThrow();
    }

    private void account(UUID id, String email, String name) {
        db.update(
                "INSERT INTO app_user (id, email, full_name, status, created_at) VALUES (?, ?, ?, 'ACTIVE', now())",
                id,
                email,
                name);
    }

    private static String unitVector() {
        float[] vector = new float[GapVectors.DIMENSIONS];
        vector[0] = 1f;
        return GapVectors.literal(vector);
    }

    private UUID insertOpenGap(String title, UUID assigneeId, LocalDate dueDate, Instant createdAt) {
        UUID gapId = UUID.randomUUID();
        db.update(
                """
                INSERT INTO knowledge_gap_topic (
                    knowledge_gap_topic_id, department_id, title, centre, status,
                    signal_count, last_signal_at, assignee_id, due_date, assigned_by, assigned_at, created_at)
                VALUES (?, ?, ?, CAST(? AS vector), 'OPEN', 1, ?, ?, ?, ?, ?, ?)
                """,
                gapId,
                departmentPublicId,
                title,
                unitVector(),
                Timestamp.from(createdAt),
                assigneeId,
                dueDate == null ? null : Date.valueOf(dueDate),
                assigneeId == null ? null : manager,
                assigneeId == null ? null : Timestamp.from(createdAt),
                Timestamp.from(createdAt));
        return gapId;
    }

    private UUID insertClosedGapWithSignals(String title, UUID assigneeId, Instant closedAt, String signalText) {
        UUID gapId = UUID.randomUUID();
        Instant createdAt = closedAt.minus(Duration.ofDays(2));
        LocalDate dueDate = LocalDate.now(WORKSPACE_ZONE).plusDays(5);
        db.update(
                """
                INSERT INTO knowledge_gap_topic (
                    knowledge_gap_topic_id, department_id, title, centre, status,
                    signal_count, last_signal_at, assignee_id, due_date, assigned_by, assigned_at,
                    closed_at, closed_by, link_type, link_id, link_title, created_at)
                VALUES (?, ?, ?, CAST(? AS vector), 'CLOSED', 3, ?, ?, ?, ?, ?, ?, ?, 'SOLUTION', ?, ?, ?)
                """,
                gapId,
                departmentPublicId,
                title,
                unitVector(),
                Timestamp.from(closedAt.plus(Duration.ofDays(2))),
                assigneeId,
                Date.valueOf(dueDate),
                manager,
                Timestamp.from(createdAt),
                Timestamp.from(closedAt),
                manager,
                UUID.randomUUID(),
                "VPN Reconnect Solution",
                Timestamp.from(createdAt));
        insertGroupedGapSignal(gapId, signalText, closedAt.minus(Duration.ofDays(1)));
        insertGroupedGapSignal(gapId, signalText, closedAt.plus(Duration.ofDays(1)));
        insertGroupedGapSignal(gapId, signalText, closedAt.plus(Duration.ofDays(2)));
        return gapId;
    }

    private void insertGroupedGapSignal(UUID topicId, String text, Instant occurredAt) {
        db.update(
                """
                INSERT INTO knowledge_gap_signal (
                    kind, source_ref, department_id, text, vector, occurred_at, received_at, topic_id)
                VALUES ('CHATBOT_WEB', ?, ?, ?, CAST(? AS vector), ?, ?, ?)
                """,
                "ports-kg-" + UUID.randomUUID(),
                departmentPublicId,
                text,
                unitVector(),
                Timestamp.from(occurredAt),
                Timestamp.from(occurredAt),
                topicId);
    }

    private UUID insertUngroupedGapSignal(String text, Instant occurredAt) {
        return db.queryForObject(
                """
                INSERT INTO knowledge_gap_signal (
                    kind, source_ref, department_id, text, vector, occurred_at, received_at)
                VALUES ('CHATBOT_WEB', ?, ?, ?, CAST(? AS vector), ?, ?)
                RETURNING knowledge_gap_signal_id
                """,
                UUID.class,
                "ports-kg-" + UUID.randomUUID(),
                departmentPublicId,
                text,
                unitVector(),
                Timestamp.from(occurredAt),
                Timestamp.from(occurredAt));
    }

    private void cleanGap(UUID gapId, UUID ungroupedSignalId) {
        db.update("DELETE FROM notification WHERE target_id = ?", gapId.toString());
        db.update(
                "DELETE FROM knowledge_gap_signal WHERE topic_id = ? OR knowledge_gap_signal_id = ?",
                gapId,
                ungroupedSignalId);
        db.update("DELETE FROM knowledge_gap_topic WHERE knowledge_gap_topic_id = ?", gapId);
    }

    private StaleDefaultResolverFixture seedStaleDefaultResolver() {
        UUID secondManager = UUID.randomUUID();
        UUID staleResolver = UUID.randomUUID();
        account(secondManager, secondManager + "@example.test", "An");
        db.update(
                "INSERT INTO project_membership (user_id, project_id, role_in_project) VALUES (?, ?,"
                        + " 'PROJECT_MANAGER')",
                secondManager,
                project);
        account(staleResolver, staleResolver + "@example.test", "Former Resolver");
        db.update("UPDATE project SET default_resolver_id = ? WHERE public_id = ?", staleResolver, project);
        return new StaleDefaultResolverFixture(secondManager, staleResolver);
    }

    private UUID defaultResolverId() {
        return db.queryForObject("SELECT default_resolver_id FROM project WHERE public_id = ?", UUID.class, project);
    }

    private void cleanStaleDefaultResolver(StaleDefaultResolverFixture fixture) {
        db.update("DELETE FROM notification WHERE target_id = ?", project.toString());
        db.update("UPDATE project SET default_resolver_id = NULL WHERE public_id = ?", project);
        db.update("DELETE FROM project_membership WHERE user_id = ?", fixture.secondManager());
        db.update("DELETE FROM app_user WHERE id IN (?, ?)", fixture.secondManager(), fixture.staleResolver());
    }

    private record StaleDefaultResolverFixture(UUID secondManager, UUID staleResolver) {}
}
