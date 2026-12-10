package vn.tsolve.analytics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.jackson.JacksonAutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import vn.tsolve.common.audit.AuditAction;
import vn.tsolve.common.audit.impl.AuditServiceImpl;
import vn.tsolve.common.tenant.RoutingRunner;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.common.tenant.TwoWorkspaceDatabases;
import vn.tsolve.identity.keycloak.KeycloakProvisioningProperties;
import vn.tsolve.platform.service.TenantAuditLog;
import vn.tsolve.support.PostgresTestBase;

class TenantAuditLogIT {
    private static final String ACTION = "WORKSPACE_RESTORED";
    private static TwoWorkspaceDatabases databases;

    // Each test gets its own actor because the audit table is append-only.
    private final String actor = "ops-script:" + UUID.randomUUID();

    @BeforeAll
    static void migrateWorkspaces() throws Exception {
        databases = TwoWorkspaceDatabases.create("tenant_audit");
    }

    @Test
    void AC_002_12_recordsOneWorkspaceAuditEntryWithoutASignedInUser() {
        routing().run(context -> {
            TenantContext tenant = context.getBean(TenantContext.class);
            TenantAuditLog audit = context.getBean(TenantAuditLog.class);
            JdbcTemplate jdbc = context.getBean(JdbcTemplate.class);
            UUID workspace = databases.a();
            Instant before = Instant.now().truncatedTo(ChronoUnit.MICROS);

            tenant.runIn(workspace, () -> audit.record(ACTION, actor, Map.of()));
            Instant after = Instant.now().plus(1, ChronoUnit.MICROS);

            var row = tenant.runIn(
                    workspace, () -> jdbc.queryForMap("SELECT * FROM audit_log_entry WHERE actor_email = ?", actor));
            assertThat(row)
                    .containsEntry("actor_id", null)
                    .containsEntry("actor_email", actor)
                    .containsEntry("action", ACTION)
                    .containsEntry("target_type", "WORKSPACE")
                    .containsEntry("target_id", workspace);
            assertThat(row.get("audit_log_entry_id")).isInstanceOf(UUID.class);
            assertThat(((Timestamp) row.get("created_at")).toInstant()).isBetween(before, after);
        });
    }

    @Test
    void AC_002_12_commitsTheAuditEntryWhenTheCallerRollsBack() {
        routing().run(context -> {
            TenantContext tenant = context.getBean(TenantContext.class);
            TenantAuditLog audit = context.getBean(TenantAuditLog.class);
            JdbcTemplate jdbc = context.getBean(JdbcTemplate.class);
            var outer = new TransactionTemplate(context.getBean(PlatformTransactionManager.class));

            tenant.runIn(databases.a(), () -> {
                outer.executeWithoutResult(status -> {
                    jdbc.update("INSERT INTO isolation_probes (note) VALUES (?)", actor);
                    audit.record(ACTION, actor, Map.of());
                    status.setRollbackOnly();
                });

                assertThat(jdbc.queryForObject(
                                "SELECT count(*) FROM isolation_probes WHERE note = ?", Integer.class, actor))
                        .isZero();
                assertThat(jdbc.queryForObject(
                                "SELECT count(*) FROM audit_log_entry WHERE actor_email = ?", Integer.class, actor))
                        .isEqualTo(1);
            });
        });
    }

    @Test
    void AC_002_12_writesOnlyToTheBoundWorkspaceDatabase() {
        routing().run(context -> {
            TenantContext tenant = context.getBean(TenantContext.class);
            TenantAuditLog audit = context.getBean(TenantAuditLog.class);

            tenant.runIn(databases.b(), () -> audit.record(ACTION, actor, Map.of()));

            assertThat(countInDatabase(databases.b())).isEqualTo(1);
            assertThat(countInDatabase(databases.a())).isZero();
        });
    }

    @Test
    void AC_002_12_preservesSnapshotTimeAndConsentReferenceAsJsonb() {
        routing().run(context -> {
            TenantContext tenant = context.getBean(TenantContext.class);
            TenantAuditLog audit = context.getBean(TenantAuditLog.class);
            JdbcTemplate jdbc = context.getBean(JdbcTemplate.class);
            Map<String, Object> detail =
                    Map.of("snapshotTime", "2026-12-09T08:30:00Z", "consentReference", "CONSENT-41");

            tenant.runIn(databases.a(), () -> {
                audit.record(ACTION, actor, detail);
                assertThat(jdbc.queryForMap("""
                                SELECT pg_typeof(details)::text AS detail_type, details->>'snapshotTime' AS snapshot,
                                    details->>'consentReference' AS consent
                                FROM audit_log_entry WHERE actor_email = ?
                                """, actor))
                        .containsEntry("detail_type", "jsonb")
                        .containsEntry("snapshot", detail.get("snapshotTime"))
                        .containsEntry("consent", detail.get("consentReference"));
            });
        });
    }

    @Test
    void AC_002_13_propagatesDatabaseFailureAndStoresNothing() {
        routing().run(context -> {
            TenantContext tenant = context.getBean(TenantContext.class);
            TenantAuditLog audit = context.getBean(TenantAuditLog.class);
            String oversizedActor = actor + "x".repeat(254);

            assertThatThrownBy(() -> tenant.runIn(databases.a(), () -> audit.record(ACTION, oversizedActor, Map.of())))
                    .isInstanceOf(DataIntegrityViolationException.class);
            assertThat(countInDatabase(databases.a(), oversizedActor)).isZero();
        });
    }

    @Test
    void AC_002_14_acceptsWorkspaceRestoredInTheDatabaseConstraint() {
        routing().run(context -> {
            TenantContext tenant = context.getBean(TenantContext.class);
            JdbcTemplate jdbc = context.getBean(JdbcTemplate.class);
            UUID workspace = databases.a();

            assertThat(AuditAction.valueOf(ACTION).name()).isEqualTo(ACTION);
            tenant.runIn(workspace, () -> {
                assertThat(jdbc.update("""
                                INSERT INTO audit_log_entry (actor_email, action, target_type, target_id, created_at)
                                VALUES (?, ?, 'WORKSPACE', ?, now())
                                """, actor, ACTION, workspace)).isEqualTo(1);
            });
        });
    }

    @Test
    void AC_002_15_exposesTheAuditBeanInTheOpsProfile() {
        routing()
                .withInitializer(context -> context.getEnvironment().setActiveProfiles("ops"))
                .withUserConfiguration(OpsProperties.class)
                .withPropertyValues(
                        "tsolve.keycloak-provisioning.base-url=https://login.example.test",
                        "tsolve.keycloak-provisioning.site-origin-template=https://{slug}.example.test",
                        "tsolve.keycloak-provisioning.admin-client-secret=ops-test-admin",
                        "tsolve.keycloak-provisioning.google-client-id=ops-test-google",
                        "tsolve.keycloak-provisioning.google-client-secret=ops-test-secret")
                .run(context -> {
                    assertThat(context.getEnvironment().getActiveProfiles()).containsExactly("ops");
                    assertThat(context).hasSingleBean(TenantAuditLog.class);
                });
    }

    private static ApplicationContextRunner routing() {
        return RoutingRunner.routing(databases.routingVariables())
                .withConfiguration(AutoConfigurations.of(JacksonAutoConfiguration.class))
                .withUserConfiguration(AuditComponents.class);
    }

    private int countInDatabase(UUID workspace) throws Exception {
        return countInDatabase(workspace, actor);
    }

    private int countInDatabase(UUID workspace, String actor) throws Exception {
        try (var connection = PostgresTestBase.superuserConnection(databases.databaseName(workspace))) {
            // Read the physical database directly so row policies cannot hide a misrouted entry.
            var jdbc = new JdbcTemplate(new SingleConnectionDataSource(connection, true));
            return jdbc.queryForObject(
                    "SELECT count(*) FROM audit_log_entry WHERE actor_email = ?", Integer.class, actor);
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    @ComponentScan(basePackageClasses = AuditServiceImpl.class)
    static class AuditComponents {}

    @TestConfiguration(proxyBeanMethods = false)
    @EnableConfigurationProperties(KeycloakProvisioningProperties.class)
    static class OpsProperties {}
}
