package vn.tsolve.knowledgegap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.awaitility.Awaitility.await;
import static vn.tsolve.identity.TwoTenantDatabases.ACME;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.identity.TwoTenantDatabases;
import vn.tsolve.integration.KnowledgeGapNotifier;
import vn.tsolve.knowledgegap.dto.CloseKnowledgeGapRequest;
import vn.tsolve.knowledgegap.dto.KnowledgeGapDetailResponse;
import vn.tsolve.knowledgegap.entity.GapLinkType;
import vn.tsolve.knowledgegap.repository.GapVectors;
import vn.tsolve.knowledgegap.service.GapGroupingService;
import vn.tsolve.knowledgegap.service.GapSolutionLinks;
import vn.tsolve.knowledgegap.service.GapWikiLinks;
import vn.tsolve.knowledgegap.service.KnowledgeGapCommandService;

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
@Import({TwoTenantDatabases.class, GapReopenIT.Fixtures.class})
class GapReopenIT {

    private static final String DOMAIN = "@kg-reopen-it.test";

    private static final UUID PM_USER = UUID.fromString("552c0000-0000-0000-0000-000000000001");
    private static final UUID ASSIGNEE_ACTIVE = UUID.fromString("552c0000-0000-0000-0000-000000000002");
    private static final UUID ASSIGNEE_DEACTIVATED = UUID.fromString("552c0000-0000-0000-0000-000000000003");

    private static final UUID DEPT_A = UUID.fromString("552c0000-0000-0000-0001-000000000001");
    private static final UUID PROJECT_A = UUID.fromString("552c0000-0000-0000-0002-000000000001");

    private static final UUID TOPIC_REOPEN_ACTIVE = UUID.fromString("552c0000-0000-0000-0003-000000000001");
    private static final UUID TOPIC_NOTIFY_FAIL = UUID.fromString("552c0000-0000-0000-0003-000000000002");
    private static final UUID TOPIC_DEACTIVATED = UUID.fromString("552c0000-0000-0000-0003-000000000003");
    private static final UUID TOPIC_CYCLE = UUID.fromString("552c0000-0000-0000-0003-000000000004");
    private static final UUID TOPIC_RACE_REOPEN_FIRST = UUID.fromString("552c0000-0000-0000-0003-000000000005");
    private static final UUID TOPIC_RACE_CLOSE_FIRST = UUID.fromString("552c0000-0000-0000-0003-000000000006");

    private static final UUID SOLUTION_LINK_1 = UUID.fromString("552c0000-0000-0000-0004-000000000001");
    private static final UUID WIKI_LINK_1 = UUID.fromString("552c0000-0000-0000-0004-000000000002");

    private static final List<UUID> ALL_TOPICS = List.of(
            TOPIC_REOPEN_ACTIVE,
            TOPIC_NOTIFY_FAIL,
            TOPIC_DEACTIVATED,
            TOPIC_CYCLE,
            TOPIC_RACE_REOPEN_FIRST,
            TOPIC_RACE_CLOSE_FIRST);

    @Autowired
    private TenantContext tenant;

    @Autowired
    private GapGroupingService groupingService;

    @Autowired
    private KnowledgeGapCommandService commandService;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @BeforeEach
    void seed() {
        cleanUp();
        JdbcTemplate acme = TwoTenantDatabases.tenantA();
        acme.update("INSERT INTO department(public_id, name, status) VALUES (?, 'KG Reopen Alpha', 'ACTIVE')", DEPT_A);
        acme.update("""
                INSERT INTO project(public_id, department_id, jira_project_key, status)
                VALUES (?, (SELECT department_id FROM department WHERE public_id = ?), 'KGRA', 'ACTIVE')
                """, PROJECT_A, DEPT_A);
        acme.update(
                """
                INSERT INTO app_user(id, email, full_name, status, created_at) VALUES
                    (?, ?, 'PM Reopen', 'ACTIVE', now()),
                    (?, ?, 'Active Assignee', 'ACTIVE', now()),
                    (?, ?, 'Deactivated Assignee', 'DEACTIVATED', now())
                """,
                PM_USER,
                "pm" + DOMAIN,
                ASSIGNEE_ACTIVE,
                "assignee" + DOMAIN,
                ASSIGNEE_DEACTIVATED,
                "former" + DOMAIN);
        acme.update("""
                INSERT INTO user_role(user_id, role, assigned_at) VALUES
                    (?, 'PROJECT_MANAGER', now()),
                    (?, 'TICKET_RESOLVER', now())
                """, PM_USER, ASSIGNEE_ACTIVE);
        acme.update(
                "INSERT INTO project_membership(user_id, project_id, role_in_project) VALUES (?, ?, 'PROJECT_MANAGER')",
                PM_USER,
                PROJECT_A);

        // Same Account UUID exists in BETA so AC-006.2 proves no notification leaks into the other Workspace.
        TwoTenantDatabases.tenantB().update("""
                        INSERT INTO app_user(id, email, full_name, status, created_at)
                        VALUES (?, ?, 'Beta Assignee', 'ACTIVE', now())
                        """, ASSIGNEE_ACTIVE, "beta-assignee" + DOMAIN);
    }

    @AfterEach
    void cleanUp() {
        cleanTenant(TwoTenantDatabases.tenantA());
        cleanTenant(TwoTenantDatabases.tenantB());
    }

    @Test
    void reopensClosedTopicWithActiveAssigneeAndStoresNotificationRowThroughBridge_AC_006_2() {
        JdbcTemplate acme = TwoTenantDatabases.tenantA();
        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        Instant closedAt = now.minus(Duration.ofDays(25));
        LocalDate dueDate = LocalDate.now().plusDays(7);

        insertClosedTopic(
                acme,
                TOPIC_REOPEN_ACTIVE,
                DEPT_A,
                "VPN drops after sleep",
                vector(1f, 0f),
                ASSIGNEE_ACTIVE,
                dueDate,
                closedAt,
                "SOLUTION",
                SOLUTION_LINK_1,
                "VPN Reconnect Solution");
        insertGroupedSignal(
                acme,
                "kgr-active-seed",
                DEPT_A,
                "Initial VPN question",
                vector(1f, 0f),
                closedAt.minus(Duration.ofDays(1)),
                TOPIC_REOPEN_ACTIVE);

        // Edge 26 in real PostgreSQL: a signal before closing never counts; 4 signals after closing span 20 days,
        // and only when the 4th arrives do the 3 newest fall within 14 days.
        UUID preClose = insertUngroupedSignal(
                acme,
                "kgr-active-pre",
                DEPT_A,
                "Old pre-close question",
                vector(1f, 0f),
                closedAt.minus(Duration.ofHours(2)));
        UUID after1 = insertUngroupedSignal(
                acme, "kgr-active-1", DEPT_A, "After close day 1", vector(1f, 0f), closedAt.plus(Duration.ofDays(1)));
        UUID after2 = insertUngroupedSignal(
                acme, "kgr-active-2", DEPT_A, "After close day 16", vector(1f, 0f), closedAt.plus(Duration.ofDays(16)));
        UUID after3 = insertUngroupedSignal(
                acme, "kgr-active-3", DEPT_A, "After close day 18", vector(1f, 0f), closedAt.plus(Duration.ofDays(18)));
        UUID after4 = insertUngroupedSignal(
                acme, "kgr-active-4", DEPT_A, "After close day 20", vector(1f, 0f), closedAt.plus(Duration.ofDays(20)));

        tenant.runIn(ACME, () -> {
            groupingService.group(preClose);
            groupingService.group(after1);
            groupingService.group(after2);
            groupingService.group(after3);
        });

        // After 3 post-close signals spanning 17 days (> 14), topic stays CLOSED while counts rose.
        assertThat(topicRow(acme, TOPIC_REOPEN_ACTIVE))
                .containsEntry("status", "CLOSED")
                .containsEntry("signal_count", 5)
                .containsEntry("reopened_at", null)
                .containsEntry("link_id", SOLUTION_LINK_1)
                .containsEntry("previous_link_id", null);
        assertThat(notificationsFor(acme, TOPIC_REOPEN_ACTIVE)).isEmpty();

        tenant.runIn(ACME, () -> groupingService.group(after4));

        Map<String, Object> reopened = topicRow(acme, TOPIC_REOPEN_ACTIVE);
        assertThat(reopened)
                .containsEntry("status", "OPEN")
                .containsEntry("signal_count", 6)
                .containsEntry("assignee_id", ASSIGNEE_ACTIVE)
                .containsEntry("due_date", null)
                .containsEntry("closed_at", null)
                .containsEntry("closed_by", null)
                .containsEntry("link_type", null)
                .containsEntry("link_id", null)
                .containsEntry("link_title", null)
                .containsEntry("previous_link_type", "SOLUTION")
                .containsEntry("previous_link_id", SOLUTION_LINK_1)
                .containsEntry("previous_link_title", "VPN Reconnect Solution");
        Instant storedReopenedAt = ((Timestamp) reopened.get("reopened_at")).toInstant();
        assertThat(storedReopenedAt).isNotNull();

        List<Map<String, Object>> rows = notificationsFor(acme, TOPIC_REOPEN_ACTIVE);
        assertThat(rows).singleElement().satisfies(row -> {
            assertThat(row)
                    .containsEntry("recipient_account_id", ASSIGNEE_ACTIVE)
                    .containsEntry("type", "KNOWLEDGE_GAP_REOPENED")
                    .containsEntry("target_type", "KNOWLEDGE_GAP")
                    .containsEntry("target_id", TOPIC_REOPEN_ACTIVE.toString())
                    .containsEntry("target_title", "VPN drops after sleep")
                    .containsEntry("target_key", null)
                    .containsEntry("jira_issue_key", null)
                    .containsEntry("project_name", "KG Reopen Alpha")
                    .containsEntry("text", "Reopened after 4 new signals")
                    .containsEntry("read_at", null);
            String eventKey = (String) row.get("event_key");
            assertThat(eventKey).startsWith("reopen:");
            Instant keyTime = Instant.parse(eventKey.substring("reopen:".length()));
            assertThat(keyTime).isCloseTo(storedReopenedAt, within(1, ChronoUnit.MILLIS));
        });
        assertThat(notificationsFor(TwoTenantDatabases.tenantB(), TOPIC_REOPEN_ACTIVE))
                .isEmpty();
    }

    @Test
    void keepsReopenedTopicCommittedWhenNotificationFailsThroughBridge_AC_006_5() {
        JdbcTemplate acme = TwoTenantDatabases.tenantA();
        Instant closedAt = Instant.now().minus(Duration.ofDays(10)).truncatedTo(ChronoUnit.SECONDS);
        LocalDate dueDate = LocalDate.now().plusDays(5);

        // Blank title causes NotificationServiceImpl to reject the after-commit notify call (N9 / AC-006.5).
        insertClosedTopic(
                acme,
                TOPIC_NOTIFY_FAIL,
                DEPT_A,
                " ",
                vector(1f, 0f),
                ASSIGNEE_ACTIVE,
                dueDate,
                closedAt,
                "SOLUTION",
                SOLUTION_LINK_1,
                "VPN Reconnect Solution");
        insertGroupedSignal(
                acme,
                "kgr-fail-seed",
                DEPT_A,
                "Seed question",
                vector(1f, 0f),
                closedAt.minus(Duration.ofDays(1)),
                TOPIC_NOTIFY_FAIL);

        UUID s1 = insertUngroupedSignal(
                acme, "kgr-fail-1", DEPT_A, "Follow-up 1", vector(1f, 0f), closedAt.plus(Duration.ofDays(1)));
        UUID s2 = insertUngroupedSignal(
                acme, "kgr-fail-2", DEPT_A, "Follow-up 2", vector(1f, 0f), closedAt.plus(Duration.ofDays(2)));
        UUID s3 = insertUngroupedSignal(
                acme, "kgr-fail-3", DEPT_A, "Follow-up 3", vector(1f, 0f), closedAt.plus(Duration.ofDays(3)));

        Logger notifierLogger = (Logger) LoggerFactory.getLogger(KnowledgeGapNotifier.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        notifierLogger.addAppender(appender);
        try {
            tenant.runIn(ACME, () -> {
                groupingService.group(s1);
                groupingService.group(s2);
                groupingService.group(s3);
            });
        } finally {
            notifierLogger.detachAppender(appender);
            appender.stop();
        }

        Map<String, Object> topic = topicRow(acme, TOPIC_NOTIFY_FAIL);
        assertThat(topic)
                .containsEntry("status", "OPEN")
                .containsEntry("signal_count", 4)
                .containsEntry("assignee_id", ASSIGNEE_ACTIVE)
                .containsEntry("due_date", null)
                .containsEntry("link_type", null)
                .containsEntry("link_id", null)
                .containsEntry("previous_link_type", "SOLUTION")
                .containsEntry("previous_link_id", SOLUTION_LINK_1)
                .containsEntry("previous_link_title", "VPN Reconnect Solution");
        assertThat(topic.get("reopened_at")).isNotNull();
        assertThat(notificationsFor(acme, TOPIC_NOTIFY_FAIL)).isEmpty();
        assertThat(appender.list).singleElement().satisfies(logEvent -> {
            assertThat(logEvent.getLevel()).isEqualTo(Level.WARN);
            assertThat(logEvent.getFormattedMessage())
                    .contains(TOPIC_NOTIFY_FAIL.toString())
                    .contains("IllegalArgumentException");
        });
    }

    @Test
    void unassignsDeactivatedAssigneeWithoutNotificationWhenReopened_AC_006_3() {
        JdbcTemplate acme = TwoTenantDatabases.tenantA();
        Instant closedAt = Instant.now().minus(Duration.ofDays(10)).truncatedTo(ChronoUnit.SECONDS);

        insertClosedTopic(
                acme,
                TOPIC_DEACTIVATED,
                DEPT_A,
                "Deactivated assignee gap",
                vector(1f, 0f),
                ASSIGNEE_DEACTIVATED,
                LocalDate.now().plusDays(3),
                closedAt,
                "SOLUTION",
                SOLUTION_LINK_1,
                "VPN Reconnect Solution");
        insertGroupedSignal(
                acme,
                "kgr-deact-seed",
                DEPT_A,
                "Seed question",
                vector(1f, 0f),
                closedAt.minus(Duration.ofDays(1)),
                TOPIC_DEACTIVATED);

        UUID s1 = insertUngroupedSignal(
                acme, "kgr-deact-1", DEPT_A, "Again 1", vector(1f, 0f), closedAt.plus(Duration.ofDays(1)));
        UUID s2 = insertUngroupedSignal(
                acme, "kgr-deact-2", DEPT_A, "Again 2", vector(1f, 0f), closedAt.plus(Duration.ofDays(2)));
        UUID s3 = insertUngroupedSignal(
                acme, "kgr-deact-3", DEPT_A, "Again 3", vector(1f, 0f), closedAt.plus(Duration.ofDays(3)));

        tenant.runIn(ACME, () -> {
            groupingService.group(s1);
            groupingService.group(s2);
            groupingService.group(s3);
        });

        assertThat(topicRow(acme, TOPIC_DEACTIVATED))
                .containsEntry("status", "OPEN")
                .containsEntry("assignee_id", null)
                .containsEntry("due_date", null)
                .containsEntry("assigned_by", null)
                .containsEntry("assigned_at", null)
                .containsEntry("link_id", null)
                .containsEntry("previous_link_id", SOLUTION_LINK_1);
        assertThat(notificationsFor(acme, TOPIC_DEACTIVATED)).isEmpty();
    }

    @Test
    void replacesPreviousLinkAndReopenedAtAcrossRepeatedCloseAndReopenCycles_Edge_27() {
        JdbcTemplate acme = TwoTenantDatabases.tenantA();
        Instant firstClosedAt = Instant.now().minus(Duration.ofDays(30)).truncatedTo(ChronoUnit.SECONDS);

        insertClosedTopic(
                acme,
                TOPIC_CYCLE,
                DEPT_A,
                "Repeated reopen VPN gap",
                vector(1f, 0f),
                ASSIGNEE_ACTIVE,
                LocalDate.now().plusDays(4),
                firstClosedAt,
                "SOLUTION",
                SOLUTION_LINK_1,
                "VPN Reconnect Solution");
        insertGroupedSignal(
                acme,
                "kgr-cycle-seed",
                DEPT_A,
                "Original VPN question",
                vector(1f, 0f),
                firstClosedAt.minus(Duration.ofDays(1)),
                TOPIC_CYCLE);

        // Cycle 1: 3 signals after first closing reopen the topic with previous_link = SOLUTION_LINK_1.
        UUID c1s1 = insertUngroupedSignal(
                acme, "kgr-cycle-1-1", DEPT_A, "Cycle 1 #1", vector(1f, 0f), firstClosedAt.plus(Duration.ofDays(1)));
        UUID c1s2 = insertUngroupedSignal(
                acme, "kgr-cycle-1-2", DEPT_A, "Cycle 1 #2", vector(1f, 0f), firstClosedAt.plus(Duration.ofDays(2)));
        UUID c1s3 = insertUngroupedSignal(
                acme, "kgr-cycle-1-3", DEPT_A, "Cycle 1 #3", vector(1f, 0f), firstClosedAt.plus(Duration.ofDays(3)));

        tenant.runIn(ACME, () -> {
            groupingService.group(c1s1);
            groupingService.group(c1s2);
            groupingService.group(c1s3);
        });

        Map<String, Object> afterReopen1 = topicRow(acme, TOPIC_CYCLE);
        Instant reopenedAt1 = ((Timestamp) afterReopen1.get("reopened_at")).toInstant();
        assertThat(afterReopen1)
                .containsEntry("status", "OPEN")
                .containsEntry("link_type", null)
                .containsEntry("link_id", null)
                .containsEntry("previous_link_type", "SOLUTION")
                .containsEntry("previous_link_id", SOLUTION_LINK_1)
                .containsEntry("previous_link_title", "VPN Reconnect Solution");

        // Close again with a Wiki page link.
        KnowledgeGapDetailResponse closedAgain = tenant.runIn(
                ACME,
                () -> commandService.close(
                        pmUser(),
                        TOPIC_CYCLE.toString(),
                        new CloseKnowledgeGapRequest(GapLinkType.WIKI_PAGE, WIKI_LINK_1)));
        Instant secondClosedAt = closedAgain.closedAt();
        assertThat(secondClosedAt).isNotNull();

        // Cycle 2: signals from cycle 1 (before secondClosedAt) do not count; 3 signals after secondClosedAt reopen.
        UUID c2s1 = insertUngroupedSignal(
                acme, "kgr-cycle-2-1", DEPT_A, "Cycle 2 #1", vector(1f, 0f), secondClosedAt.plusSeconds(10));
        UUID c2s2 = insertUngroupedSignal(
                acme, "kgr-cycle-2-2", DEPT_A, "Cycle 2 #2", vector(1f, 0f), secondClosedAt.plusSeconds(20));
        UUID c2s3 = insertUngroupedSignal(
                acme, "kgr-cycle-2-3", DEPT_A, "Cycle 2 #3", vector(1f, 0f), secondClosedAt.plusSeconds(30));

        tenant.runIn(ACME, () -> {
            groupingService.group(c2s1);
            groupingService.group(c2s2);
        });
        assertThat(topicRow(acme, TOPIC_CYCLE)).containsEntry("status", "CLOSED");

        tenant.runIn(ACME, () -> groupingService.group(c2s3));

        Map<String, Object> afterReopen2 = topicRow(acme, TOPIC_CYCLE);
        Instant reopenedAt2 = ((Timestamp) afterReopen2.get("reopened_at")).toInstant();
        assertThat(reopenedAt2).isAfter(reopenedAt1);
        assertThat(afterReopen2)
                .containsEntry("status", "OPEN")
                .containsEntry("signal_count", 7)
                .containsEntry("closed_at", null)
                .containsEntry("closed_by", null)
                .containsEntry("link_type", null)
                .containsEntry("link_id", null)
                .containsEntry("link_title", null)
                .containsEntry("previous_link_type", "WIKI_PAGE")
                .containsEntry("previous_link_id", WIKI_LINK_1)
                .containsEntry("previous_link_title", "VPN Troubleshooting Wiki");

        List<Map<String, Object>> notifications = notificationsFor(acme, TOPIC_CYCLE);
        assertThat(notifications).hasSize(2);
        assertThat(notifications).allSatisfy(row -> assertThat(row)
                .containsEntry("type", "KNOWLEDGE_GAP_REOPENED")
                .containsEntry("text", "Reopened after 3 new signals"));
    }

    @Test
    void serialisesConcurrentCloseAndGroupingReopenWithRowLockNeverLeavingMixedState_Edge_24() throws Exception {
        JdbcTemplate acme = TwoTenantDatabases.tenantA();
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        TSolveUser pm = pmUser();
        Instant closedAt = Instant.now().minus(Duration.ofDays(10)).truncatedTo(ChronoUnit.SECONDS);

        // Case A: Grouping reopen holds the row lock first; concurrent Close waits until commit, then closes cleanly.
        insertClosedTopic(
                acme,
                TOPIC_RACE_REOPEN_FIRST,
                DEPT_A,
                "Race reopen first",
                vector(1f, 0f),
                ASSIGNEE_ACTIVE,
                LocalDate.now().plusDays(5),
                closedAt,
                "SOLUTION",
                SOLUTION_LINK_1,
                "VPN Reconnect Solution");
        insertGroupedSignal(
                acme,
                "kgr-race-a-0",
                DEPT_A,
                "Initial signal",
                vector(1f, 0f),
                closedAt.minus(Duration.ofDays(1)),
                TOPIC_RACE_REOPEN_FIRST);
        insertGroupedSignal(
                acme,
                "kgr-race-a-1",
                DEPT_A,
                "Post-close 1",
                vector(1f, 0f),
                closedAt.plus(Duration.ofDays(1)),
                TOPIC_RACE_REOPEN_FIRST);
        insertGroupedSignal(
                acme,
                "kgr-race-a-2",
                DEPT_A,
                "Post-close 2",
                vector(1f, 0f),
                closedAt.plus(Duration.ofDays(2)),
                TOPIC_RACE_REOPEN_FIRST);
        acme.update(
                "UPDATE knowledge_gap_topic SET signal_count = 3 WHERE knowledge_gap_topic_id = ?",
                TOPIC_RACE_REOPEN_FIRST);
        UUID triggerSignal = insertUngroupedSignal(
                acme,
                "kgr-race-a-3",
                DEPT_A,
                "Post-close 3 triggering reopen",
                vector(1f, 0f),
                closedAt.plus(Duration.ofDays(3)));

        // Case B: Close holds the row lock first on an OPEN topic; concurrent Grouping waits until commit.
        insertOpenTopic(
                acme,
                TOPIC_RACE_CLOSE_FIRST,
                DEPT_A,
                "Race close first",
                vector(0f, 1f),
                ASSIGNEE_ACTIVE,
                LocalDate.now().plusDays(5),
                closedAt);
        insertGroupedSignal(
                acme, "kgr-race-b-0", DEPT_A, "Initial open signal", vector(0f, 1f), closedAt, TOPIC_RACE_CLOSE_FIRST);
        UUID joinDuringClose = insertUngroupedSignal(
                acme,
                "kgr-race-b-1",
                DEPT_A,
                "Joining signal during close",
                vector(0f, 1f),
                closedAt.plus(Duration.ofDays(1)));

        CountDownLatch reopenLocked = new CountDownLatch(1);
        CountDownLatch allowReopenCommit = new CountDownLatch(1);
        CountDownLatch closeLocked = new CountDownLatch(1);
        CountDownLatch allowCloseCommit = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<?> reopenTask = pool.submit(() -> tenant.runIn(
                    ACME,
                    () -> tx.executeWithoutResult(status -> {
                        groupingService.group(triggerSignal);
                        reopenLocked.countDown();
                        awaitLatch(allowReopenCommit);
                    })));

            assertThat(reopenLocked.await(10, TimeUnit.SECONDS)).isTrue();

            Future<?> closeAfterReopen = pool.submit(() -> tenant.runIn(
                    ACME,
                    () -> commandService.close(
                            pm,
                            TOPIC_RACE_REOPEN_FIRST.toString(),
                            new CloseKnowledgeGapRequest(GapLinkType.WIKI_PAGE, WIKI_LINK_1))));

            awaitRowLockWait(acme);
            allowReopenCommit.countDown();
            reopenTask.get(10, TimeUnit.SECONDS);
            closeAfterReopen.get(10, TimeUnit.SECONDS);

            Map<String, Object> afterCaseA = topicRow(acme, TOPIC_RACE_REOPEN_FIRST);
            assertThat(afterCaseA)
                    .containsEntry("status", "CLOSED")
                    .containsEntry("signal_count", 4)
                    .containsEntry("closed_by", PM_USER)
                    .containsEntry("link_type", "WIKI_PAGE")
                    .containsEntry("link_id", WIKI_LINK_1)
                    .containsEntry("link_title", "VPN Troubleshooting Wiki")
                    .containsEntry("previous_link_type", "SOLUTION")
                    .containsEntry("previous_link_id", SOLUTION_LINK_1)
                    .containsEntry("previous_link_title", "VPN Reconnect Solution");
            assertThat(afterCaseA.get("reopened_at")).isNotNull();
            assertThat(afterCaseA.get("closed_at")).isNotNull();
            assertThat(notificationsFor(acme, TOPIC_RACE_REOPEN_FIRST)).hasSize(1);

            Future<?> closeFirstTask = pool.submit(() -> tenant.runIn(
                    ACME,
                    () -> tx.executeWithoutResult(status -> {
                        commandService.close(
                                pm,
                                TOPIC_RACE_CLOSE_FIRST.toString(),
                                new CloseKnowledgeGapRequest(GapLinkType.SOLUTION, SOLUTION_LINK_1));
                        closeLocked.countDown();
                        awaitLatch(allowCloseCommit);
                    })));

            assertThat(closeLocked.await(10, TimeUnit.SECONDS)).isTrue();

            Future<?> groupAfterClose =
                    pool.submit(() -> tenant.runIn(ACME, () -> groupingService.group(joinDuringClose)));

            awaitRowLockWait(acme);
            allowCloseCommit.countDown();
            closeFirstTask.get(10, TimeUnit.SECONDS);
            groupAfterClose.get(10, TimeUnit.SECONDS);

            Map<String, Object> afterCaseB = topicRow(acme, TOPIC_RACE_CLOSE_FIRST);
            assertThat(afterCaseB)
                    .containsEntry("status", "CLOSED")
                    .containsEntry("signal_count", 2)
                    .containsEntry("closed_by", PM_USER)
                    .containsEntry("link_type", "SOLUTION")
                    .containsEntry("link_id", SOLUTION_LINK_1)
                    .containsEntry("link_title", "VPN Reconnect Solution")
                    .containsEntry("reopened_at", null)
                    .containsEntry("previous_link_type", null)
                    .containsEntry("previous_link_id", null);
            assertThat(afterCaseB.get("closed_at")).isNotNull();
        } finally {
            allowReopenCommit.countDown();
            allowCloseCommit.countDown();
            pool.shutdownNow();
        }
    }

    private static TSolveUser pmUser() {
        return new TSolveUser(PM_USER, "pm" + DOMAIN, "PM Reopen", Set.of(Role.PROJECT_MANAGER));
    }

    private static void awaitRowLockWait(JdbcTemplate db) {
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> {
            Integer waiting = db.queryForObject("SELECT count(*) FROM pg_locks WHERE NOT granted", Integer.class);
            assertThat(waiting).isGreaterThanOrEqualTo(1);
        });
    }

    private static void awaitLatch(CountDownLatch latch) {
        try {
            assertThat(latch.await(10, TimeUnit.SECONDS)).isTrue();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    private static void insertOpenTopic(
            JdbcTemplate db,
            UUID topicId,
            UUID departmentId,
            String title,
            String centre,
            UUID assigneeId,
            LocalDate dueDate,
            Instant createdAt) {
        db.update(
                """
                INSERT INTO knowledge_gap_topic (
                    knowledge_gap_topic_id, department_id, title, centre, status,
                    signal_count, last_signal_at, assignee_id, due_date, assigned_by, assigned_at, created_at)
                VALUES (?, ?, ?, CAST(? AS vector), 'OPEN', 1, ?, ?, ?, ?, ?, ?)
                """,
                topicId,
                departmentId,
                title,
                centre,
                Timestamp.from(createdAt),
                assigneeId,
                dueDate == null ? null : Date.valueOf(dueDate),
                PM_USER,
                Timestamp.from(createdAt),
                Timestamp.from(createdAt));
    }

    private static void insertClosedTopic(
            JdbcTemplate db,
            UUID topicId,
            UUID departmentId,
            String title,
            String centre,
            UUID assigneeId,
            LocalDate dueDate,
            Instant closedAt,
            String linkType,
            UUID linkId,
            String linkTitle) {
        Instant createdAt = closedAt.minus(Duration.ofDays(2));
        db.update(
                """
                INSERT INTO knowledge_gap_topic (
                    knowledge_gap_topic_id, department_id, title, centre, status,
                    signal_count, last_signal_at, assignee_id, due_date, assigned_by, assigned_at,
                    closed_at, closed_by, link_type, link_id, link_title, created_at)
                VALUES (?, ?, ?, CAST(? AS vector), 'CLOSED', 1, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                topicId,
                departmentId,
                title,
                centre,
                Timestamp.from(closedAt.minus(Duration.ofDays(1))),
                assigneeId,
                dueDate == null ? null : Date.valueOf(dueDate),
                assigneeId != null ? PM_USER : null,
                assigneeId != null ? Timestamp.from(createdAt) : null,
                Timestamp.from(closedAt),
                PM_USER,
                linkType,
                linkId,
                linkTitle,
                Timestamp.from(createdAt));
    }

    private static void insertGroupedSignal(
            JdbcTemplate db,
            String sourceRef,
            UUID departmentId,
            String text,
            String vectorLiteral,
            Instant occurredAt,
            UUID topicId) {
        db.update(
                """
                INSERT INTO knowledge_gap_signal (
                    kind, source_ref, department_id, text, vector, occurred_at, received_at, topic_id)
                VALUES ('CHATBOT_WEB', ?, ?, ?, CAST(? AS vector), ?, ?, ?)
                """,
                sourceRef,
                departmentId,
                text,
                vectorLiteral,
                Timestamp.from(occurredAt),
                Timestamp.from(occurredAt),
                topicId);
    }

    private static UUID insertUngroupedSignal(
            JdbcTemplate db,
            String sourceRef,
            UUID departmentId,
            String text,
            String vectorLiteral,
            Instant occurredAt) {
        return db.queryForObject(
                """
                INSERT INTO knowledge_gap_signal (
                    kind, source_ref, department_id, text, vector, occurred_at, received_at)
                VALUES ('CHATBOT_WEB', ?, ?, ?, CAST(? AS vector), ?, ?)
                RETURNING knowledge_gap_signal_id
                """,
                UUID.class,
                sourceRef,
                departmentId,
                text,
                vectorLiteral,
                Timestamp.from(occurredAt),
                Timestamp.from(occurredAt));
    }

    private static Map<String, Object> topicRow(JdbcTemplate db, UUID topicId) {
        return db.queryForMap("SELECT * FROM knowledge_gap_topic WHERE knowledge_gap_topic_id = ?", topicId);
    }

    private static List<Map<String, Object>> notificationsFor(JdbcTemplate db, UUID gapId) {
        return db.queryForList(
                "SELECT * FROM notification WHERE target_id = ? ORDER BY created_at ASC", gapId.toString());
    }

    private static String vector(float x, float y) {
        float[] values = new float[GapVectors.DIMENSIONS];
        values[0] = x;
        values[1] = y;
        return GapVectors.literal(values);
    }

    private static void cleanTenant(JdbcTemplate db) {
        for (UUID topicId : ALL_TOPICS) {
            db.update("DELETE FROM notification WHERE target_id = ?", topicId.toString());
        }
        db.update(
                "DELETE FROM notification WHERE recipient_account_id IN (?, ?, ?)",
                PM_USER,
                ASSIGNEE_ACTIVE,
                ASSIGNEE_DEACTIVATED);
        db.update("DELETE FROM knowledge_gap_signal WHERE source_ref LIKE 'kgr-%'");
        for (UUID topicId : ALL_TOPICS) {
            db.update("DELETE FROM knowledge_gap_signal WHERE topic_id = ?", topicId);
            db.update("DELETE FROM knowledge_gap_topic WHERE knowledge_gap_topic_id = ?", topicId);
        }
        db.update(
                "DELETE FROM project_membership WHERE project_id = ? OR user_id IN (?, ?, ?)",
                PROJECT_A,
                PM_USER,
                ASSIGNEE_ACTIVE,
                ASSIGNEE_DEACTIVATED);
        db.update("DELETE FROM project WHERE public_id = ?", PROJECT_A);
        db.update("DELETE FROM user_role WHERE user_id IN (?, ?, ?)", PM_USER, ASSIGNEE_ACTIVE, ASSIGNEE_DEACTIVATED);
        db.update(
                "DELETE FROM app_user WHERE email LIKE ? OR id IN (?, ?, ?)",
                "%" + DOMAIN,
                PM_USER,
                ASSIGNEE_ACTIVE,
                ASSIGNEE_DEACTIVATED);
        db.update("DELETE FROM department WHERE public_id = ?", DEPT_A);
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class Fixtures {

        @Bean
        static BeanFactoryPostProcessor preferRoutingTestContextForReopen() {
            return factory ->
                    factory.getBeanDefinition("threadLocalTenantContext").setPrimary(false);
        }

        @Bean
        @Primary
        TenantContext knowledgeGapReopenTenantContext(TwoTenantDatabases.RoutingTenantScope scope) {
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

        // Primary over ticket-repository's SolutionUseServiceImpl, the production port (Task 40).
        @Bean
        @Primary
        GapSolutionLinks knowledgeGapReopenSolutionLinks() {
            return (accountId, solutionId) ->
                    SOLUTION_LINK_1.equals(solutionId) ? Optional.of("VPN Reconnect Solution") : Optional.empty();
        }

        // Primary over KnowledgeGapWikiLinksAdapter, the production port (Task 24).
        @Bean
        @Primary
        GapWikiLinks knowledgeGapReopenWikiLinks() {
            return (accountId, pageId) ->
                    WIKI_LINK_1.equals(pageId) ? Optional.of("VPN Troubleshooting Wiki") : Optional.empty();
        }
    }
}
