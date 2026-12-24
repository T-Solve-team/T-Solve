package vn.tsolve.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.zaxxer.hikari.HikariDataSource;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;
import org.springframework.boot.autoconfigure.jdbc.JdbcTemplateAutoConfiguration;
import org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration;
import org.springframework.boot.autoconfigure.transaction.TransactionAutoConfiguration;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ApplicationContext;
import org.springframework.context.SmartLifecycle;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import vn.tsolve.common.tenant.RoutingRunner;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.common.tenant.TwoWorkspaceDatabases;
import vn.tsolve.identity.account.Account;
import vn.tsolve.identity.account.AccountRepository;
import vn.tsolve.identity.service.WorkspaceEmailRegistry;
import vn.tsolve.identity.service.impl.PlatformWorkspaceEmailRegistry;
import vn.tsolve.identity.service.impl.WorkspaceEmailBackfill;
import vn.tsolve.identity.signin.port.PlatformTenantScope;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.platform.dto.WorkspaceStatus;

/** The email adapter and its backfill (KAN-247) over a real Registry and two real Workspace databases. */
@ExtendWith(OutputCaptureExtension.class)
class WorkspaceEmailRegistryIT {

    private TwoWorkspaceDatabases databases;
    private UUID older;
    private UUID newer;

    @BeforeEach
    void createWorkspaces() throws Exception {
        databases = TwoWorkspaceDatabases.create("wer");
        older = databases.b(); // the second row, so neither the insertion nor the name order gives it
        newer = databases.a();
        databases.setAge(older, 10);
        databases.setAge(newer, 1);
    }

    @Test
    @DisplayName("AC-005.16 the email one Workspace claimed is refused to another, whatever its case")
    void refusesAnEmailOfAnotherWorkspace_AC_005_16() {
        web().run(context -> {
            assertThat(claim(context, older, "ann@example.test")).isTrue();
            assertThat(claim(context, newer, "Ann@Example.test")).isFalse();
            assertThat(claim(context, older, "ann@example.test")).isTrue();
        });
    }

    @Test
    @DisplayName("AC-005.16 AC-013.5 a failed save keeps the claim, and a second try succeeds")
    void keepsTheClaimWhenTheSaveFails_AC_005_16_AC_013_5() {
        web().run(context -> {
            var transaction = new TransactionTemplate(context.getBean(PlatformTransactionManager.class));
            var tenant = context.getBean(TenantContext.class);
            assertThatThrownBy(() -> tenant.runIn(
                            older,
                            () -> transaction.executeWithoutResult(status -> {
                                assertThat(claim(context, "ann@example.test")).isTrue();
                                throw new IllegalStateException("save failed");
                            })))
                    .hasMessage("save failed");

            assertThat(databases.claimedEmails()).containsExactly(Map.entry("ann@example.test", older));
            assertThat(claim(context, newer, "ann@example.test")).isFalse();
            assertThat(claim(context, older, "ann@example.test")).isTrue();
        });
    }

    @Test
    @DisplayName("risk 166 a transaction that claims many emails holds at most one Registry connection")
    void holdsAtMostOneRegistryConnection_risk_166() {
        web().run(context -> {
            var transaction = new TransactionTemplate(context.getBean(PlatformTransactionManager.class));
            var pool = context.getBean("registryDataSource", HikariDataSource.class)
                    .getHikariPoolMXBean();
            context.getBean(TenantContext.class)
                    .runIn(
                            older,
                            () -> transaction.executeWithoutResult(status -> {
                                for (int i = 0; i < 8; i++) {
                                    assertThat(claim(context, "user" + i + "@example.test"))
                                            .isTrue();
                                    assertThat(pool.getActiveConnections()).isLessThanOrEqualTo(1);
                                }
                            }));
            assertThat(pool.getActiveConnections()).isZero();
        });
    }

    @Test
    @DisplayName(
            "AC-005.18 a start claims every Account email, Suspended Workspaces and Deactivated Accounts included; "
                    + "a second start adds only what is missing")
    void claimsEveryAccountAtEachStart_AC_005_18() throws Exception {
        databases.setStatus(older, WorkspaceStatus.SUSPENDED);
        web().run(context -> {
            account(context, older, "old@example.test", "ACTIVE");
            account(context, older, "gone@example.test", "DEACTIVATED");
            account(context, newer, "new@example.test", "ACTIVE");
        });
        assertThat(databases.claimedEmails()).isEmpty();
        var expected = Map.of("old@example.test", older, "gone@example.test", older, "new@example.test", newer);

        web().run(context -> assertThat(databases.claimedEmails()).isEqualTo(expected));
        web().run(context -> {
            assertThat(databases.claimedEmails()).isEqualTo(expected);
            account(context, newer, "late@example.test", "ACTIVE");
        });
        web().run(context -> assertThat(databases.claimedEmails())
                .hasSize(4)
                .containsAllEntriesOf(expected)
                .containsEntry("late@example.test", newer));
    }

    @Test
    @DisplayName("AC-005.18 an Account with a blank email does not stop the claims of the others")
    void skipsABlankEmail_AC_005_18(CapturedOutput output) {
        UUID[] blank = new UUID[1];
        web().run(context -> {
            blank[0] = account(context, older, " ", "ACTIVE");
            account(context, older, "one@example.test", "ACTIVE");
            account(context, older, "two@example.test", "ACTIVE");
        });
        web().run(context ->
                assertThat(databases.claimedEmails()).containsOnlyKeys("one@example.test", "two@example.test"));
        assertThat(output.getAll()).contains("Account " + blank[0] + " in workspace " + older + " has a blank email");
    }

    @Test
    @DisplayName("AC-005.19 a shared email goes to the older Workspace; the log names ids, never the email")
    void givesASharedEmailToTheOlderWorkspace_AC_005_19(CapturedOutput output) {
        UUID[] refused = new UUID[1];
        web().run(context -> {
            account(context, older, "shared@example.test", "ACTIVE");
            refused[0] = account(context, newer, "shared@example.test", "ACTIVE");
        });

        web().run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(databases.claimedEmails()).containsExactly(Map.entry("shared@example.test", older));
        });
        assertThat(output.getAll())
                .contains("The email of account " + refused[0] + " in workspace " + newer)
                .doesNotContain("shared@example.test");
    }

    @Test
    @DisplayName("AC-005.19 an email the newer Workspace already claimed stays there")
    void neverMovesAClaim_AC_005_19() {
        web().run(context -> {
            assertThat(claim(context, newer, "shared@example.test")).isTrue();
            account(context, older, "shared@example.test", "ACTIVE");
        });
        web().run(context ->
                assertThat(databases.claimedEmails()).containsExactly(Map.entry("shared@example.test", newer)));
    }

    @Test
    @DisplayName(
            "AC-005.20 one unreadable Workspace is logged with its id; the others are claimed and the start goes on")
    void goesOnWhenOneWorkspaceCannotBeRead_AC_005_20(CapturedOutput output) throws Exception {
        web().run(context -> {
            account(context, older, "old@example.test", "ACTIVE");
            account(context, newer, "new@example.test", "ACTIVE");
        });
        String database = databases.databaseName(older);
        databases.setDbName(older, "missing_database");

        web().run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(databases.claimedEmails()).containsExactly(Map.entry("new@example.test", newer));
        });
        assertThat(output.getAll()).contains("Emails of workspace " + older + " not all claimed");

        databases.setDbName(older, database);
        web().run(context -> assertThat(databases.claimedEmails()).hasSize(2).containsEntry("old@example.test", older));
    }

    @Test
    @DisplayName("AC-005.20 edge 163 a claim that fails is logged with the Workspace id and never the email")
    void logsNoEmailWhenAClaimFails_AC_005_20_edge_163(CapturedOutput output) throws Exception {
        web().run(context -> {
            account(context, older, "rejected.person@example.test", "ACTIVE");
            account(context, newer, "new@example.test", "ACTIVE");
        });
        // PostgreSQL answers a broken CHECK with "Failing row contains (<email>, ...)".
        registrySql("ALTER TABLE workspace_email ADD CONSTRAINT reject_email "
                + "CHECK (email <> 'rejected.person@example.test')");

        web().run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(databases.claimedEmails()).containsExactly(Map.entry("new@example.test", newer));
        });
        assertThat(output.getAll())
                .contains("Emails of workspace " + older + " not all claimed")
                .doesNotContainIgnoringCase("rejected.person@example.test");
    }

    @Test
    @DisplayName("AC-005.18 every Account email is claimed before any lifecycle bean, so before requests, starts")
    void claimsEveryEmailBeforeRequests_AC_005_18() {
        web().run(context -> {
            account(context, older, "old@example.test", "ACTIVE");
            account(context, newer, "new@example.test", "ACTIVE");
        });
        var probe = new FirstLifecycle();

        web().withBean(FirstLifecycle.class, () -> probe).run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(probe.claimedAtStart).isEqualTo(Map.of("old@example.test", older, "new@example.test", newer));
        });
    }

    /** Plain JDBC: JdbcTemplate would log the statement, and the email in it, at DEBUG. */
    private void registrySql(String sql) throws SQLException {
        var variables = databases.routingVariables();
        try (var registry = DriverManager.getConnection(
                        variables.get("REGISTRY_DB_URL"),
                        variables.get("REGISTRY_DB_USER"),
                        variables.get("REGISTRY_DB_PASSWORD"));
                var statement = registry.createStatement()) {
            statement.execute(sql);
        }
    }

    /** Starts in the lowest phase, so before the web server does. */
    private class FirstLifecycle implements SmartLifecycle {
        Map<String, UUID> claimedAtStart;

        @Override
        public void start() {
            try {
                claimedAtStart = databases.claimedEmails();
            } catch (SQLException failure) {
                throw new IllegalStateException(failure);
            }
        }

        @Override
        public void stop() {}

        @Override
        public boolean isRunning() {
            return false;
        }

        @Override
        public int getPhase() {
            return Integer.MIN_VALUE;
        }
    }

    /** One start of the web process: the backfill runs before {@code run} calls back. */
    private ApplicationContextRunner web() {
        return RoutingRunner.configurationOnly(databases.routingVariables())
                .withUserConfiguration(Emails.class)
                .withConfiguration(AutoConfigurations.of(
                        DataSourceAutoConfiguration.class,
                        HibernateJpaAutoConfiguration.class,
                        TransactionAutoConfiguration.class,
                        JdbcTemplateAutoConfiguration.class));
    }

    private static boolean claim(ApplicationContext context, UUID workspace, String email) {
        return context.getBean(TenantContext.class).runIn(workspace, () -> claim(context, email));
    }

    private static boolean claim(ApplicationContext context, String email) {
        UUID bound = context.getBean(TenantContext.class).requireWorkspaceId();
        return context.getBean(WorkspaceEmailRegistry.class).claim(bound, email);
    }

    private static UUID account(ApplicationContext context, UUID workspace, String email, String status) {
        UUID id = UUID.randomUUID();
        context.getBean(TenantContext.class).runIn(workspace, () -> context.getBean(JdbcTemplate.class)
                .update(
                        "INSERT INTO app_user (id, email, status, created_at) VALUES (?, ?, ?, now())",
                        id,
                        email,
                        status));
        return id;
    }

    @TestConfiguration(proxyBeanMethods = false)
    @EntityScan(basePackageClasses = Account.class)
    @EnableJpaRepositories(basePackageClasses = AccountRepository.class)
    @Import({PlatformWorkspaceEmailRegistry.class, WorkspaceEmailBackfill.class})
    static class Emails {
        @Bean
        TenantScope tenantScope(TenantContext holder) {
            return new PlatformTenantScope(holder);
        }
    }
}
