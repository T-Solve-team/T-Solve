package vn.tsolve.knowledgegap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static vn.tsolve.identity.TwoTenantDatabases.ACME;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.ApplicationEventPublisher;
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
import vn.tsolve.knowledgegap.dto.AssignKnowledgeGapRequest;
import vn.tsolve.knowledgegap.dto.KnowledgeGapDetailResponse;
import vn.tsolve.knowledgegap.event.KnowledgeGapReopenedEvent;
import vn.tsolve.knowledgegap.repository.GapVectors;
import vn.tsolve.knowledgegap.service.AssigneeOption;
import vn.tsolve.knowledgegap.service.KnowledgeGapAssignees;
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
@Import({TwoTenantDatabases.class, KnowledgeGapNotifyIT.Fixtures.class})
class KnowledgeGapNotifyIT {

    private static final String DOMAIN = "@kg-notify-it.test";
    private static final ZoneId WORKSPACE_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    private static final UUID PM_USER = UUID.fromString("552a0000-0000-0000-0000-000000000001");
    private static final UUID ASSIGNEE_USER = UUID.fromString("552a0000-0000-0000-0000-000000000002");
    private static final UUID DEPT_A = UUID.fromString("552a0000-0000-0000-0001-000000000001");
    private static final UUID PROJECT_A = UUID.fromString("552a0000-0000-0000-0002-000000000001");
    private static final UUID TOPIC_A = UUID.fromString("552a0000-0000-0000-0003-000000000001");

    @Autowired
    private TenantContext tenant;

    @Autowired
    private KnowledgeGapCommandService commandService;

    @Autowired
    private PlatformTransactionManager transactions;

    @Autowired
    private ApplicationEventPublisher events;

    @BeforeEach
    void seed() {
        cleanUp();
        JdbcTemplate acme = TwoTenantDatabases.tenantA();
        Instant createdAt = Instant.now().minusSeconds(3600).truncatedTo(ChronoUnit.SECONDS);

        acme.update("INSERT INTO department(public_id, name, status) VALUES (?, 'KG Notify Alpha', 'ACTIVE')", DEPT_A);
        acme.update("""
                INSERT INTO project(public_id, department_id, jira_project_key, status)
                VALUES (?, (SELECT department_id FROM department WHERE public_id = ?), 'KGNA', 'ACTIVE')
                """, PROJECT_A, DEPT_A);
        acme.update("""
                INSERT INTO app_user(id, email, full_name, status, created_at) VALUES
                    (?, ?, 'PM Notify', 'ACTIVE', now()),
                    (?, ?, 'Assignee Notify', 'ACTIVE', now())
                """, PM_USER, "pm" + DOMAIN, ASSIGNEE_USER, "assignee" + DOMAIN);
        acme.update("""
                INSERT INTO user_role(user_id, role, assigned_at) VALUES
                    (?, 'PROJECT_MANAGER', now()),
                    (?, 'TICKET_RESOLVER', now())
                """, PM_USER, ASSIGNEE_USER);
        acme.update(
                "INSERT INTO project_membership(user_id, project_id, role_in_project) VALUES (?, ?, 'PROJECT_MANAGER')",
                PM_USER,
                PROJECT_A);
        acme.update("""
                INSERT INTO knowledge_gap_topic (
                    knowledge_gap_topic_id, department_id, title, centre, status,
                    signal_count, last_signal_at, created_at)
                VALUES (?, ?, 'VPN drops after sleep', CAST(? AS vector), 'OPEN', 2, ?, ?)
                """, TOPIC_A, DEPT_A, unitVector(), Timestamp.from(createdAt), Timestamp.from(createdAt));

        // Same Account UUID exists in BETA so the test proves no notification leaks into the other Workspace.
        TwoTenantDatabases.tenantB().update("""
                        INSERT INTO app_user(id, email, full_name, status, created_at)
                        VALUES (?, ?, 'Beta Assignee', 'ACTIVE', now())
                        """, ASSIGNEE_USER, "beta-assignee" + DOMAIN);
    }

    @AfterEach
    void cleanUp() {
        cleanTenant(TwoTenantDatabases.tenantA());
        cleanTenant(TwoTenantDatabases.tenantB());
    }

    @Test
    void storesOneNotificationRowInAssigneeWorkspaceWhenAssignmentCommits_AC_004_2() {
        LocalDate dueDate = LocalDate.now(WORKSPACE_ZONE).plusDays(7);

        KnowledgeGapDetailResponse assigned = tenant.runIn(
                ACME,
                () -> commandService.assign(
                        pmUser(), TOPIC_A.toString(), new AssignKnowledgeGapRequest(ASSIGNEE_USER, dueDate)));
        assertThat(assigned.assignee().id()).isEqualTo(ASSIGNEE_USER);
        assertThat(assigned.dueDate()).isEqualTo(dueDate);

        JdbcTemplate acme = TwoTenantDatabases.tenantA();
        List<Map<String, Object>> rows = notificationsFor(acme, TOPIC_A);
        assertThat(rows).singleElement().satisfies(row -> {
            assertThat(row)
                    .containsEntry("recipient_account_id", ASSIGNEE_USER)
                    .containsEntry("type", "KNOWLEDGE_GAP_ASSIGNED")
                    .containsEntry("target_type", "KNOWLEDGE_GAP")
                    .containsEntry("target_id", TOPIC_A.toString())
                    .containsEntry("target_title", "VPN drops after sleep")
                    .containsEntry("target_key", null)
                    .containsEntry("jira_issue_key", null)
                    .containsEntry("project_name", "KG Notify Alpha")
                    .containsEntry("text", "Due " + dueDate)
                    .containsEntry("read_at", null);
            String eventKey = (String) row.get("event_key");
            assertThat(eventKey).startsWith("assign:");
            Instant keyTime = Instant.parse(eventKey.substring("assign:".length()));
            Instant storedAssignedAt = acme.queryForObject(
                            "SELECT assigned_at FROM knowledge_gap_topic WHERE knowledge_gap_topic_id = ?",
                            Timestamp.class,
                            TOPIC_A)
                    .toInstant();
            assertThat(keyTime).isCloseTo(storedAssignedAt, within(1, ChronoUnit.MILLIS));
        });
        assertThat(notificationsFor(TwoTenantDatabases.tenantB(), TOPIC_A)).isEmpty();
    }

    @Test
    void storesNoNotificationRowWhenAssignmentTransactionRollsBack_AC_004_2() {
        LocalDate dueDate = LocalDate.now(WORKSPACE_ZONE).plusDays(7);
        TransactionTemplate tx = new TransactionTemplate(transactions);

        tenant.runIn(
                ACME,
                () -> tx.executeWithoutResult(status -> {
                    commandService.assign(
                            pmUser(), TOPIC_A.toString(), new AssignKnowledgeGapRequest(ASSIGNEE_USER, dueDate));
                    status.setRollbackOnly();
                }));

        JdbcTemplate acme = TwoTenantDatabases.tenantA();
        UUID storedAssignee = acme.queryForObject(
                "SELECT assignee_id FROM knowledge_gap_topic WHERE knowledge_gap_topic_id = ?", UUID.class, TOPIC_A);
        assertThat(storedAssignee).isNull();
        assertThat(notificationsFor(acme, TOPIC_A)).isEmpty();
        assertThat(notificationsFor(TwoTenantDatabases.tenantB(), TOPIC_A)).isEmpty();
    }

    @Test
    void keepsCommittedAssignmentWhenNotificationFails_Edge22_AC_004_9() {
        JdbcTemplate acme = TwoTenantDatabases.tenantA();
        // A blank title makes NotificationService reject the call after the assignment has committed (N9).
        acme.update("UPDATE knowledge_gap_topic SET title = ' ' WHERE knowledge_gap_topic_id = ?", TOPIC_A);
        LocalDate dueDate = LocalDate.now(WORKSPACE_ZONE).plusDays(7);

        KnowledgeGapDetailResponse assigned = tenant.runIn(
                ACME,
                () -> commandService.assign(
                        pmUser(), TOPIC_A.toString(), new AssignKnowledgeGapRequest(ASSIGNEE_USER, dueDate)));
        assertThat(assigned.assignee().id()).isEqualTo(ASSIGNEE_USER);
        assertThat(assigned.dueDate()).isEqualTo(dueDate);

        Map<String, Object> topic = acme.queryForMap(
                "SELECT assignee_id, due_date FROM knowledge_gap_topic WHERE knowledge_gap_topic_id = ?", TOPIC_A);
        assertThat(topic).containsEntry("assignee_id", ASSIGNEE_USER);
        assertThat(((Date) topic.get("due_date")).toLocalDate()).isEqualTo(dueDate);
        assertThat(notificationsFor(acme, TOPIC_A)).isEmpty();
    }

    @Test
    void storesReopenedNotificationOnlyAfterCommitAndNeverOnRollback_AC_006_2() {
        Instant reopenedAt = Instant.parse("2026-12-10T05:30:00Z");
        KnowledgeGapReopenedEvent event = new KnowledgeGapReopenedEvent(
                TOPIC_A, ASSIGNEE_USER, "VPN drops after sleep", "KG Notify Alpha", 3, reopenedAt);
        TransactionTemplate tx = new TransactionTemplate(transactions);

        tenant.runIn(
                ACME,
                () -> tx.executeWithoutResult(status -> {
                    events.publishEvent(event);
                    status.setRollbackOnly();
                }));
        assertThat(notificationsFor(TwoTenantDatabases.tenantA(), TOPIC_A)).isEmpty();

        tenant.runIn(ACME, () -> tx.executeWithoutResult(status -> events.publishEvent(event)));

        assertThat(notificationsFor(TwoTenantDatabases.tenantA(), TOPIC_A))
                .singleElement()
                .satisfies(row -> assertThat(row)
                        .containsEntry("recipient_account_id", ASSIGNEE_USER)
                        .containsEntry("type", "KNOWLEDGE_GAP_REOPENED")
                        .containsEntry("target_type", "KNOWLEDGE_GAP")
                        .containsEntry("target_id", TOPIC_A.toString())
                        .containsEntry("target_title", "VPN drops after sleep")
                        .containsEntry("target_key", null)
                        .containsEntry("jira_issue_key", null)
                        .containsEntry("project_name", "KG Notify Alpha")
                        .containsEntry("text", "Reopened after 3 new signals")
                        .containsEntry("event_key", "reopen:" + reopenedAt)
                        .containsEntry("read_at", null));
        assertThat(notificationsFor(TwoTenantDatabases.tenantB(), TOPIC_A)).isEmpty();
    }

    private static TSolveUser pmUser() {
        return new TSolveUser(PM_USER, "pm" + DOMAIN, "PM Notify", Set.of(Role.PROJECT_MANAGER));
    }

    private static List<Map<String, Object>> notificationsFor(JdbcTemplate db, UUID gapId) {
        return db.queryForList("SELECT * FROM notification WHERE target_id = ?", gapId.toString());
    }

    private static String unitVector() {
        float[] vector = new float[GapVectors.DIMENSIONS];
        vector[0] = 1f;
        return GapVectors.literal(vector);
    }

    private static void cleanTenant(JdbcTemplate db) {
        db.update(
                "DELETE FROM notification WHERE target_id = ? OR recipient_account_id IN (?, ?)",
                TOPIC_A.toString(),
                PM_USER,
                ASSIGNEE_USER);
        db.update("DELETE FROM knowledge_gap_signal WHERE topic_id = ?", TOPIC_A);
        db.update("DELETE FROM knowledge_gap_topic WHERE knowledge_gap_topic_id = ?", TOPIC_A);
        db.update(
                "DELETE FROM project_membership WHERE project_id = ? OR user_id IN (?, ?)",
                PROJECT_A,
                PM_USER,
                ASSIGNEE_USER);
        db.update("DELETE FROM project WHERE public_id = ?", PROJECT_A);
        db.update("DELETE FROM user_role WHERE user_id IN (?, ?)", PM_USER, ASSIGNEE_USER);
        db.update("DELETE FROM app_user WHERE email LIKE ? OR id IN (?, ?)", "%" + DOMAIN, PM_USER, ASSIGNEE_USER);
        db.update("DELETE FROM department WHERE public_id = ?", DEPT_A);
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
        TenantContext knowledgeGapNotifyTenantContext(TwoTenantDatabases.RoutingTenantScope scope) {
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
        KnowledgeGapAssignees knowledgeGapNotifyAssignees() {
            return new KnowledgeGapAssignees() {
                @Override
                public List<AssigneeOption> search(String q, int limit) {
                    return List.of();
                }

                @Override
                public boolean isEligible(UUID accountId) {
                    return ASSIGNEE_USER.equals(accountId);
                }
            };
        }
    }
}
