package vn.tsolve.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static vn.tsolve.identity.TwoTenantDatabases.ACME;
import static vn.tsolve.identity.TwoTenantDatabases.BETA;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.identity.TwoTenantDatabases;
import vn.tsolve.notification.dto.NotificationStored;
import vn.tsolve.notification.dto.NotificationTarget;
import vn.tsolve.notification.dto.NotificationTargetType;
import vn.tsolve.notification.dto.NotificationType;
import vn.tsolve.notification.service.NotificationService;

@SpringBootTest(
        properties = {
            "TSOLVE_LOGIN_ORIGIN=http://login.localhost:8081",
            "TSOLVE_ADMIN_ORIGIN=http://admin.localhost:8081",
            "TSOLVE_SIGNING_KEY=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
            "GOOGLE_CLIENT_ID=test-client-id",
            "GOOGLE_CLIENT_SECRET=test-secret",
            "PLATFORM_OPERATOR_EMAILS=ops@example.test",
            "CORS_ALLOWED_ORIGINS=http://localhost:5173"
        })
@Import({TwoTenantDatabases.class, NotificationPersistenceIT.Fixtures.class})
class NotificationPersistenceIT {

    private static final NotificationType TYPE = NotificationType.SOLUTION_REJECTED;
    private final UUID recipient = UUID.randomUUID();
    private final UUID otherRecipient = UUID.randomUUID();
    private final String targetId = UUID.randomUUID().toString();

    @Autowired
    private TenantContext tenant;

    @Autowired
    private NotificationService service;

    @Autowired
    private PlatformTransactionManager transactions;

    @Autowired
    private DeliveryProbe delivery;

    @Autowired
    private JdbcTemplate routedJdbc;

    @AfterEach
    void cleanOwnRows() {
        for (var db : List.of(TwoTenantDatabases.tenantA(), TwoTenantDatabases.tenantB())) {
            db.update("DELETE FROM notification WHERE recipient_account_id IN (?, ?)", recipient, otherRecipient);
            db.update("DELETE FROM app_user WHERE id IN (?, ?)", recipient, otherRecipient);
        }
        delivery.entries.removeIf(entry -> Set.of(recipient, otherRecipient).contains(entry.recipientAccountId()));
    }

    @Test
    void AC_001_1_storesUnreadSnapshotPerDistinctRecipient() {
        var db = TwoTenantDatabases.tenantA();
        account(db, recipient, "ACTIVE");
        account(db, otherRecipient, "ACTIVE");
        var recipients = new HashSet<>(List.of(recipient, otherRecipient, recipient));

        tenant.runIn(ACME, () -> service.notify(recipients, TYPE, solution(null), "Review reason", null));

        assertThat(rows(db)).hasSize(2).allSatisfy(row -> assertThat(row)
                .containsEntry("type", TYPE.name())
                .containsEntry("target_type", "SOLUTION")
                .containsEntry("target_id", targetId)
                .containsEntry("target_title", "Fix login")
                .containsEntry("text", "Review reason")
                .containsEntry("read_at", null)
                .hasEntrySatisfying("created_at", value -> assertThat(value).isNotNull()));
        assertThat(rows(db))
                .extracting(row -> row.get("recipient_account_id"))
                .containsExactlyInAnyOrder(recipient, otherRecipient);
    }

    @Test
    void AC_001_1_roundTripsAllFourteenTypesAndNullableSolutionJiraIssueKey() {
        var db = TwoTenantDatabases.tenantA();
        account(db, recipient, "ACTIVE");
        Map<String, NotificationTargetType> catalogue = Map.ofEntries(
                Map.entry("ISSUE_HANDED_OVER", NotificationTargetType.ISSUE),
                Map.entry("ISSUE_ACTION_FAILED", NotificationTargetType.ISSUE),
                Map.entry("SOLUTION_WAITING_REVIEW", NotificationTargetType.SOLUTION),
                Map.entry("REVIEW_DEADLINE_NEAR", NotificationTargetType.SOLUTION),
                Map.entry("SOLUTION_CHANGES_REQUESTED", NotificationTargetType.SOLUTION),
                Map.entry("SOLUTION_REJECTED", NotificationTargetType.SOLUTION),
                Map.entry("SOLUTION_APPROVED", NotificationTargetType.SOLUTION),
                Map.entry("SOLUTION_NEEDS_UPDATE", NotificationTargetType.SOLUTION),
                Map.entry("SOLUTION_UPDATE_ASSIGNED", NotificationTargetType.SOLUTION),
                Map.entry("KNOWLEDGE_GAP_ASSIGNED", NotificationTargetType.KNOWLEDGE_GAP),
                Map.entry("KNOWLEDGE_GAP_REOPENED", NotificationTargetType.KNOWLEDGE_GAP),
                Map.entry("PROJECT_HANDED_OVER", NotificationTargetType.PROJECT),
                Map.entry("DEFAULT_RESOLVER_CLEARED", NotificationTargetType.PROJECT),
                Map.entry("JIRA_APP_REMOVED", NotificationTargetType.WORKSPACE));

        assertThat(NotificationType.values())
                .extracting(NotificationType::name)
                .containsExactlyInAnyOrderElementsOf(catalogue.keySet());
        tenant.runIn(
                ACME,
                () -> catalogue.forEach((name, kind) -> {
                    String id = kind == NotificationTargetType.ISSUE ? "OPS-251" : targetId;
                    service.notify(
                            Set.of(recipient),
                            NotificationType.valueOf(name),
                            new NotificationTarget(
                                    kind, id, "Target", null, name.equals(TYPE.name()) ? "OPS-251" : null, null),
                            null,
                            null);
                }));

        assertThat(rows(db)).hasSize(14).allSatisfy(row -> {
            var kind = catalogue.get(row.get("type"));
            assertThat(row)
                    .containsEntry("target_type", kind.name())
                    .containsEntry("jira_issue_key", TYPE.name().equals(row.get("type")) ? "OPS-251" : null)
                    .containsEntry("text", null);
        });
        assertThat(delivery.entries.stream()
                        .filter(entry -> entry.recipientAccountId().equals(recipient)))
                .hasSize(14)
                .allSatisfy(entry ->
                        assertThat(entry.target().jiraIssueKey()).isEqualTo(entry.type() == TYPE ? "OPS-251" : null));
    }

    @Test
    void AC_001_2_commitsSeparatelyAndSkipsSenderRollback() {
        var db = TwoTenantDatabases.tenantA();
        var sender = new TransactionTemplate(transactions);
        account(db, otherRecipient, "ACTIVE");
        tenant.runIn(
                ACME,
                () -> sender.executeWithoutResult(status -> {
                    send(otherRecipient, "rollback");
                    assertThat(rows(db)).isEmpty();
                    status.setRollbackOnly();
                }));
        assertThat(rows(db)).isEmpty();
        assertThat(delivered()).isEmpty();

        tenant.runIn(
                ACME,
                () -> sender.executeWithoutResult(status -> {
                    // The writer must see an Account created by the sender only after that sender commits.
                    account(routedJdbc, recipient, "ACTIVE");
                    var recipients = new HashSet<>(Set.of(recipient));
                    service.notify(recipients, TYPE, solution(null), null, "commit");
                    recipients.clear();
                    assertThat(rows(db)).isEmpty();
                    assertThat(delivered()).isEmpty();
                }));
        assertThat(rows(db)).singleElement().satisfies(row -> assertThat(row).containsEntry("event_key", "commit"));
        assertThat(delivered()).singleElement().satisfies(entry -> assertThat(entry.notificationId())
                .isEqualTo(rows(db).getFirst().get("notification_id")));
    }

    @Test
    void AC_001_3_concurrentReplayInsertsOnce() throws Exception {
        var db = TwoTenantDatabases.tenantA();
        account(db, recipient, "ACTIVE");
        var ready = new CountDownLatch(2);
        var start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            Callable<Void> replay = () -> {
                ready.countDown();
                assertThat(start.await(10, TimeUnit.SECONDS)).isTrue();
                tenant.runIn(ACME, () -> send(recipient, "same-action"));
                return null;
            };
            var first = pool.submit(replay);
            var second = pool.submit(replay);
            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            first.get(10, TimeUnit.SECONDS);
            second.get(10, TimeUnit.SECONDS);
        }
        assertThat(rows(db)).hasSize(1);
        assertThat(delivered()).hasSize(1);

        tenant.runIn(ACME, () -> send(recipient, null));
        tenant.runIn(ACME, () -> send(recipient, null));
        assertThat(rows(db))
                .extracting(row -> row.get("event_key"))
                .containsExactlyInAnyOrder("same-action", null, null);
        assertThat(delivered()).hasSize(3);
    }

    @Test
    void AC_001_4_skipsInactiveOrMissingAccounts() {
        var db = TwoTenantDatabases.tenantA();
        account(db, recipient, "ACTIVE");
        account(db, otherRecipient, "DEACTIVATED");

        tenant.runIn(
                ACME,
                () -> service.notify(
                        Set.of(recipient, otherRecipient, UUID.randomUUID()),
                        TYPE,
                        solution(null),
                        null,
                        "one-active"));

        assertThat(rows(db)).extracting(row -> row.get("recipient_account_id")).containsExactly(recipient);
        assertThat(delivered())
                .extracting(NotificationStored.Entry::recipientAccountId)
                .containsExactly(recipient);
    }

    @Test
    void AC_007_2_bindsCapturedWorkspaceWithOverlappingIds() {
        var acme = TwoTenantDatabases.tenantA();
        var beta = TwoTenantDatabases.tenantB();
        account(acme, recipient, "ACTIVE");
        account(beta, recipient, "ACTIVE");
        var sender = new TransactionTemplate(transactions);

        tenant.runIn(BETA, () -> {
            sender.executeWithoutResult(status -> tenant.runIn(ACME, () -> send(recipient, "workspace")));
            assertThat(tenant.currentWorkspaceId()).contains(BETA);
        });

        assertThat(rows(acme)).hasSize(1);
        assertThat(rows(beta)).isEmpty();
        assertThat(delivered()).hasSize(1);
        assertThat(tenant.currentWorkspaceId()).isEmpty();
    }

    @Test
    void AC_007_3_persistsOnlySpecifiedSnapshot() {
        var db = TwoTenantDatabases.tenantA();
        account(db, recipient, "ACTIVE");
        tenant.runIn(
                ACME,
                () -> service.notify(
                        Set.of(recipient),
                        TYPE,
                        new NotificationTarget(
                                NotificationTargetType.SOLUTION, targetId, "Title", "SRC-12", "OPS-251", "Ops"),
                        "Short note",
                        "action"));

        assertThat(rows(db)).singleElement().satisfies(row -> assertThat(row)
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
                .containsEntry("target_title", "Title")
                .containsEntry("target_key", "SRC-12")
                .containsEntry("jira_issue_key", "OPS-251")
                .containsEntry("project_name", "Ops")
                .containsEntry("text", "Short note"));
    }

    @Test
    void AC_007_4_preservesRowsOnDeactivation() {
        var db = TwoTenantDatabases.tenantA();
        account(db, recipient, "ACTIVE");
        tenant.runIn(ACME, () -> send(recipient, "before"));
        db.update("UPDATE app_user SET status = 'DEACTIVATED' WHERE id = ?", recipient);
        tenant.runIn(ACME, () -> send(recipient, "after"));

        assertThat(rows(db)).extracting(row -> row.get("event_key")).containsExactly("before");
        assertThat(delivered()).hasSize(1);
    }

    private NotificationTarget solution(String jiraIssueKey) {
        return new NotificationTarget(NotificationTargetType.SOLUTION, targetId, "Fix login", null, jiraIssueKey, null);
    }

    private void send(UUID account, String eventKey) {
        service.notify(Set.of(account), TYPE, solution(null), null, eventKey);
    }

    private List<Map<String, Object>> rows(JdbcTemplate db) {
        return db.queryForList(
                "SELECT * FROM notification WHERE recipient_account_id IN (?, ?)", recipient, otherRecipient);
    }

    private List<NotificationStored.Entry> delivered() {
        return delivery.entries.stream()
                .filter(entry -> entry.target().targetId().equals(targetId))
                .toList();
    }

    private static void account(JdbcTemplate db, UUID id, String status) {
        db.update(
                "INSERT INTO app_user (id, email, status, created_at) VALUES (?, ?, ?, now())",
                id,
                id + "@example.test",
                status);
    }

    static class DeliveryProbe {
        private final ConcurrentLinkedQueue<NotificationStored.Entry> entries = new ConcurrentLinkedQueue<>();

        @EventListener
        void record(NotificationStored stored) {
            var db = stored.workspaceId().equals(ACME) ? TwoTenantDatabases.tenantA() : TwoTenantDatabases.tenantB();
            for (var entry : stored.entries()) {
                assertThat(db.queryForObject(
                                "SELECT recipient_account_id FROM notification WHERE notification_id = ?",
                                UUID.class,
                                entry.notificationId()))
                        .isEqualTo(entry.recipientAccountId());
            }
            entries.addAll(stored.entries());
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class Fixtures {
        @Bean
        static BeanFactoryPostProcessor preferRoutingTestContext() {
            return factory ->
                    factory.getBeanDefinition("threadLocalTenantContext").setPrimary(false);
        }

        @Bean
        DeliveryProbe deliveryProbe() {
            return new DeliveryProbe();
        }

        @Bean
        @Primary
        TenantContext notificationTestContext(TwoTenantDatabases.RoutingTenantScope scope) {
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
