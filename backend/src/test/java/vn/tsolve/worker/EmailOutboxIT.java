package vn.tsolve.worker;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.channels.ServerSocketChannel;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.IntStream;
import liquibase.integration.spring.SpringLiquibase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import vn.tsolve.common.tenant.ThreadLocalTenantContext;
import vn.tsolve.worker.client.SmtpEmailSender;
import vn.tsolve.worker.config.EmailOutboxConfiguration;
import vn.tsolve.worker.config.EmailOutboxProperties;
import vn.tsolve.worker.config.JobRunrRuntime;
import vn.tsolve.worker.config.WorkerConfiguration;
import vn.tsolve.worker.dto.EmailOutboxDispatchRequest;
import vn.tsolve.worker.dto.OutboundEmail;
import vn.tsolve.worker.exception.EmailOutboxUnavailableException;
import vn.tsolve.worker.exception.InvalidOutboundEmailException;
import vn.tsolve.worker.repository.EmailOutboxRepository;
import vn.tsolve.worker.service.EmailOutboxService;
import vn.tsolve.worker.service.WorkerTenantService;
import vn.tsolve.worker.service.impl.EmailOutboxDispatchHandler;
import vn.tsolve.worker.service.impl.EmailOutboxRegistration;
import vn.tsolve.worker.service.impl.EmailOutboxServiceImpl;
import vn.tsolve.worker.support.FixedWorkerTenantService;

class EmailOutboxIT {
    private static final UUID WORKSPACE = UUID.randomUUID();
    private static final Instant NOW = Instant.parse("2026-11-14T00:00:00Z");

    @Test
    void storesEveryBatchEmailPendingInTheWorkspace_BUG_654() throws Exception {
        var dataSource = jobs();
        var jdbc = new JdbcTemplate(dataSource);
        var tenants =
                new FixedWorkerTenantService(Set.of(WORKSPACE), Set.of(), new ThreadLocalTenantContext(id -> true));
        var service = new EmailOutboxServiceImpl(new EmailOutboxRepository(dataSource), tenants, clock);
        var emails = List.of(
                new OutboundEmail("writer@example.test", "First", "One", null),
                new OutboundEmail("other@example.test", "Second", "Two", "<p>Two</p>"));

        tenants.runIn(WORKSPACE, () -> service.queueAll(emails));

        var rows = jdbc.queryForList("select * from email_outbox order by subject");
        assertThat(rows).hasSize(emails.size());
        for (int i = 0; i < emails.size(); i++) {
            var email = emails.get(i);
            assertThat(rows.get(i))
                    .containsEntry("workspace_id", WORKSPACE)
                    .containsEntry("status", "PENDING")
                    .containsEntry("attempt_count", 0)
                    .containsEntry("recipient", email.recipient())
                    .containsEntry("subject", email.subject())
                    .containsEntry("body_text", email.bodyText())
                    .containsEntry("body_html", email.bodyHtml())
                    .containsEntry("created_at", Timestamp.from(NOW))
                    .containsEntry("next_attempt_at", Timestamp.from(NOW));
        }
    }

    @Test
    void rollsBackTheBatchWhenOneRowFails_BUG_654() throws Exception {
        var dataSource = jobs();
        var jdbc = new JdbcTemplate(dataSource);
        var tenants =
                new FixedWorkerTenantService(Set.of(WORKSPACE), Set.of(), new ThreadLocalTenantContext(id -> true));
        var service = new EmailOutboxServiceImpl(new EmailOutboxRepository(dataSource), tenants, clock);
        // PostgreSQL rejects a zero byte in text after both emails pass validation.
        var emails = List.of(
                new OutboundEmail("writer@example.test", "First", "One", null),
                new OutboundEmail("other@example.test", "Second", "Two\0", null));

        tenants.runIn(WORKSPACE, () -> assertThatThrownBy(() -> service.queueAll(emails))
                .isInstanceOf(EmailOutboxUnavailableException.class));

        assertThat(jdbc.queryForObject("select count(*) from email_outbox", Integer.class))
                .isZero();
    }

    @Test
    @DisplayName("AC-004.13 AC-004.9 AC-004.12 deliver the suspension notice and hold ordinary mail")
    void deliversSuspensionWhileHoldingTenantMail_AC_004_13() throws Exception {
        var dataSource = jobs();
        var jdbc = new JdbcTemplate(dataSource);
        var repository = new EmailOutboxRepository(dataSource);
        var tenants =
                new FixedWorkerTenantService(Set.of(), Set.of(WORKSPACE), new ThreadLocalTenantContext(id -> true));
        var mailpit = WorkerMailpit.instance();
        mailpit.clear();
        UUID tenantId = queue(repository, tenants, "Ordinary workspace mail");
        var notice = new OutboundEmail(
                "admin@example.test",
                "Your T-Solve workspace sample was suspended",
                "The workspace was suspended at 00:00 UTC for operational reasons. "
                        + "Contact your T-Solve representative for assistance.",
                null);
        EmailOutboxService service = new EmailOutboxServiceImpl(repository, tenants, clock);

        assertThat(tenants.currentWorkspaceId()).isEmpty();
        UUID platformId = service.queuePlatform(notice);

        assertThat(tenants.currentWorkspaceId()).isEmpty();
        assertThat(platformId).isNotNull().isNotEqualTo(tenantId);
        assertThat(jdbc.queryForObject("select count(*) from email_outbox", Integer.class))
                .isEqualTo(2);
        String rowById = "select * from email_outbox where email_outbox_id = ?";
        var pending = jdbc.queryForMap(rowById, platformId);
        assertThat(pending)
                .containsEntry("workspace_id", null)
                .containsEntry("status", "PENDING")
                .containsEntry("attempt_count", 0)
                .containsEntry("claimed_at", null)
                .containsEntry("finished_at", null)
                .containsEntry("recipient", notice.recipient())
                .containsEntry("subject", notice.subject())
                .containsEntry("body_text", notice.bodyText())
                .containsEntry("body_html", notice.bodyHtml());
        assertThat(((Timestamp) pending.get("created_at")).toInstant()).isEqualTo(NOW);
        assertThat(((Timestamp) pending.get("next_attempt_at")).toInstant()).isEqualTo(NOW);

        dispatcher(repository, tenants, mailpit.sender()).run(new EmailOutboxDispatchRequest());

        var sent = jdbc.queryForMap(rowById, platformId);
        assertThat(sent)
                .containsEntry("workspace_id", null)
                .containsEntry("status", "SENT")
                .containsEntry("attempt_count", 1)
                .containsEntry("claimed_at", null);
        assertThat(((Timestamp) sent.get("finished_at")).toInstant()).isEqualTo(NOW);
        var message = mailpit.onlyMessage();
        assertThat(message.getAllRecipients()).extracting(Object::toString).containsExactly(notice.recipient());
        assertThat(message.getSubject()).isEqualTo(notice.subject());
        assertThat(jdbc.queryForMap(rowById, tenantId))
                .containsEntry("workspace_id", WORKSPACE)
                .containsEntry("status", "PENDING")
                .containsEntry("attempt_count", 0)
                .containsEntry("claimed_at", null)
                .containsEntry("finished_at", null);
    }

    @Test
    @DisplayName("AC-004.1 Jobs Liquibase stores one complete PENDING row and survives a second startup")
    void queuesInJobsDatabase() {
        var database = WorkerJobsDatabase.instance();
        var jdbc = new JdbcTemplate(
                new DriverManagerDataSource(database.getJdbcUrl(), database.getUsername(), database.getPassword()));
        var tenants =
                new FixedWorkerTenantService(Set.of(WORKSPACE), Set.of(), new ThreadLocalTenantContext(id -> true));
        var runner = new ApplicationContextRunner()
                .withUserConfiguration(WorkerConfiguration.class, EmailOutboxConfiguration.class)
                .withBean(WorkerTenantService.class, () -> tenants)
                .withPropertyValues(
                        "tsolve.worker.enabled=true",
                        "tsolve.worker.jdbc-url=" + database.getJdbcUrl(),
                        "tsolve.worker.username=" + database.getUsername(),
                        "tsolve.worker.password=" + database.getPassword());
        runner.run(context -> {
            assertThat(context).hasNotFailed();
            jdbc.update("delete from email_outbox");
            assertThat(context.getBean(JobRunrRuntime.class).isAutoStartup()).isFalse();
            var service = new EmailOutboxServiceImpl(
                    context.getBean(EmailOutboxRepository.class), tenants, Clock.fixed(NOW, ZoneOffset.UTC));
            tenants.runIn(WORKSPACE, () -> {
                UUID id = service.queue(
                        new OutboundEmail("Writer <writer@example.test>", "Subject", "Text", "<p>Text</p>"));
                var row = jdbc.queryForMap("select * from email_outbox where email_outbox_id = ?", id);
                assertThat(row)
                        .containsEntry("workspace_id", WORKSPACE)
                        .containsEntry("status", "PENDING")
                        .containsEntry("attempt_count", 0)
                        .containsEntry("recipient", "writer@example.test")
                        .containsEntry("subject", "Subject")
                        .containsEntry("body_text", "Text")
                        .containsEntry("body_html", "<p>Text</p>")
                        .containsEntry("finished_at", null);
                assertThat(((Timestamp) row.get("created_at")).toInstant()).isEqualTo(NOW);
                assertThat(((Timestamp) row.get("next_attempt_at")).toInstant()).isEqualTo(NOW);
                assertThatThrownBy(() -> service.queue(
                                new OutboundEmail("a@example.test,b@example.test", "Subject", "Text", null)))
                        .isInstanceOf(InvalidOutboundEmailException.class);
                assertThat(jdbc.queryForObject("select count(*) from email_outbox", Integer.class))
                        .isEqualTo(1);
            });
            assertThat(jdbc.queryForObject(
                            "select count(*) from databasechangelog where id = '001-email-outbox'", Integer.class))
                    .isEqualTo(1);
            assertThat(jdbc.queryForList(
                            "select indexdef from pg_indexes where tablename = 'email_outbox'", String.class))
                    .anySatisfy(index -> assertThat(index).contains("next_attempt_at, created_at", "WHERE", "PENDING"))
                    .anySatisfy(index -> assertThat(index).contains("finished_at", "WHERE", "PENDING"));
        });
        runner.run(context -> {
            assertThat(context).hasNotFailed().hasSingleBean(EmailOutboxService.class);
            assertThat(jdbc.queryForObject(
                            "select count(*) from databasechangelog where id = '001-email-outbox'", Integer.class))
                    .isEqualTo(1);
        });
    }

    private static final EmailOutboxProperties DISPATCH = new EmailOutboxProperties(
            Duration.ofSeconds(30),
            List.of(Duration.ofMinutes(5), Duration.ofMinutes(15)),
            Duration.ofMinutes(5),
            20,
            Duration.ofDays(30));

    private final MutableClock clock = new MutableClock();

    @Test
    void allowsPlatformRowWithoutWorkspace_AC_004_13() throws Exception {
        var db = jobs();
        var repository = new EmailOutboxRepository(db);
        var id = UUID.randomUUID();
        repository.insert(id, null, new OutboundEmail("writer@example.test", "Subject", "Text", null), NOW);
        assertThat(new JdbcTemplate(db).queryForMap("select * from email_outbox where email_outbox_id = ?", id))
                .containsEntry("workspace_id", null)
                .containsEntry("status", "PENDING");
    }

    private DriverManagerDataSource jobs() throws Exception {
        var database = WorkerJobsDatabase.instance();
        var dataSource =
                new DriverManagerDataSource(database.getJdbcUrl(), database.getUsername(), database.getPassword());
        var migration = new SpringLiquibase();
        migration.setDataSource(dataSource);
        migration.setChangeLog("classpath:db/jobs-changelog/db.changelog-master.yaml");
        migration.afterPropertiesSet();
        new JdbcTemplate(dataSource).update("delete from email_outbox");
        return dataSource;
    }

    private EmailOutboxDispatchHandler dispatcher(
            EmailOutboxRepository repository, WorkerTenantService tenants, SmtpEmailSender sender) {
        var beans = new StaticListableBeanFactory();
        beans.addBean("sender", sender);
        return new EmailOutboxDispatchHandler(
                repository, tenants, beans.getBeanProvider(SmtpEmailSender.class), DISPATCH, clock);
    }

    private UUID queue(EmailOutboxRepository repository, FixedWorkerTenantService tenants, String subject) {
        var service = new EmailOutboxServiceImpl(repository, tenants, clock);
        var id = new AtomicReference<UUID>();
        tenants.runIn(
                WORKSPACE,
                () -> id.set(service.queue(new OutboundEmail("writer@example.test", subject, "Text", null))));
        return id.get();
    }

    private static SmtpEmailSender recordingSender(Collection<OutboundEmail> sent) {
        var sender = mock(SmtpEmailSender.class);
        doAnswer(call -> {
                    assertThat(TransactionSynchronizationManager.isActualTransactionActive())
                            .isFalse();
                    sent.add(call.getArgument(0));
                    return null;
                })
                .when(sender)
                .send(any());
        return sender;
    }

    @Test
    void sendsNewerActiveRowPast25HeldRows_AC_004_4_BUG_218_BUG_346() throws Exception {
        var dataSource = jobs();
        var jdbc = new JdbcTemplate(dataSource);
        var repository = new EmailOutboxRepository(dataSource);
        UUID suspended = UUID.randomUUID();
        var tenants = new FixedWorkerTenantService(
                Set.of(WORKSPACE), Set.of(suspended), new ThreadLocalTenantContext(id -> true));
        for (int i = 0; i < 25; i++)
            repository.insert(
                    UUID.randomUUID(),
                    suspended,
                    new OutboundEmail("held@example.test", "Held", "Text", null),
                    NOW.minusSeconds(30 - i));
        UUID active = queue(repository, tenants, "Active");
        var sent = new ArrayList<OutboundEmail>();

        dispatcher(repository, tenants, recordingSender(sent)).run(new EmailOutboxDispatchRequest());

        assertThat(jdbc.queryForMap("select * from email_outbox where email_outbox_id = ?", active))
                .containsEntry("status", "SENT")
                .containsEntry("attempt_count", 1);
        assertThat(jdbc.queryForObject(
                        "select count(*) from email_outbox where status = 'PENDING' and attempt_count = 0",
                        Integer.class))
                .isEqualTo(25);
        assertThat(sent).extracting(OutboundEmail::subject).containsExactly("Active");
    }

    @Test
    void sendsAnActiveRowBehindMoreHeldRowsThanOneRunReads_AC_004_9_BUG_228_BUG_346() throws Exception {
        var dataSource = jobs();
        var jdbc = new JdbcTemplate(dataSource);
        var repository = new EmailOutboxRepository(dataSource);
        UUID suspended = UUID.randomUUID();
        var tenants = new FixedWorkerTenantService(
                Set.of(WORKSPACE), Set.of(suspended), new ThreadLocalTenantContext(id -> true));
        // One run reads batch size x 10 = 200 rows; 250 older held rows used to be re-read first on every run.
        for (int i = 0; i < 250; i++)
            repository.insert(
                    UUID.randomUUID(),
                    suspended,
                    new OutboundEmail("held@example.test", "Held", "Text", null),
                    NOW.minusSeconds(1000 - i));
        UUID active = queue(repository, tenants, "Active");
        var sent = new ArrayList<OutboundEmail>();
        var handler = dispatcher(repository, tenants, recordingSender(sent));

        handler.run(new EmailOutboxDispatchRequest());
        clock.now = NOW.plusSeconds(30);
        handler.run(new EmailOutboxDispatchRequest());

        assertThat(jdbc.queryForMap("select * from email_outbox where email_outbox_id = ?", active))
                .containsEntry("status", "SENT");
        assertThat(jdbc.queryForObject(
                        "select count(*) from email_outbox where status = 'PENDING' and attempt_count = 0",
                        Integer.class))
                .isEqualTo(250);
        assertThat(sent).extracting(OutboundEmail::subject).containsExactly("Active");
    }

    @Test
    void withoutASenderExpiresOldRowsAndKeepsTheRest_AC_004_9_BUG_227() throws Exception {
        var dataSource = jobs();
        var jdbc = new JdbcTemplate(dataSource);
        var repository = new EmailOutboxRepository(dataSource);
        var tenants =
                new FixedWorkerTenantService(Set.of(WORKSPACE), Set.of(), new ThreadLocalTenantContext(id -> true));
        UUID old = queue(repository, tenants, "Old");
        clock.now = NOW.plusSeconds(3601);
        UUID fresh = queue(repository, tenants, "Fresh");
        var beans = new StaticListableBeanFactory();
        var handler = new EmailOutboxDispatchHandler(
                repository, tenants, beans.getBeanProvider(SmtpEmailSender.class), DISPATCH, clock);

        handler.run(new EmailOutboxDispatchRequest());

        assertThat(jdbc.queryForObject("select status from email_outbox where email_outbox_id = ?", String.class, old))
                .isEqualTo("FAILED");
        assertThat(jdbc.queryForObject(
                        "select status from email_outbox where email_outbox_id = ?", String.class, fresh))
                .isEqualTo("PENDING");
    }

    @Test
    void holdsSuspendedWithoutAttemptThenFailsPastHour_AC_004_9_BUG_222() throws Exception {
        var dataSource = jobs();
        var jdbc = new JdbcTemplate(dataSource);
        var repository = new EmailOutboxRepository(dataSource);
        var tenants =
                new FixedWorkerTenantService(Set.of(), Set.of(WORKSPACE), new ThreadLocalTenantContext(id -> true));
        UUID id = queue(repository, tenants, "Suspended");
        var sender = mock(SmtpEmailSender.class);
        var handler = dispatcher(repository, tenants, sender);

        handler.run(new EmailOutboxDispatchRequest());

        var held = jdbc.queryForMap("select * from email_outbox where email_outbox_id = ?", id);
        assertThat(held)
                .containsEntry("status", "PENDING")
                .containsEntry("attempt_count", 0)
                .containsEntry("claimed_at", null)
                .containsEntry("finished_at", null);
        assertThat(((Timestamp) held.get("next_attempt_at")).toInstant()).isEqualTo(NOW.plusSeconds(300));
        clock.now = NOW.plusSeconds(3601);
        handler.run(new EmailOutboxDispatchRequest());
        var failed = jdbc.queryForMap("select * from email_outbox where email_outbox_id = ?", id);
        assertThat(failed)
                .containsEntry("status", "FAILED")
                .containsEntry("attempt_count", 0)
                .containsEntry("claimed_at", null);
        assertThat(((Timestamp) failed.get("finished_at")).toInstant()).isEqualTo(clock.now);
        org.mockito.Mockito.verifyNoInteractions(sender);
    }

    @Configuration(proxyBeanMethods = false)
    @EnableTransactionManagement(proxyTargetClass = true)
    static class Transactions {}

    @Test
    void recurringJobDispatchesThroughJobRunr_AC_004_4_BUG_221_BUG_313() throws Exception {
        var dataSource = jobs();
        var jdbc = new JdbcTemplate(dataSource);
        var database = WorkerJobsDatabase.instance();
        var tenants =
                new FixedWorkerTenantService(Set.of(WORKSPACE), Set.of(), new ThreadLocalTenantContext(id -> true));
        var sent = new ConcurrentLinkedQueue<OutboundEmail>();
        var sender = recordingSender(sent);
        new ApplicationContextRunner()
                .withInitializer(new ConfigDataApplicationContextInitializer())
                .withUserConfiguration(
                        WorkerConfiguration.class,
                        EmailOutboxConfiguration.class,
                        EmailOutboxDispatchHandler.class,
                        EmailOutboxRegistration.class,
                        Transactions.class)
                .withBean(WorkerTenantService.class, () -> tenants)
                .withBean("clock", Clock.class, Clock::systemUTC)
                .withBean(SmtpEmailSender.class, () -> sender)
                .withBean(
                        "transactionManager",
                        DataSourceTransactionManager.class,
                        () -> new DataSourceTransactionManager(dataSource))
                .withPropertyValues(
                        "spring.profiles.active=worker",
                        "tsolve.worker.enabled=true",
                        "jobrunr.background-job-server.enabled=true",
                        // Satisfies SmtpEmailSender's class-level condition; the recording mock never connects.
                        "spring.mail.host=localhost",
                        "tsolve.worker.email.interval=5s",
                        "tsolve.worker.jdbc-url=" + database.getJdbcUrl(),
                        "tsolve.worker.username=" + database.getUsername(),
                        "tsolve.worker.password=" + database.getPassword())
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(SmtpEmailSender.class);
                    var runtime = context.getBean(JobRunrRuntime.class);
                    assertThat(runtime.isRunning()).isTrue();
                    assertThat(org.springframework.aop.support.AopUtils.isAopProxy(
                                    context.getBean(EmailOutboxDispatchHandler.class)))
                            .isTrue();
                    var service = context.getBean(EmailOutboxService.class);
                    var id = new AtomicReference<UUID>();
                    tenants.runIn(
                            WORKSPACE,
                            () -> id.set(service.queue(
                                    new OutboundEmail("writer@example.test", "Recurring", "Text", null))));
                    // ApplicationContextRunner does not publish ApplicationReadyEvent.
                    context.getBean(EmailOutboxRegistration.class).register();
                    try {
                        // JobRunr polls every 15 s even with a 5 s recurrence. SMTP is covered separately:
                        // a transport timeout here would back off for 5 min, beyond this scheduling wait.
                        await().atMost(Duration.ofSeconds(60)).untilAsserted(() -> assertThat(jdbc.queryForMap(
                                        "select * from email_outbox where email_outbox_id = ?", id.get()))
                                .containsEntry("status", "SENT")
                                .containsEntry("attempt_count", 1));
                        assertThat(sent)
                                .containsExactly(new OutboundEmail("writer@example.test", "Recurring", "Text", null));
                    } finally {
                        runtime.scheduler().deleteRecurringJob(EmailOutboxRegistration.ID);
                    }
                });
    }

    @Test
    @DisplayName("AC-004.12 AC-004.5 AC-004.6 queue to dispatch to SENT reaches Mailpit outside any transaction")
    void deliversThroughOutbox() throws Exception {
        var dataSource = jobs();
        var repository = new EmailOutboxRepository(dataSource);
        var tenants =
                new FixedWorkerTenantService(Set.of(WORKSPACE), Set.of(), new ThreadLocalTenantContext(id -> true));
        var mailpit = WorkerMailpit.instance();
        mailpit.clear();
        UUID id = queue(repository, tenants, "Queued message");
        var sender = spy(mailpit.sender());
        doAnswer(call -> {
                    assertThat(TransactionSynchronizationManager.isActualTransactionActive())
                            .isFalse();
                    call.callRealMethod();
                    return null;
                })
                .when(sender)
                .send(any());
        dispatcher(repository, tenants, sender).run(new EmailOutboxDispatchRequest());
        var row = new JdbcTemplate(dataSource).queryForMap("select * from email_outbox where email_outbox_id = ?", id);
        assertThat(row)
                .containsEntry("status", "SENT")
                .containsEntry("attempt_count", 1)
                .containsEntry("claimed_at", null);
        assertThat(((Timestamp) row.get("finished_at")).toInstant()).isEqualTo(NOW);
        assertThat(mailpit.onlyMessage().getSubject()).isEqualTo("Queued message");
    }

    @Test
    @DisplayName("AC-004.12 AC-004.7 refusing SMTP retries after five and fifteen minutes then FAILED")
    void retriesRefusedSmtp() throws Exception {
        var dataSource = jobs();
        var jdbc = new JdbcTemplate(dataSource);
        var repository = new EmailOutboxRepository(dataSource);
        var tenants =
                new FixedWorkerTenantService(Set.of(WORKSPACE), Set.of(), new ThreadLocalTenantContext(id -> true));
        UUID id = queue(repository, tenants, "Refused message");
        assertRefusedSmtpRetries(jdbc, repository, tenants, id, WORKSPACE);
    }

    @Test
    @DisplayName("AC-004.13 AC-004.7 AC-004.12 retry platform SMTP failures to FAILED")
    void retriesRefusedPlatformSmtp_AC_004_13() throws Exception {
        var dataSource = jobs();
        var jdbc = new JdbcTemplate(dataSource);
        var repository = new EmailOutboxRepository(dataSource);
        var tenants =
                new FixedWorkerTenantService(Set.of(), Set.of(WORKSPACE), new ThreadLocalTenantContext(id -> true));
        EmailOutboxService service = new EmailOutboxServiceImpl(repository, tenants, clock);
        assertThat(tenants.currentWorkspaceId()).isEmpty();
        UUID id =
                service.queuePlatform(new OutboundEmail("admin@example.test", "Refused platform notice", "Text", null));
        assertThat(tenants.currentWorkspaceId()).isEmpty();

        assertRefusedSmtpRetries(jdbc, repository, tenants, id, null);
    }

    private void assertRefusedSmtpRetries(
            JdbcTemplate jdbc, EmailOutboxRepository repository, WorkerTenantService tenants, UUID id, UUID workspaceId)
            throws Exception {
        // Close the ephemeral port so SMTP connections are refused.
        int port;
        try (var refusing = ServerSocketChannel.open()) {
            refusing.bind(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0));
            port = ((InetSocketAddress) refusing.getLocalAddress()).getPort();
        }
        var mail = new JavaMailSenderImpl();
        mail.setHost(InetAddress.getLoopbackAddress().getHostAddress());
        mail.setPort(port);
        mail.getJavaMailProperties().put("mail.smtp.connectiontimeout", "1000");
        mail.getJavaMailProperties().put("mail.smtp.timeout", "1000");
        mail.getJavaMailProperties().put("mail.smtp.writetimeout", "1000");
        var handler = dispatcher(repository, tenants, new SmtpEmailSender(mail, "worker@example.test"));
        String rowById = "select * from email_outbox where email_outbox_id = ?";
        assertThat(jdbc.queryForMap(rowById, id)).containsEntry("workspace_id", workspaceId);
        for (int minutes : List.of(5, 15)) {
            int attempt = minutes == 5 ? 1 : 2;
            handler.run(new EmailOutboxDispatchRequest());
            var pending = jdbc.queryForMap(rowById, id);
            assertThat(pending)
                    .containsEntry("workspace_id", workspaceId)
                    .containsEntry("status", "PENDING")
                    .containsEntry("attempt_count", attempt)
                    .containsEntry("claimed_at", null)
                    .containsEntry("finished_at", null);
            handler.run(new EmailOutboxDispatchRequest());
            assertThat(jdbc.queryForMap(rowById, id)).isEqualTo(pending);
            clock.now = clock.now.plus(Duration.ofMinutes(minutes));
            assertThat(((Timestamp) pending.get("next_attempt_at")).toInstant()).isEqualTo(clock.now);
        }
        handler.run(new EmailOutboxDispatchRequest());
        var failed = jdbc.queryForMap(rowById, id);
        assertThat(failed)
                .containsEntry("workspace_id", workspaceId)
                .containsEntry("status", "FAILED")
                .containsEntry("attempt_count", 3)
                .containsEntry("claimed_at", null);
        assertThat(((Timestamp) failed.get("finished_at")).toInstant()).isEqualTo(clock.now);
        clock.now = clock.now.plus(Duration.ofMinutes(20));
        handler.run(new EmailOutboxDispatchRequest());
        assertThat(jdbc.queryForMap(rowById, id)).isEqualTo(failed);
    }

    @Test
    @DisplayName("AC-004.8 AC-004.12 two concurrent dispatch runs send every due row exactly once")
    void concurrentClaims_AC_004_8_BUG_298_BUG_317_BUG_346() throws Exception {
        var dataSource = jobs();
        var jdbc = new JdbcTemplate(dataSource);
        var repository = new EmailOutboxRepository(dataSource);
        var tenants =
                new FixedWorkerTenantService(Set.of(WORKSPACE), Set.of(), new ThreadLocalTenantContext(id -> true));
        for (int i = 0; i < 25; i++) queue(repository, tenants, "Concurrent " + i);
        var sent = new ConcurrentLinkedQueue<OutboundEmail>();
        var sender = mock(SmtpEmailSender.class);
        var sending = new CountDownLatch(2);
        doAnswer(call -> {
                    // Neither run can finish sending before the other has committed its claims.
                    sending.countDown();
                    assertThat(sending.await(10, TimeUnit.SECONDS)).isTrue();
                    assertThat(TransactionSynchronizationManager.isActualTransactionActive())
                            .isFalse();
                    sent.add(call.getArgument(0));
                    return null;
                })
                .when(sender)
                .send(any());
        var handler = dispatcher(repository, tenants, sender);
        runConcurrently(handler);
        assertThat(jdbc.queryForObject(
                        "select count(*) from email_outbox where status = 'SENT' and attempt_count = 1 and claimed_at is null",
                        Integer.class))
                .isEqualTo(25);
        assertThat(sent)
                .extracting(OutboundEmail::subject)
                .containsExactlyInAnyOrderElementsOf(
                        IntStream.range(0, 25).mapToObj(i -> "Concurrent " + i).toList());
    }

    @Test
    void concurrentRunsDeferFailedSendUntilBackoff_AC_004_7_BUG_317() throws Exception {
        var dataSource = jobs();
        var jdbc = new JdbcTemplate(dataSource);
        var repository = new EmailOutboxRepository(dataSource);
        var tenants =
                new FixedWorkerTenantService(Set.of(WORKSPACE), Set.of(), new ThreadLocalTenantContext(id -> true));
        UUID retry = queue(repository, tenants, "Retry");
        for (int i = 0; i < 24; i++) queue(repository, tenants, "Concurrent " + i);
        var sent = new ConcurrentLinkedQueue<OutboundEmail>();
        var sender = recordingSender(sent);
        var retryEmail = new OutboundEmail("writer@example.test", "Retry", "Text", null);
        doThrow(new SmtpEmailSender.DeliveryException()).when(sender).send(retryEmail);
        var handler = dispatcher(repository, tenants, sender);

        runConcurrently(handler);

        assertThat(jdbc.queryForObject("select count(*) from email_outbox where status = 'SENT'", Integer.class))
                .isEqualTo(24);
        var pending = jdbc.queryForMap("select * from email_outbox where email_outbox_id = ?", retry);
        assertThat(pending)
                .containsEntry("status", "PENDING")
                .containsEntry("attempt_count", 1)
                .containsEntry("claimed_at", null)
                .containsEntry("finished_at", null);
        assertThat(((Timestamp) pending.get("next_attempt_at")).toInstant()).isEqualTo(NOW.plusSeconds(300));
        assertThat(sent).hasSize(24);

        // Neither concurrent run can reclaim the failed row before its retry is due.
        handler.run(new EmailOutboxDispatchRequest());
        assertThat(jdbc.queryForMap("select * from email_outbox where email_outbox_id = ?", retry))
                .isEqualTo(pending);
        doAnswer(call -> {
                    assertThat(TransactionSynchronizationManager.isActualTransactionActive())
                            .isFalse();
                    sent.add(call.getArgument(0));
                    return null;
                })
                .when(sender)
                .send(retryEmail);
        clock.now = NOW.plusSeconds(300);
        handler.run(new EmailOutboxDispatchRequest());

        assertThat(jdbc.queryForObject("select count(*) from email_outbox where status = 'SENT'", Integer.class))
                .isEqualTo(25);
        assertThat(jdbc.queryForMap("select * from email_outbox where email_outbox_id = ?", retry))
                .containsEntry("status", "SENT")
                .containsEntry("attempt_count", 2)
                .containsEntry("claimed_at", null);
        assertThat(sent).hasSize(25);
        assertThat(sent).extracting(OutboundEmail::subject).doesNotHaveDuplicates();
    }

    private static void runConcurrently(EmailOutboxDispatchHandler handler) throws Exception {
        var start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            Callable<Void> run = () -> {
                start.await();
                handler.run(new EmailOutboxDispatchRequest());
                return null;
            };
            var first = executor.submit(run);
            var second = executor.submit(run);
            start.countDown();
            first.get(30, TimeUnit.SECONDS);
            second.get(30, TimeUnit.SECONDS);
        }
    }

    @Test
    @DisplayName("AC-004.4 AC-004.10 AC-004.12 oldest first, bounded batch and terminal-only retention")
    void ordersLimitsAndDeletes() throws Exception {
        var dataSource = jobs();
        var jdbc = new JdbcTemplate(dataSource);
        var repository = new EmailOutboxRepository(dataSource);
        var tenants =
                new FixedWorkerTenantService(Set.of(WORKSPACE), Set.of(), new ThreadLocalTenantContext(id -> true));
        var ids = new ArrayList<UUID>();
        for (int i = 0; i < 22; i++) {
            clock.now = NOW.plusSeconds(i);
            ids.add(queue(repository, tenants, "Ordered " + i));
        }
        var sent = new ArrayList<String>();
        var sender = mock(SmtpEmailSender.class);
        doAnswer(call -> {
                    sent.add(call.<OutboundEmail>getArgument(0).subject());
                    return null;
                })
                .when(sender)
                .send(any());
        var handler = dispatcher(repository, tenants, sender);
        handler.run(new EmailOutboxDispatchRequest());
        assertThat(sent)
                .containsExactlyElementsOf(
                        IntStream.range(0, 20).mapToObj(i -> "Ordered " + i).toList());
        assertThat(jdbc.queryForObject("select count(*) from email_outbox where status = 'PENDING'", Integer.class))
                .isEqualTo(2);
        jdbc.update("update email_outbox set status = 'FAILED' where email_outbox_id = ?", ids.get(0));
        clock.now = clock.now.plus(Duration.ofDays(30));
        repository.deleteFinished(clock.now.minus(Duration.ofDays(30)), 20);
        assertThat(jdbc.queryForObject("select count(*) from email_outbox", Integer.class))
                .isEqualTo(22);
        clock.now = clock.now.plusSeconds(1);
        // The two unfinished rows become newly FAILED; old terminal rows are deleted.
        tenants = new FixedWorkerTenantService(Set.of(), Set.of(WORKSPACE), new ThreadLocalTenantContext(id -> true));
        dispatcher(repository, tenants, sender).run(new EmailOutboxDispatchRequest());
        assertThat(jdbc.queryForList("select email_outbox_id from email_outbox", UUID.class))
                .containsExactlyInAnyOrder(ids.get(20), ids.get(21));
    }

    @Test
    @DisplayName("AC-004.7 AC-004.8 stale outcomes cannot overwrite a newer claim")
    void guardsOutcomes() throws Exception {
        var dataSource = jobs();
        var jdbc = new JdbcTemplate(dataSource);
        var repository = new EmailOutboxRepository(dataSource);
        var tenants =
                new FixedWorkerTenantService(Set.of(WORKSPACE), Set.of(), new ThreadLocalTenantContext(id -> true));
        UUID id = queue(repository, tenants, "Lease");
        var first = new AtomicReference<EmailOutboxRepository.Row>();
        repository.withDueRows(NOW, 20, rows -> {
            var row = rows.get(0);
            repository.claim(row, NOW, NOW.plusSeconds(300));
            first.set(row.claimed(NOW));
        });
        repository.withDueRows(
                NOW.plusSeconds(300),
                20,
                rows -> repository.claim(rows.get(0), NOW.plusSeconds(300), NOW.plusSeconds(600)));
        repository.finish(first.get(), "SENT", NOW.plusSeconds(301));
        repository.reschedule(first.get(), NOW.plusSeconds(500));
        assertThat(jdbc.queryForMap("select * from email_outbox where email_outbox_id = ?", id))
                .containsEntry("status", "PENDING")
                .containsEntry("attempt_count", 2);
        assertThat(jdbc.queryForObject(
                                "select next_attempt_at from email_outbox where email_outbox_id = ?",
                                Timestamp.class,
                                id)
                        .toInstant())
                .isEqualTo(NOW.plusSeconds(600));
    }

    static class MutableClock extends Clock {
        Instant now = NOW;

        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        public Clock withZone(ZoneId zone) {
            return this;
        }

        public Instant instant() {
            return now;
        }
    }
}
