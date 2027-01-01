package vn.tsolve.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static vn.tsolve.identity.TwoTenantDatabases.ACME;
import static vn.tsolve.identity.TwoTenantDatabases.BETA;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import liquibase.integration.spring.SpringLiquibase;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.identity.TwoTenantDatabases;
import vn.tsolve.identity.dto.DirectoryAccount;
import vn.tsolve.identity.service.AccountDirectory;
import vn.tsolve.knowledgegap.service.AssigneeOption;
import vn.tsolve.knowledgegap.service.KnowledgeGapAssignees;
import vn.tsolve.notification.dto.NotificationStored;
import vn.tsolve.notification.dto.NotificationTarget;
import vn.tsolve.notification.dto.NotificationTargetType;
import vn.tsolve.notification.dto.NotificationType;
import vn.tsolve.notification.service.NotificationService;
import vn.tsolve.platform.dto.WorkspaceStatus;
import vn.tsolve.platform.dto.WorkspaceSummary;
import vn.tsolve.platform.service.WorkspaceCatalog;
import vn.tsolve.tracker.dto.JiraAccount;
import vn.tsolve.tracker.service.JiraServiceAccount;
import vn.tsolve.worker.WorkerJobsDatabase;
import vn.tsolve.worker.client.SmtpEmailSender;
import vn.tsolve.worker.config.EmailOutboxProperties;
import vn.tsolve.worker.dto.EmailOutboxDispatchRequest;
import vn.tsolve.worker.dto.OutboundEmail;
import vn.tsolve.worker.repository.EmailOutboxRepository;
import vn.tsolve.worker.service.EmailOutboxService;
import vn.tsolve.worker.service.WorkerTenantService;
import vn.tsolve.worker.service.impl.EmailOutboxDispatchHandler;
import vn.tsolve.worker.service.impl.EmailOutboxServiceImpl;
import vn.tsolve.worker.support.FixedWorkerTenantService;

/**
 * Action emails (STORY-005, STORY-007): real tenant databases for the stored rows and the Accounts, the real worker
 * email outbox in a separate Jobs database for the queued mail, and the worker dispatch handler for the retry.
 */
@ExtendWith(OutputCaptureExtension.class)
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
class NotificationEmailOutboxIT {

    private static final EnumSet<NotificationType> EMAIL_TYPES = EnumSet.of(
            NotificationType.ISSUE_HANDED_OVER,
            NotificationType.ISSUE_ACTION_FAILED,
            NotificationType.REVIEW_DEADLINE_NEAR,
            NotificationType.SOLUTION_CHANGES_REQUESTED,
            NotificationType.SOLUTION_REJECTED,
            NotificationType.SOLUTION_NEEDS_UPDATE,
            NotificationType.SOLUTION_UPDATE_ASSIGNED,
            NotificationType.JIRA_APP_REMOVED);

    private final UUID recipient = UUID.randomUUID();
    private final UUID otherRecipient = UUID.randomUUID();
    private final String recipientEmail = recipient + "@example.test";
    private final String otherEmail = otherRecipient + "@example.test";
    private final String ticketId = UUID.randomUUID().toString();

    @Autowired
    private TenantContext tenant;

    @Autowired
    private NotificationService service;

    @Autowired
    private PlatformTransactionManager transactions;

    @Autowired
    private ApplicationEventPublisher events;

    @Autowired
    private Fixtures.SwitchableOutbox outbox;

    @Autowired
    private Fixtures.MutableJira jira;

    @Autowired
    private EmailOutboxRepository outboxRepository;

    @Autowired
    private FixedWorkerTenantService workerTenants;

    @Autowired
    private Fixtures.JobsDb jobsDb;

    private JdbcTemplate jobs;

    @BeforeEach
    void cleanJobs() {
        jobs = jobsDb.jdbc();
        jobs.update("DELETE FROM email_outbox");
        outbox.failing = null;
        jira.site = "https://jira.example.test/";
    }

    @AfterEach
    void cleanOwnRows() {
        for (var db : List.of(TwoTenantDatabases.tenantA(), TwoTenantDatabases.tenantB())) {
            db.update("DELETE FROM notification WHERE recipient_account_id IN (?, ?)", recipient, otherRecipient);
            db.update("DELETE FROM app_user WHERE id IN (?, ?)", recipient, otherRecipient);
        }
        jobs.update("DELETE FROM email_outbox");
    }

    @Test
    void AC_001_3_replayDoesNotQueueAgain() {
        account(TwoTenantDatabases.tenantA(), recipient, recipientEmail, "Linh", "ACTIVE");

        tenant.runIn(
                ACME,
                () -> service.notify(
                        Set.of(recipient), NotificationType.SOLUTION_REJECTED, solution(), "r", "same-action"));
        tenant.runIn(
                ACME,
                () -> service.notify(
                        Set.of(recipient), NotificationType.SOLUTION_REJECTED, solution(), "r", "same-action"));

        assertThat(notifications(TwoTenantDatabases.tenantA())).isEqualTo(1);
        assertThat(queued()).hasSize(1);
        // Without an event key every call is a new notification and a new email.
        tenant.runIn(
                ACME,
                () -> service.notify(Set.of(recipient), NotificationType.SOLUTION_REJECTED, solution(), "r", null));
        tenant.runIn(
                ACME,
                () -> service.notify(Set.of(recipient), NotificationType.SOLUTION_REJECTED, solution(), "r", null));
        assertThat(queued()).hasSize(3);
    }

    @Test
    void AC_005_1_queuesOnceAfterCommitOnlyForEmailTypes() {
        var db = TwoTenantDatabases.tenantA();
        account(db, recipient, recipientEmail, "Linh", "ACTIVE");
        var sender = new TransactionTemplate(transactions);

        // Rolled back: no notification, no email. Committed: one row and, only after it, one email.
        tenant.runIn(
                ACME,
                () -> sender.executeWithoutResult(status -> {
                    service.notify(Set.of(recipient), NotificationType.SOLUTION_REJECTED, solution(), "no", "rolled");
                    status.setRollbackOnly();
                }));
        assertThat(queued()).isEmpty();
        tenant.runIn(
                ACME,
                () -> sender.executeWithoutResult(status -> {
                    service.notify(
                            Set.of(recipient), NotificationType.SOLUTION_REJECTED, solution(), "yes", "committed");
                    assertThat(queued()).isEmpty();
                }));
        assertThat(queued()).singleElement().satisfies(mail -> {
            assertThat(mail).containsEntry("workspace_id", ACME).containsEntry("recipient", recipientEmail);
            assertThat((String) mail.get("subject")).isEqualTo("[SRC-12] Your ticket was rejected");
            assertThat((String) mail.get("body_text"))
                    .contains("Hi Linh,", "yes", "Acme Corp")
                    .containsSubsequence(
                            "Update in Jira: https://jira.example.test/browse/JIRA-77",
                            "Open in T-Solve: https://acme.tsolve.test/tickets/" + ticketId);
            assertThat((String) mail.get("body_html"))
                    .contains("Rejection reason", "yes", "Acme Corp")
                    .contains(
                            "https://jira.example.test/browse/JIRA-77", "https://acme.tsolve.test/tickets/" + ticketId);
        });
        jobs.update("DELETE FROM email_outbox");

        // Every catalogue type: exactly the eight "Email: yes" types queue one email each, the rest only store a row.
        tenant.runIn(ACME, () -> {
            for (var type : NotificationType.values()) {
                service.notify(Set.of(recipient), type, target(type), null, null);
            }
        });
        assertThat(notifications(db)).isEqualTo(15);
        assertThat(queued()).hasSize(EMAIL_TYPES.size());
        var subjects = queued().stream().map(row -> (String) row.get("subject")).toList();
        assertThat(subjects)
                .containsExactlyInAnyOrder(
                        "[OPS-251] Issue handed to you",
                        "[OPS-251] Action failed in Jira",
                        "[SRC-12] Review deadline is near",
                        "[SRC-12] Changes requested for your ticket",
                        "[SRC-12] Your ticket was rejected",
                        "[SRC-12] Solution needs update",
                        "[SRC-12] Solution update assigned to you",
                        "[fake.atlassian.net] Jira App removed");
    }

    @Test
    void AC_005_6_logsOnlyTypeAndIdAndKeepsRow(CapturedOutput output) {
        var db = TwoTenantDatabases.tenantA();
        account(db, recipient, recipientEmail, "Linh", "ACTIVE");
        account(db, otherRecipient, otherEmail, "Mai", "ACTIVE");
        outbox.failing = recipientEmail;

        tenant.runIn(
                ACME,
                () -> service.notify(
                        Set.of(recipient, otherRecipient),
                        NotificationType.SOLUTION_REJECTED,
                        solution(),
                        "Private reviewer comment",
                        "failing"));

        // Both inbox rows stay; the failure of the first recipient does not stop the second.
        assertThat(notifications(db)).isEqualTo(2);
        assertThat(queued()).singleElement().satisfies(mail -> assertThat(mail).containsEntry("recipient", otherEmail));
        var failedId = db.queryForObject(
                "SELECT notification_id FROM notification WHERE recipient_account_id = ?", UUID.class, recipient);
        assertThat(output.getAll())
                .contains("SOLUTION_REJECTED", failedId.toString())
                .doesNotContain(recipientEmail, "Private reviewer comment", "Fix login", "outbox-secret");
    }

    @Test
    void AC_005_7_workerRetriesWithoutChangingInbox() {
        var db = TwoTenantDatabases.tenantA();
        account(db, recipient, recipientEmail, "Linh", "ACTIVE");
        tenant.runIn(
                ACME,
                () -> service.notify(Set.of(recipient), NotificationType.SOLUTION_REJECTED, solution(), "r", "retry"));
        var before = db.queryForMap("SELECT * FROM notification WHERE recipient_account_id = ?", recipient);
        var props = new EmailOutboxProperties(
                Duration.ofSeconds(30),
                List.of(Duration.ofMinutes(5), Duration.ofMinutes(15)),
                Duration.ofMinutes(5),
                20,
                Duration.ofDays(30));

        var failing = mock(SmtpEmailSender.class);
        doThrow(new SmtpEmailSender.DeliveryException()).when(failing).send(any());
        dispatcher(failing, props, Clock.systemUTC()).run(new EmailOutboxDispatchRequest());
        assertThat(jobs.queryForMap("SELECT status, attempt_count FROM email_outbox"))
                .containsEntry("status", "PENDING")
                .containsEntry("attempt_count", 1);

        var working = mock(SmtpEmailSender.class);
        var later = Clock.fixed(Instant.now().plus(Duration.ofHours(1)), ZoneOffset.UTC);
        dispatcher(working, props, later).run(new EmailOutboxDispatchRequest());
        org.mockito.Mockito.verify(working).send(any());
        assertThat(jobs.queryForMap("SELECT status, attempt_count FROM email_outbox"))
                .containsEntry("status", "SENT")
                .containsEntry("attempt_count", 2);
        assertThat(db.queryForMap("SELECT * FROM notification WHERE recipient_account_id = ?", recipient))
                .isEqualTo(before);
    }

    @Test
    void AC_005_8_skipsAccountWithoutEmail() {
        var db = TwoTenantDatabases.tenantA();
        account(db, recipient, "", "Linh", "ACTIVE");
        account(db, otherRecipient, otherEmail, "Mai", "ACTIVE");

        tenant.runIn(
                ACME,
                () -> service.notify(
                        Set.of(recipient, otherRecipient),
                        NotificationType.SOLUTION_REJECTED,
                        solution(),
                        "r",
                        "noemail"));

        assertThat(notifications(db)).isEqualTo(2);
        assertThat(queued()).singleElement().satisfies(mail -> assertThat(mail).containsEntry("recipient", otherEmail));
    }

    @Test
    void AC_007_2_queuesOnlyWithinCapturedWorkspace() {
        var acme = TwoTenantDatabases.tenantA();
        var beta = TwoTenantDatabases.tenantB();
        account(acme, recipient, recipientEmail, "Linh", "ACTIVE");
        account(beta, recipient, "beta-" + recipientEmail, "Other Linh", "ACTIVE");
        var sender = new TransactionTemplate(transactions);

        tenant.runIn(BETA, () -> {
            sender.executeWithoutResult(status -> tenant.runIn(
                    ACME,
                    () -> service.notify(
                            Set.of(recipient), NotificationType.SOLUTION_REJECTED, solution(), "r", "captured")));
            assertThat(tenant.currentWorkspaceId()).contains(BETA);
        });

        assertThat(notifications(acme)).isEqualTo(1);
        assertThat(notifications(beta)).isZero();
        assertThat(queued()).singleElement().satisfies(mail -> {
            assertThat(mail).containsEntry("workspace_id", ACME).containsEntry("recipient", recipientEmail);
            assertThat((String) mail.get("body_text")).contains("Hi Linh,", "Acme Corp", "https://acme.tsolve.test/");
        });
        assertThat(tenant.currentWorkspaceId()).isEmpty();
    }

    @Test
    void AC_007_4_rechecksInactiveAccountBeforeQueue() {
        var db = TwoTenantDatabases.tenantA();
        account(db, recipient, recipientEmail, "Linh", "ACTIVE");
        tenant.runIn(
                ACME,
                () -> service.notify(Set.of(recipient), NotificationType.SOLUTION_REJECTED, solution(), "r", "before"));
        var stored = db.queryForObject(
                "SELECT notification_id FROM notification WHERE recipient_account_id = ?", UUID.class, recipient);
        // While the Account is Active the delivery event queues its email.
        assertThat(queued()).hasSize(1);
        jobs.update("DELETE FROM email_outbox");
        var entry = new NotificationStored.Entry(
                stored, recipient, NotificationType.SOLUTION_REJECTED, solution(), "r", Instant.now());
        events.publishEvent(new NotificationStored(ACME, List.of(entry)));
        assertThat(queued()).hasSize(1);
        jobs.update("DELETE FROM email_outbox");

        // The Account is deactivated between the committed row and the email: no email, the row is preserved.
        db.update("UPDATE app_user SET status = 'DEACTIVATED' WHERE id = ?", recipient);
        events.publishEvent(new NotificationStored(ACME, List.of(entry)));

        assertThat(queued()).isEmpty();
        assertThat(notifications(db)).isEqualTo(1);
    }

    private EmailOutboxDispatchHandler dispatcher(SmtpEmailSender sender, EmailOutboxProperties props, Clock clock) {
        var beans = new StaticListableBeanFactory();
        beans.addBean("sender", sender);
        WorkerTenantService tenants = workerTenants;
        return new EmailOutboxDispatchHandler(
                outboxRepository, tenants, beans.getBeanProvider(SmtpEmailSender.class), props, clock);
    }

    private NotificationTarget solution() {
        return new NotificationTarget(
                NotificationTargetType.SOLUTION, ticketId, "Fix login", "SRC-12", "JIRA-77", "Ops");
    }

    private NotificationTarget target(NotificationType type) {
        return switch (type) {
            case ISSUE_HANDED_OVER, ISSUE_ACTION_FAILED ->
                new NotificationTarget(NotificationTargetType.ISSUE, "OPS-251", "Deploy fails", "OPS-251", null, "Ops");
            case KNOWLEDGE_GAP_ASSIGNED, KNOWLEDGE_GAP_REOPENED ->
                new NotificationTarget(
                        NotificationTargetType.KNOWLEDGE_GAP, UUID.randomUUID().toString(), "Gap", null, null, null);
            case PROJECT_HANDED_OVER, DEFAULT_RESOLVER_CLEARED ->
                new NotificationTarget(
                        NotificationTargetType.PROJECT, UUID.randomUUID().toString(), "Project", null, null, null);
            case JIRA_APP_REMOVED ->
                new NotificationTarget(
                        NotificationTargetType.WORKSPACE,
                        UUID.randomUUID().toString(),
                        "fake.atlassian.net",
                        null,
                        null,
                        null);
            default -> solution();
        };
    }

    private List<Map<String, Object>> queued() {
        return jobs.queryForList("SELECT * FROM email_outbox ORDER BY created_at, email_outbox_id");
    }

    private int notifications(JdbcTemplate db) {
        return db.queryForObject(
                "SELECT count(*) FROM notification WHERE recipient_account_id IN (?, ?)",
                Integer.class,
                recipient,
                otherRecipient);
    }

    private static void account(JdbcTemplate db, UUID id, String email, String name, String status) {
        db.update(
                "INSERT INTO app_user (id, email, full_name, status, created_at) VALUES (?, ?, ?, ?, now())",
                id,
                email,
                name,
                status);
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class Fixtures {

        // Abstract and instantiated anonymously: WorkspaceJiraServiceAccountTest scans vn.tsolve for every concrete
        // JiraServiceAccount and must find only the workspace bean.
        abstract static class MutableJira implements JiraServiceAccount {
            volatile String site = "https://jira.example.test/";

            @Override
            public Optional<JiraAccount> current() {
                return site == null ? Optional.empty() : Optional.of(new JiraAccount(site, "cloud", "token"));
            }
        }

        /** The real outbox, with one switch to make a recipient's queueing fail. */
        static final class SwitchableOutbox implements EmailOutboxService {
            private final EmailOutboxService delegate;
            volatile String failing;

            SwitchableOutbox(EmailOutboxService delegate) {
                this.delegate = delegate;
            }

            @Override
            public UUID queue(OutboundEmail email) {
                checkRecipient(email);
                return delegate.queue(email);
            }

            @Override
            public void queueAll(List<OutboundEmail> emails) {
                emails.forEach(this::checkRecipient);
                delegate.queueAll(emails);
            }

            private void checkRecipient(OutboundEmail email) {
                if (email.recipient().equals(failing)) {
                    throw new IllegalStateException("outbox-secret " + email.recipient() + " " + email.subject());
                }
            }
        }

        @Bean
        static BeanFactoryPostProcessor preferRoutingTestContext() {
            return factory ->
                    factory.getBeanDefinition("threadLocalTenantContext").setPrimary(false);
        }

        @Bean
        @Primary
        TenantContext notificationEmailTestContext(TwoTenantDatabases.RoutingTenantScope scope) {
            return new TenantContext() {
                @Override
                public Optional<UUID> currentWorkspaceId() {
                    try {
                        return Optional.of(scope.currentWorkspaceId());
                    } catch (IllegalStateException unbound) {
                        return Optional.empty();
                    }
                }

                @Override
                public UUID requireWorkspaceId() {
                    return scope.currentWorkspaceId();
                }

                @Override
                public <T> T runIn(UUID workspaceId, Supplier<T> action) {
                    return scope.runIn(workspaceId, action);
                }

                @Override
                public void runIn(UUID workspaceId, Runnable action) {
                    scope.runIn(workspaceId, () -> {
                        action.run();
                        return null;
                    });
                }
            };
        }

        @Bean
        @Primary
        WorkspaceCatalog notificationEmailCatalog() {
            var catalog = mock(WorkspaceCatalog.class);
            when(catalog.findById(ACME)).thenReturn(Optional.of(summary(ACME, "acme", "Acme Corp")));
            when(catalog.findById(BETA)).thenReturn(Optional.of(summary(BETA, "beta", "Beta Ltd")));
            return catalog;
        }

        private static WorkspaceSummary summary(UUID id, String site, String company) {
            return new WorkspaceSummary(
                    id,
                    site,
                    company,
                    WorkspaceStatus.ACTIVE,
                    site + ".example",
                    Optional.empty(),
                    Optional.empty(),
                    Optional.empty());
        }

        @Bean
        MutableJira mutableJira() {
            return new MutableJira() {};
        }

        @Bean
        @Primary
        JiraServiceAccount notificationEmailJira(MutableJira jira) {
            return jira;
        }

        record JobsDb(JdbcTemplate jdbc) {}

        @Bean
        JobsDb jobsDb() throws Exception {
            var database = WorkerJobsDatabase.instance();
            var dataSource =
                    new DriverManagerDataSource(database.getJdbcUrl(), database.getUsername(), database.getPassword());
            var migration = new SpringLiquibase();
            migration.setDataSource(dataSource);
            migration.setChangeLog("classpath:db/jobs-changelog/db.changelog-master.yaml");
            migration.afterPropertiesSet();
            return new JobsDb(new JdbcTemplate(dataSource));
        }

        @Bean
        EmailOutboxRepository jobsRepository(JobsDb jobsDb) {
            return new EmailOutboxRepository(jobsDb.jdbc().getDataSource());
        }

        @Bean
        FixedWorkerTenantService workerTenants(TenantContext holder) {
            return new FixedWorkerTenantService(new HashSet<>(Set.of(ACME, BETA)), Set.of(), holder);
        }

        @Bean
        SwitchableOutbox switchableOutbox(EmailOutboxRepository repository, FixedWorkerTenantService tenants) {
            return new SwitchableOutbox(new EmailOutboxServiceImpl(repository, tenants, Clock.systemUTC()));
        }

        // Primary: stays the one used here once identity ships its adapter (knowledge-gap Task 22).
        @Bean
        @Primary
        KnowledgeGapAssignees notificationSenderKnowledgeGapAssignees(AccountDirectory accounts) {
            return new KnowledgeGapAssignees() {
                @Override
                public List<AssigneeOption> search(String q, int limit) {
                    return List.of();
                }

                @Override
                public boolean isEligible(UUID accountId) {
                    if (accountId == null) {
                        return false;
                    }
                    return accounts.findById(accountId)
                            .map(DirectoryAccount::active)
                            .orElse(false);
                }
            };
        }
    }
}
