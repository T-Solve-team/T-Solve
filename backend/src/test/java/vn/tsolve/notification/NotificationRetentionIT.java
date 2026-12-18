package vn.tsolve.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static vn.tsolve.identity.TwoTenantDatabases.ACME;
import static vn.tsolve.identity.TwoTenantDatabases.BETA;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.identity.TwoTenantDatabases;
import vn.tsolve.notification.config.NotificationRetentionProperties;
import vn.tsolve.notification.job.NotificationRetentionJobHandler;
import vn.tsolve.notification.job.NotificationRetentionRequest;
import vn.tsolve.notification.service.NotificationRetentionService;
import vn.tsolve.notification.service.NotificationSignalService;
import vn.tsolve.worker.service.impl.TenantExecutionServiceImpl;
import vn.tsolve.worker.support.FixedWorkerTenantService;

/** The nightly retention against real tenant databases (STORY-006). */
@ExtendWith(OutputCaptureExtension.class)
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
@Import({TwoTenantDatabases.class, NotificationRetentionIT.Fixtures.class})
class NotificationRetentionIT {

    private static final Instant NOW = Instant.parse("2026-12-08T00:00:00Z");
    private static final Instant CUTOFF = NOW.minus(Duration.ofDays(90));

    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final UUID unreadOwner = UUID.randomUUID();
    private final UUID readOnlyOwner = UUID.randomUUID();
    private final UUID recentOwner = UUID.randomUUID();

    @Autowired
    private TenantContext tenant;

    @Autowired
    private NotificationRetentionService retention;

    @Autowired
    private NotificationRetentionProperties properties;

    @AfterEach
    void clean() {
        for (var db : List.of(TwoTenantDatabases.tenantA(), TwoTenantDatabases.tenantB())) {
            db.update(
                    "DELETE FROM notification WHERE recipient_account_id IN (?, ?, ?)",
                    unreadOwner,
                    readOnlyOwner,
                    recentOwner);
        }
    }

    @Test
    void AC_006_1_deletesOldReadAndUnreadInActiveWorkspacesOnly() {
        var acme = TwoTenantDatabases.tenantA();
        var beta = TwoTenantDatabases.tenantB();
        for (var db : List.of(acme, beta)) {
            seed(db);
        }
        var signals = new RecordingSignals();
        // ACME is Active, BETA is Suspended: the run never touches BETA.
        var tenants = new FixedWorkerTenantService(Set.of(ACME), Set.of(BETA), tenant);

        handler(tenants, retention, signals).run(new NotificationRetentionRequest());

        // Strictly older rows go, read or unread; the row exactly at the cutoff and newer rows stay.
        assertThat(texts(acme)).containsExactlyInAnyOrder("at the cutoff", "recent unread");
        assertThat(texts(beta))
                .containsExactlyInAnyOrder(
                        "old unread", "old read", "old read 2", "just before", "at the cutoff", "recent unread");
        // Only the Accounts that lost an unread row are told, once each, after the commit.
        assertThat(signals.calls).containsExactly(Map.entry(ACME, Set.of(unreadOwner)));
        assertThat(signals.countWhenSignalled).isEqualTo(2);
    }

    @Test
    void AC_006_1_usesOneCutoffComputedFromTheConfiguredDays() {
        var acme = TwoTenantDatabases.tenantA();
        seed(acme);
        var tenants = new FixedWorkerTenantService(Set.of(ACME, BETA), Set.of(), tenant);
        var thirtyDays = new NotificationRetentionProperties("30");

        new NotificationRetentionJobHandler(
                        tenants,
                        new TenantExecutionServiceImpl(tenants),
                        retention,
                        new RecordingSignals(),
                        thirtyDays,
                        clock)
                .run(new NotificationRetentionRequest());

        assertThat(thirtyDays.days()).isEqualTo(30);
        assertThat(properties.days()).isEqualTo(90);
        // Every seeded row is older than 30 days except the recent one.
        assertThat(texts(acme)).containsExactly("recent unread");
    }

    @Test
    void AC_006_3_logsWorkspaceFailureAndContinues(CapturedOutput output) {
        var acme = TwoTenantDatabases.tenantA();
        var beta = TwoTenantDatabases.tenantB();
        seed(acme);
        seed(beta);
        var signals = new RecordingSignals();
        var tenants = new FixedWorkerTenantService(Set.of(ACME, BETA), Set.of(), tenant);
        NotificationRetentionService failsInAcme = cutoff -> {
            if (tenant.currentWorkspaceId().equals(Optional.of(ACME))) {
                throw new IllegalStateException("secret row value");
            }
            return retention.deleteCreatedBefore(cutoff);
        };

        handler(tenants, failsInAcme, signals).run(new NotificationRetentionRequest());

        assertThat(texts(acme)).hasSize(6);
        assertThat(texts(beta)).containsExactlyInAnyOrder("at the cutoff", "recent unread");
        assertThat(signals.calls).containsExactly(Map.entry(BETA, Set.of(unreadOwner)));
        assertThat(output.getAll())
                .contains("Notification retention failed in Workspace " + ACME)
                .doesNotContain("secret row value");
    }

    private NotificationRetentionJobHandler handler(
            FixedWorkerTenantService tenants, NotificationRetentionService service, NotificationSignalService signals) {
        return new NotificationRetentionJobHandler(
                tenants, new TenantExecutionServiceImpl(tenants), service, signals, properties, clock);
    }

    private void seed(JdbcTemplate db) {
        insert(db, unreadOwner, "old unread", CUTOFF.minus(Duration.ofDays(30)), false);
        insert(db, unreadOwner, "old read", CUTOFF.minus(Duration.ofDays(60)), true);
        insert(db, readOnlyOwner, "old read 2", CUTOFF.minus(Duration.ofDays(1)), true);
        insert(db, readOnlyOwner, "just before", CUTOFF.minusSeconds(1), true);
        insert(db, readOnlyOwner, "at the cutoff", CUTOFF, true);
        insert(db, recentOwner, "recent unread", NOW.minus(Duration.ofDays(1)), false);
    }

    private void insert(JdbcTemplate db, UUID recipient, String text, Instant createdAt, boolean read) {
        db.update("""
                INSERT INTO notification (recipient_account_id, type, target_type, target_id, target_title, text,
                                          created_at, read_at)
                VALUES (?, 'SOLUTION_REJECTED', 'SOLUTION', gen_random_uuid()::text, 'Target', ?,
                        ?::timestamptz, CASE WHEN ? THEN ?::timestamptz END)
                """, recipient, text, createdAt.toString(), read, createdAt.toString());
    }

    private List<String> texts(JdbcTemplate db) {
        return db.queryForList(
                "SELECT text FROM notification WHERE recipient_account_id IN (?, ?, ?)",
                String.class,
                unreadOwner,
                readOnlyOwner,
                recentOwner);
    }

    /** Remembers every call and how many rows were left when it came, to show it follows the commit. */
    private final class RecordingSignals implements NotificationSignalService {
        final List<Map.Entry<UUID, Set<UUID>>> calls = new ArrayList<>();
        int countWhenSignalled;

        @Override
        public void signal(UUID workspaceId, Collection<UUID> recipientAccountIds) {
            calls.add(Map.entry(workspaceId, Set.copyOf(recipientAccountIds)));
            countWhenSignalled = tenant.currentWorkspaceId().isEmpty()
                    ? TwoTenantDatabases.tenantA()
                            .queryForObject(
                                    "SELECT count(*) FROM notification WHERE recipient_account_id IN (?, ?, ?)",
                                    Integer.class,
                                    unreadOwner,
                                    readOnlyOwner,
                                    recentOwner)
                    : -1;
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
        @Primary
        TenantContext notificationRetentionTestContext(TwoTenantDatabases.RoutingTenantScope scope) {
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
