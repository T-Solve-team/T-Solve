package vn.tsolve.knowledgegap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static vn.tsolve.identity.TwoTenantDatabases.ACME;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.identity.TwoTenantDatabases;
import vn.tsolve.identity.dto.ProjectHandedOver;
import vn.tsolve.knowledgegap.repository.GapVectors;
import vn.tsolve.knowledgegap.service.impl.GapHandoverListener;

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
@Import({TwoTenantDatabases.class, GapHandoverIT.Fixtures.class})
class GapHandoverIT {

    private static final String DOMAIN = "@kg-handover-it.test";
    private static final Instant ORIGINAL_ASSIGNED_AT = Instant.parse("2026-12-08T04:00:00Z");
    private static final Instant HANDOVER_TIME = Instant.parse("2026-12-10T09:15:00Z");
    private static final LocalDate DUE_FUTURE = LocalDate.of(2026, 12, 20);
    private static final LocalDate DUE_PAST = LocalDate.of(2026, 12, 1);
    private static final LocalDate DUE_OTHER = LocalDate.of(2026, 12, 25);

    private static final UUID PREVIOUS_PM = UUID.fromString("552e0000-0000-0000-0000-000000000001");
    private static final UUID RECIPIENT_ALICE = UUID.fromString("552e0000-0000-0000-0000-000000000002");
    private static final UUID RECIPIENT_BOB = UUID.fromString("552e0000-0000-0000-0000-000000000003");
    private static final UUID OTHER_USER = UUID.fromString("552e0000-0000-0000-0000-000000000004");

    private static final UUID DEPT_A = UUID.fromString("552e0000-0000-0000-0001-000000000001");
    private static final UUID DEPT_B = UUID.fromString("552e0000-0000-0000-0001-000000000002");

    private static final UUID PROJECT_A = UUID.fromString("552e0000-0000-0000-0002-000000000001");
    private static final UUID PROJECT_A2 = UUID.fromString("552e0000-0000-0000-0002-000000000002");
    private static final UUID PROJECT_B = UUID.fromString("552e0000-0000-0000-0002-000000000003");

    private static final UUID TOPIC_OPEN_1 = UUID.fromString("552e0000-0000-0000-0003-000000000001");
    private static final UUID TOPIC_OPEN_2 = UUID.fromString("552e0000-0000-0000-0003-000000000002");
    private static final UUID TOPIC_OPEN_3 = UUID.fromString("552e0000-0000-0000-0003-000000000003");
    private static final UUID TOPIC_CLOSED_A = UUID.fromString("552e0000-0000-0000-0003-000000000004");
    private static final UUID TOPIC_OPEN_B = UUID.fromString("552e0000-0000-0000-0003-000000000005");
    private static final UUID TOPIC_NO_DEPT = UUID.fromString("552e0000-0000-0000-0003-000000000006");
    private static final UUID TOPIC_OTHER_ASSIGNEE = UUID.fromString("552e0000-0000-0000-0003-000000000007");
    private static final UUID TOPIC_BETA = UUID.fromString("552e0000-0000-0000-0003-000000000099");

    private static final List<UUID> ALL_ACME_TOPICS = List.of(
            TOPIC_OPEN_1,
            TOPIC_OPEN_2,
            TOPIC_OPEN_3,
            TOPIC_CLOSED_A,
            TOPIC_OPEN_B,
            TOPIC_NO_DEPT,
            TOPIC_OTHER_ASSIGNEE);

    @Autowired
    private TenantContext tenant;

    @Autowired
    private ApplicationEventPublisher events;

    @BeforeEach
    void seed() {
        cleanUp();
        JdbcTemplate acme = TwoTenantDatabases.tenantA();

        acme.update("""
                INSERT INTO department(public_id, name, status) VALUES
                    (?, 'KG Handover Alpha', 'ACTIVE'),
                    (?, 'KG Handover Beta', 'ACTIVE')
                """, DEPT_A, DEPT_B);
        acme.update("""
                INSERT INTO project(public_id, department_id, jira_project_key, status)
                VALUES (?, (SELECT department_id FROM department WHERE public_id = ?), 'KGHA', 'ACTIVE'),
                       (?, (SELECT department_id FROM department WHERE public_id = ?), 'KGH2', 'ACTIVE'),
                       (?, (SELECT department_id FROM department WHERE public_id = ?), 'KGHB', 'ACTIVE')
                """, PROJECT_A, DEPT_A, PROJECT_A2, DEPT_A, PROJECT_B, DEPT_B);
        acme.update(
                """
                INSERT INTO app_user(id, email, full_name, status, created_at) VALUES
                    (?, ?, 'Previous PM', 'ACTIVE', now()),
                    (?, ?, 'Alice Nguyen', 'ACTIVE', now()),
                    (?, ?, 'Bob Tran', 'ACTIVE', now()),
                    (?, ?, 'Other Resolver', 'ACTIVE', now())
                """,
                PREVIOUS_PM,
                "prev" + DOMAIN,
                RECIPIENT_ALICE,
                "z-alice" + DOMAIN,
                RECIPIENT_BOB,
                "a-bob" + DOMAIN,
                OTHER_USER,
                "other" + DOMAIN);
        acme.update("""
                INSERT INTO user_role(user_id, role, assigned_at) VALUES
                    (?, 'PROJECT_MANAGER', now()),
                    (?, 'PROJECT_MANAGER', now()),
                    (?, 'PROJECT_MANAGER', now()),
                    (?, 'TICKET_RESOLVER', now())
                """, PREVIOUS_PM, RECIPIENT_ALICE, RECIPIENT_BOB, OTHER_USER);

        // Post-handover memberships: Alice and Bob manage PROJECT_A; previous PM still manages PROJECT_B (DEPT_B).
        acme.update("""
                INSERT INTO project_membership(user_id, project_id, role_in_project) VALUES
                    (?, ?, 'PROJECT_MANAGER'),
                    (?, ?, 'PROJECT_MANAGER'),
                    (?, ?, 'PROJECT_MANAGER')
                """, RECIPIENT_ALICE, PROJECT_A, RECIPIENT_BOB, PROJECT_A, PREVIOUS_PM, PROJECT_B);

        insertTopic(acme, TOPIC_OPEN_1, DEPT_A, "VPN drops after sleep", "OPEN", PREVIOUS_PM, DUE_FUTURE);
        insertTopic(acme, TOPIC_OPEN_2, DEPT_A, "SSO token loop on mobile", "OPEN", PREVIOUS_PM, DUE_PAST);
        insertTopic(acme, TOPIC_OPEN_3, DEPT_A, "Reopened badge issue", "OPEN", PREVIOUS_PM, null);
        insertTopic(acme, TOPIC_CLOSED_A, DEPT_A, "Closed VPN topic", "CLOSED", PREVIOUS_PM, DUE_OTHER);
        insertTopic(acme, TOPIC_OPEN_B, DEPT_B, "Other department topic", "OPEN", PREVIOUS_PM, DUE_OTHER);
        insertTopic(acme, TOPIC_NO_DEPT, null, "No department topic", "OPEN", PREVIOUS_PM, DUE_OTHER);
        insertTopic(acme, TOPIC_OTHER_ASSIGNEE, DEPT_A, "Assigned to someone else", "OPEN", OTHER_USER, DUE_OTHER);

        // Same accounts and DEPT_A in BETA so the test proves no handover or notification leaks into BETA.
        JdbcTemplate beta = TwoTenantDatabases.tenantB();
        beta.update("INSERT INTO department(public_id, name, status) VALUES (?, 'Beta Alpha', 'ACTIVE')", DEPT_A);
        beta.update("""
                INSERT INTO app_user(id, email, full_name, status, created_at) VALUES
                    (?, ?, 'Beta Previous PM', 'ACTIVE', now()),
                    (?, ?, 'Beta Alice', 'ACTIVE', now())
                """, PREVIOUS_PM, "beta-prev" + DOMAIN, RECIPIENT_ALICE, "beta-alice" + DOMAIN);
        insertTopic(beta, TOPIC_BETA, DEPT_A, "Beta tenant topic", "OPEN", PREVIOUS_PM, DUE_FUTURE);
    }

    @AfterEach
    void cleanUp() {
        cleanTenant(TwoTenantDatabases.tenantA(), ALL_ACME_TOPICS);
        cleanTenant(TwoTenantDatabases.tenantB(), List.of(TOPIC_BETA));
    }

    @Test
    void movesOpenTopicsOfDepartmentKeepsDueDatesAndStoresNotificationRows_AC_008_2() {
        ProjectHandedOver event = handoverEvent();

        tenant.runIn(ACME, () -> events.publishEvent(event));

        JdbcTemplate acme = TwoTenantDatabases.tenantA();
        assertTopicAssignee(acme, TOPIC_OPEN_1, RECIPIENT_ALICE, DUE_FUTURE, null, HANDOVER_TIME);
        assertTopicAssignee(acme, TOPIC_OPEN_2, RECIPIENT_ALICE, DUE_PAST, null, HANDOVER_TIME);
        assertTopicAssignee(acme, TOPIC_OPEN_3, RECIPIENT_ALICE, null, null, HANDOVER_TIME);

        // Closed, other-department, no-department, and other-assignee topics stay untouched.
        assertTopicAssignee(acme, TOPIC_CLOSED_A, PREVIOUS_PM, DUE_OTHER, PREVIOUS_PM, ORIGINAL_ASSIGNED_AT);
        assertTopicAssignee(acme, TOPIC_OPEN_B, PREVIOUS_PM, DUE_OTHER, PREVIOUS_PM, ORIGINAL_ASSIGNED_AT);
        assertTopicAssignee(acme, TOPIC_NO_DEPT, PREVIOUS_PM, DUE_OTHER, PREVIOUS_PM, ORIGINAL_ASSIGNED_AT);
        assertTopicAssignee(acme, TOPIC_OTHER_ASSIGNEE, OTHER_USER, DUE_OTHER, OTHER_USER, ORIGINAL_ASSIGNED_AT);

        String expectedKey = "handover:" + PREVIOUS_PM + ":" + HANDOVER_TIME;
        List<Map<String, Object>> notifications = knowledgeGapNotifications(acme);
        assertThat(notifications).hasSize(3);
        Map<String, Map<String, Object>> byTargetId =
                notifications.stream().collect(Collectors.toMap(row -> (String) row.get("target_id"), row -> row));

        assertThat(byTargetId.keySet())
                .containsExactlyInAnyOrder(TOPIC_OPEN_1.toString(), TOPIC_OPEN_2.toString(), TOPIC_OPEN_3.toString());
        assertThat(byTargetId.get(TOPIC_OPEN_1.toString()))
                .containsEntry("recipient_account_id", RECIPIENT_ALICE)
                .containsEntry("type", "KNOWLEDGE_GAP_ASSIGNED")
                .containsEntry("target_type", "KNOWLEDGE_GAP")
                .containsEntry("target_title", "VPN drops after sleep")
                .containsEntry("target_key", null)
                .containsEntry("jira_issue_key", null)
                .containsEntry("project_name", "KG Handover Alpha")
                .containsEntry("text", "Due " + DUE_FUTURE)
                .containsEntry("event_key", expectedKey)
                .containsEntry("read_at", null);
        assertThat(byTargetId.get(TOPIC_OPEN_2.toString()))
                .containsEntry("recipient_account_id", RECIPIENT_ALICE)
                .containsEntry("type", "KNOWLEDGE_GAP_ASSIGNED")
                .containsEntry("project_name", "KG Handover Alpha")
                .containsEntry("text", "Due " + DUE_PAST)
                .containsEntry("event_key", expectedKey);
        assertThat(byTargetId.get(TOPIC_OPEN_3.toString()))
                .containsEntry("recipient_account_id", RECIPIENT_ALICE)
                .containsEntry("type", "KNOWLEDGE_GAP_ASSIGNED")
                .containsEntry("project_name", "KG Handover Alpha")
                .containsEntry("text", null)
                .containsEntry("event_key", expectedKey);

        // BETA tenant stays completely isolated.
        assertTopicAssignee(
                TwoTenantDatabases.tenantB(), TOPIC_BETA, PREVIOUS_PM, DUE_FUTURE, PREVIOUS_PM, ORIGINAL_ASSIGNED_AT);
        assertThat(knowledgeGapNotifications(TwoTenantDatabases.tenantB())).isEmpty();
    }

    @Test
    void movesNothingAndSendsNoSecondNotificationWhenEventIsReplayed_Edge30_AC_008_5() {
        ProjectHandedOver event = handoverEvent();
        JdbcTemplate acme = TwoTenantDatabases.tenantA();

        tenant.runIn(ACME, () -> events.publishEvent(event));
        List<UUID> firstNotificationIds = knowledgeGapNotifications(acme).stream()
                .map(row -> (UUID) row.get("notification_id"))
                .toList();
        assertThat(firstNotificationIds).hasSize(3);

        // Replaying the exact same event moves nothing and inserts no second notification.
        tenant.runIn(ACME, () -> events.publishEvent(event));

        assertTopicAssignee(acme, TOPIC_OPEN_1, RECIPIENT_ALICE, DUE_FUTURE, null, HANDOVER_TIME);
        assertTopicAssignee(acme, TOPIC_OPEN_2, RECIPIENT_ALICE, DUE_PAST, null, HANDOVER_TIME);
        assertTopicAssignee(acme, TOPIC_OPEN_3, RECIPIENT_ALICE, null, null, HANDOVER_TIME);
        List<UUID> afterReplayIds = knowledgeGapNotifications(acme).stream()
                .map(row -> (UUID) row.get("notification_id"))
                .toList();
        assertThat(afterReplayIds).containsExactlyInAnyOrderElementsOf(firstNotificationIds);
    }

    @Test
    void movesNothingWhenPreviousPmStillManagesAnotherProjectOfDepartment_Edge31_AC_008_3() {
        JdbcTemplate acme = TwoTenantDatabases.tenantA();
        acme.update(
                "INSERT INTO project_membership(user_id, project_id, role_in_project) VALUES (?, ?, 'PROJECT_MANAGER')",
                PREVIOUS_PM,
                PROJECT_A2);

        tenant.runIn(ACME, () -> events.publishEvent(handoverEvent()));

        assertTopicAssignee(acme, TOPIC_OPEN_1, PREVIOUS_PM, DUE_FUTURE, PREVIOUS_PM, ORIGINAL_ASSIGNED_AT);
        assertTopicAssignee(acme, TOPIC_OPEN_2, PREVIOUS_PM, DUE_PAST, PREVIOUS_PM, ORIGINAL_ASSIGNED_AT);
        assertTopicAssignee(acme, TOPIC_OPEN_3, PREVIOUS_PM, null, PREVIOUS_PM, ORIGINAL_ASSIGNED_AT);
        assertThat(knowledgeGapNotifications(acme)).isEmpty();
    }

    @Test
    void rollsBackAllMovesLogsSingleErrorWithOnlyProjectIdAndDoesNotThrow_Edge32_AC_008_6() {
        JdbcTemplate acme = TwoTenantDatabases.tenantA();
        installFailOnThirdUpdateTrigger(acme);

        Logger listenerLogger = (Logger) LoggerFactory.getLogger(GapHandoverListener.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        listenerLogger.addAppender(appender);
        try {
            assertThatCode(() -> tenant.runIn(ACME, () -> events.publishEvent(handoverEvent())))
                    .doesNotThrowAnyException();
        } finally {
            listenerLogger.detachAppender(appender);
            appender.stop();
            dropFailOnThirdUpdateTrigger(acme);
        }

        // All 3 updates (including the 2 that succeeded before the 3rd failed) must be rolled back.
        assertTopicAssignee(acme, TOPIC_OPEN_1, PREVIOUS_PM, DUE_FUTURE, PREVIOUS_PM, ORIGINAL_ASSIGNED_AT);
        assertTopicAssignee(acme, TOPIC_OPEN_2, PREVIOUS_PM, DUE_PAST, PREVIOUS_PM, ORIGINAL_ASSIGNED_AT);
        assertTopicAssignee(acme, TOPIC_OPEN_3, PREVIOUS_PM, null, PREVIOUS_PM, ORIGINAL_ASSIGNED_AT);
        assertThat(knowledgeGapNotifications(acme)).isEmpty();

        assertThat(appender.list).singleElement().satisfies(logEvent -> {
            assertThat(logEvent.getLevel()).isEqualTo(Level.ERROR);
            assertThat(logEvent.getFormattedMessage())
                    .contains(PROJECT_A.toString())
                    .doesNotContain("Payroll VPN secret")
                    .doesNotContain("VPN drops after sleep")
                    .doesNotContain("SSO token loop on mobile")
                    .doesNotContain("Reopened badge issue")
                    .doesNotContain("KGHA")
                    .doesNotContain("KG Handover Alpha")
                    .doesNotContain("Alice Nguyen")
                    .doesNotContain("z-alice" + DOMAIN);
            assertThat(logEvent.getThrowableProxy()).isNull();
        });
    }

    private static ProjectHandedOver handoverEvent() {
        return new ProjectHandedOver(
                PROJECT_A,
                PREVIOUS_PM,
                Set.of(RECIPIENT_BOB, RECIPIENT_ALICE),
                HANDOVER_TIME,
                "KGHA",
                "KG Handover Alpha",
                "Project KGHA was handed over",
                "run-kg-14:" + PREVIOUS_PM);
    }

    private static List<Map<String, Object>> knowledgeGapNotifications(JdbcTemplate db) {
        return db.queryForList("SELECT * FROM notification WHERE target_type = 'KNOWLEDGE_GAP'");
    }

    private static void assertTopicAssignee(
            JdbcTemplate db,
            UUID topicId,
            UUID expectedAssignee,
            LocalDate expectedDueDate,
            UUID expectedAssignedBy,
            Instant expectedAssignedAt) {
        Map<String, Object> row = db.queryForMap(
                "SELECT assignee_id, due_date, assigned_by, assigned_at"
                        + " FROM knowledge_gap_topic WHERE knowledge_gap_topic_id = ?",
                topicId);
        assertThat(row.get("assignee_id")).isEqualTo(expectedAssignee);
        Date storedDueDate = (Date) row.get("due_date");
        assertThat(storedDueDate == null ? null : storedDueDate.toLocalDate()).isEqualTo(expectedDueDate);
        assertThat(row.get("assigned_by")).isEqualTo(expectedAssignedBy);
        assertThat(((Timestamp) row.get("assigned_at")).toInstant()).isEqualTo(expectedAssignedAt);
    }

    private static void insertTopic(
            JdbcTemplate db,
            UUID id,
            UUID departmentId,
            String title,
            String status,
            UUID assigneeId,
            LocalDate dueDate) {
        db.update(
                """
                INSERT INTO knowledge_gap_topic (
                    knowledge_gap_topic_id, department_id, title, centre, status,
                    signal_count, last_signal_at, assignee_id, due_date, assigned_by, assigned_at, created_at)
                VALUES (?, ?, ?, CAST(? AS vector), ?, 2, ?, ?, ?, ?, ?, ?)
                """,
                id,
                departmentId,
                title,
                unitVector(),
                status,
                Timestamp.from(ORIGINAL_ASSIGNED_AT),
                assigneeId,
                dueDate == null ? null : Date.valueOf(dueDate),
                assigneeId,
                Timestamp.from(ORIGINAL_ASSIGNED_AT),
                Timestamp.from(ORIGINAL_ASSIGNED_AT));
    }

    private static void installFailOnThirdUpdateTrigger(JdbcTemplate db) {
        db.execute("""
                CREATE OR REPLACE FUNCTION fail_third_kg_handover_update() RETURNS trigger AS $$
                DECLARE
                    updates integer;
                BEGIN
                    updates := COALESCE(
                        NULLIF(current_setting('kg_test.handover_updates', true), ''), '0')::integer + 1;
                    PERFORM set_config('kg_test.handover_updates', updates::text, true);
                    IF updates >= 3 THEN
                        RAISE EXCEPTION 'Simulated failure after 2 updates: Payroll VPN secret';
                    END IF;
                    RETURN NEW;
                END;
                $$ LANGUAGE plpgsql
                """);
        db.execute("""
                CREATE TRIGGER trg_fail_third_kg_handover_update
                BEFORE UPDATE ON knowledge_gap_topic
                FOR EACH ROW EXECUTE FUNCTION fail_third_kg_handover_update()
                """);
    }

    private static void dropFailOnThirdUpdateTrigger(JdbcTemplate db) {
        db.execute("DROP TRIGGER IF EXISTS trg_fail_third_kg_handover_update ON knowledge_gap_topic");
        db.execute("DROP FUNCTION IF EXISTS fail_third_kg_handover_update()");
    }

    private static String unitVector() {
        float[] vector = new float[GapVectors.DIMENSIONS];
        vector[0] = 1f;
        return GapVectors.literal(vector);
    }

    private static void cleanTenant(JdbcTemplate db, List<UUID> topicIds) {
        dropFailOnThirdUpdateTrigger(db);
        db.update(
                "DELETE FROM notification WHERE target_id = ? OR recipient_account_id IN (?, ?, ?, ?)",
                PROJECT_A.toString(),
                PREVIOUS_PM,
                RECIPIENT_ALICE,
                RECIPIENT_BOB,
                OTHER_USER);
        for (UUID topicId : topicIds) {
            db.update("DELETE FROM notification WHERE target_id = ?", topicId.toString());
            db.update("DELETE FROM knowledge_gap_signal WHERE topic_id = ?", topicId);
            db.update("DELETE FROM knowledge_gap_topic WHERE knowledge_gap_topic_id = ?", topicId);
        }
        db.update(
                "DELETE FROM project_membership WHERE project_id IN (?, ?, ?) OR user_id IN (?, ?, ?, ?)",
                PROJECT_A,
                PROJECT_A2,
                PROJECT_B,
                PREVIOUS_PM,
                RECIPIENT_ALICE,
                RECIPIENT_BOB,
                OTHER_USER);
        db.update("DELETE FROM project WHERE public_id IN (?, ?, ?)", PROJECT_A, PROJECT_A2, PROJECT_B);
        db.update(
                "DELETE FROM user_role WHERE user_id IN (?, ?, ?, ?)",
                PREVIOUS_PM,
                RECIPIENT_ALICE,
                RECIPIENT_BOB,
                OTHER_USER);
        db.update(
                "DELETE FROM app_user WHERE email LIKE ? OR id IN (?, ?, ?, ?)",
                "%" + DOMAIN,
                PREVIOUS_PM,
                RECIPIENT_ALICE,
                RECIPIENT_BOB,
                OTHER_USER);
        db.update("DELETE FROM department WHERE public_id IN (?, ?)", DEPT_A, DEPT_B);
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class Fixtures {

        @Bean
        static BeanFactoryPostProcessor preferRoutingTestContext() {
            return factory ->
                    factory.getBeanDefinition("threadLocalTenantContext").setPrimary(false);
        }

        @Bean
        @Primary
        TenantContext gapHandoverTenantContext(TwoTenantDatabases.RoutingTenantScope scope) {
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
    }
}
