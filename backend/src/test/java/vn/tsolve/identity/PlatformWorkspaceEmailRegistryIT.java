package vn.tsolve.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zaxxer.hikari.HikariDataSource;
import java.sql.Connection;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.context.assertj.AssertableApplicationContext;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import vn.tsolve.common.audit.AuditAction;
import vn.tsolve.common.audit.AuditService;
import vn.tsolve.common.exception.FieldMessageCodeException;
import vn.tsolve.common.tenant.RoutingRunner;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.common.tenant.TwoWorkspaceDatabases;
import vn.tsolve.identity.dto.JiraMappingResponse;
import vn.tsolve.identity.dto.JiraUserSnapshot;
import vn.tsolve.identity.dto.JiraUserSnapshot.SkipReason;
import vn.tsolve.identity.dto.JiraUserSnapshot.SkippedUser;
import vn.tsolve.identity.dto.JiraUserSnapshot.User;
import vn.tsolve.identity.jiralink.JiraAccountLinkRepository;
import vn.tsolve.identity.repository.AccountHandoverRepository;
import vn.tsolve.identity.repository.JiraMappingRepository;
import vn.tsolve.identity.repository.JiraUserSyncRepository;
import vn.tsolve.identity.repository.UserCreationRepository;
import vn.tsolve.identity.repository.UserListRepository;
import vn.tsolve.identity.repository.UserRoleUpdateRepository;
import vn.tsolve.identity.service.JiraSyncAuditLog;
import vn.tsolve.identity.service.JiraUserReconciler;
import vn.tsolve.identity.service.ProjectHandoverService;
import vn.tsolve.identity.service.UserCreationService;
import vn.tsolve.identity.service.WorkspaceEmailRegistry;
import vn.tsolve.identity.service.impl.JiraUserReconcilerImpl;
import vn.tsolve.identity.service.impl.UserCreationServiceImpl;
import vn.tsolve.identity.signin.IdentityClock;
import vn.tsolve.identity.signin.port.PlatformTenantScope;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.identity.signin.port.WorkspaceLookup;
import vn.tsolve.identity.signin.port.WorkspaceRef;
import vn.tsolve.platform.service.WorkspaceCatalog;
import vn.tsolve.support.PostgresTestBase;

/**
 * Add user and the Jira sync against a real Registry and Workspace database, with the production routing and
 * transaction manager: what a failed save leaves behind, and how many Registry connections a sync run holds.
 */
class PlatformWorkspaceEmailRegistryIT {

    private static final String DOMAIN = "example.test";

    private static TwoWorkspaceDatabases databases;

    private final ObjectMapper mapper = new ObjectMapper();

    @BeforeAll
    static void createDatabases() throws Exception {
        databases = TwoWorkspaceDatabases.create("wsmail");
    }

    @BeforeEach
    void reset() {
        for (UUID id : List.of(databases.a(), databases.b())) {
            tenant(id).execute("TRUNCATE app_user, project, department CASCADE");
        }
        registryDb().update("DELETE FROM workspace_email");
    }

    @Test
    @DisplayName("AC-005.16 edge 164 Add user: the save fails after the claim, the claim stays, a second try succeeds")
    void keepsTheClaimWhenAddUserFails_AC_005_16_edge_164() {
        runner().run(context -> {
            String email = "retry@" + DOMAIN;
            context.getBean(FailingAudit.class).failNext = true;

            assertThatThrownBy(() -> addUser(context, databases.a(), email)).hasMessage("test audit failure");

            assertThat(accounts(databases.a())).isEmpty();
            assertThat(claims()).containsExactly(claim(email, databases.a()));
            assertRefused(context, databases.b(), email);

            addUser(context, databases.a(), email);

            assertThat(accounts(databases.a())).containsExactly(email);
            assertThat(claims()).containsExactly(claim(email, databases.a()));
        });
    }

    @Test
    @DisplayName(
            "AC-013.5 edge 164 Jira sync: the run rolls back after the claim, the claim stays, the next run creates"
                    + " the Account")
    void keepsTheClaimWhenTheSyncRollsBack_AC_013_5_edge_164() {
        runner().run(context -> {
            String email = "rolled-back@" + DOMAIN;
            context.getBean(FailingSyncAudit.class).failNext = true;

            assertThatThrownBy(() -> reconcile(context, "rolled-back")).hasMessage("test audit failure");

            assertThat(accounts(databases.a())).isEmpty();
            assertThat(claims()).containsExactly(claim(email, databases.a()));

            assertThat(reconcile(context, "rolled-back").created()).isEqualTo(1);
            assertThat(accounts(databases.a())).containsExactly(email);
            assertThat(claims()).containsExactly(claim(email, databases.a()));
        });
    }

    @Test
    @DisplayName("AC-013.5 edge 164 Jira sync: a discarded Account keeps its claim and the next run creates it")
    void keepsTheClaimOfADiscardedAccount_AC_013_5_edge_164() {
        runner().run(context -> {
            String email = "reject-me@" + DOMAIN;
            JdbcTemplate db = tenant(databases.a());
            db.execute("ALTER TABLE jira_account_links ADD CONSTRAINT reject_link "
                    + "CHECK (tracker_account_id NOT LIKE 'reject%')");
            try {
                assertThat(reconcile(context, "reject-me").skipped())
                        .containsExactly(new SkippedUser("reject-me", SkipReason.IDENTITY_CONFLICT));
                assertThat(accounts(databases.a())).isEmpty();
                assertThat(claims()).containsExactly(claim(email, databases.a()));
            } finally {
                db.execute("ALTER TABLE jira_account_links DROP CONSTRAINT reject_link");
            }

            assertThat(reconcile(context, "reject-me").created()).isEqualTo(1);
            assertThat(accounts(databases.a())).containsExactly(email);
            assertThat(claims()).containsExactly(claim(email, databases.a()));
        });
    }

    @Test
    @DisplayName("AC-013.5 edge 166 an open reconcile that claimed three emails holds at most one Registry connection")
    void holdsAtMostOneRegistryConnection_AC_013_5_edge_166() {
        runner().run(context -> {
            HikariDataSource pool = registryPool(context);
            WorkspaceCatalog catalog = context.getBean(WorkspaceCatalog.class);
            // Starts the pool, so that it can be measured.
            assertThat(catalog.findById(databases.a())).isPresent();
            FailingSyncAudit syncAudit = context.getBean(FailingSyncAudit.class);
            var seen = new ArrayList<Held>();
            syncAudit.duringRun = () -> {
                if (!seen.isEmpty()) {
                    return;
                }
                boolean inTransaction = TransactionSynchronizationManager.isActualTransactionActive();
                int rows = claims().size();
                int active = pool.getHikariPoolMXBean().getActiveConnections();
                var executor = Executors.newSingleThreadExecutor();
                boolean answered;
                try {
                    answered = executor.submit(
                                    () -> catalog.findById(databases.a()).isPresent())
                            .get(5, TimeUnit.SECONDS);
                } catch (Exception failure) {
                    answered = false;
                } finally {
                    executor.shutdownNow();
                }
                seen.add(new Held(inTransaction, rows, active, answered));
            };

            assertThat(reconcile(context, "one", "two", "three").created()).isEqualTo(3);

            assertThat(seen).hasSize(1);
            Held held = seen.getFirst();
            assertThat(held.inTransaction()).isTrue();
            assertThat(held.claimRows())
                    .as("claims recorded while the run is open")
                    .isEqualTo(3);
            assertThat(held.activeConnections())
                    .as("active Registry connections during the open reconcile")
                    .isLessThanOrEqualTo(1);
            assertThat(held.otherThreadAnswered()).isTrue();
            assertThat(pool.getHikariPoolMXBean().getActiveConnections()).isZero();

            syncAudit.duringRun = null;
            syncAudit.failNext = true;
            assertThatThrownBy(() -> reconcile(context, "one", "two", "three", "four"))
                    .hasMessage("test audit failure");
            assertThat(pool.getHikariPoolMXBean().getActiveConnections()).isZero();
        });
    }

    @Test
    @DisplayName("AC-013.5 edge 166 a reconcile completes with one free Registry connection")
    void completesWithOneFreeRegistryConnection_AC_013_5_edge_166() {
        runner().run(context -> {
            HikariDataSource pool = registryPool(context);
            var taken = new ArrayList<Connection>();
            try {
                for (int i = 0; i < pool.getMaximumPoolSize() - 1; i++) {
                    taken.add(pool.getConnection());
                }
                pool.getHikariConfigMXBean().setConnectionTimeout(2000);

                assertThat(reconcile(context, "one", "two", "three").created()).isEqualTo(3);
                assertThat(claims()).hasSize(3);
            } finally {
                for (Connection connection : taken) {
                    connection.close();
                }
            }
        });
    }

    private record Held(boolean inTransaction, int claimRows, int activeConnections, boolean otherThreadAnswered) {}

    private static ApplicationContextRunner runner() {
        return RoutingRunner.routing(databases.routingVariables()).withUserConfiguration(Services.class);
    }

    private static HikariDataSource registryPool(AssertableApplicationContext context) {
        return context.getBean("registryDataSource", HikariDataSource.class);
    }

    private void addUser(AssertableApplicationContext context, UUID workspace, String email) {
        assertThat(context).hasNotFailed();
        var creation = context.getBean(UserCreationService.class);
        var body = mapper.valueToTree(Map.of("email", email, "roles", List.of()));
        context.getBean(TenantScope.class).runIn(workspace, () -> creation.create(body));
    }

    private void assertRefused(AssertableApplicationContext context, UUID workspace, String email) {
        assertThatThrownBy(() -> addUser(context, workspace, email))
                .isInstanceOfSatisfying(FieldMessageCodeException.class, e -> {
                    assertThat(e.getCode()).isEqualTo("MSG155");
                    assertThat(e.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(e.getField()).isEqualTo("email");
                });
    }

    /** One sync run in Workspace A over these Jira users. */
    private static JiraUserReconciler.Result reconcile(AssertableApplicationContext context, String... names) {
        assertThat(context).hasNotFailed();
        var users = Stream.of(names)
                .map(name -> new User(name, name, name + "@" + DOMAIN))
                .toList();
        var snapshot = new JiraUserSnapshot(
                new JiraMappingResponse(List.of(), List.of(), List.of()),
                List.of(),
                users,
                List.of(),
                Map.of(),
                Map.of());
        var reconciler = context.getBean(JiraUserReconciler.class);
        return context.getBean(TenantScope.class).runIn(databases.a(), () -> reconciler.reconcile(snapshot));
    }

    /** A Workspace database as its owner: no routing and no row policy. */
    private static JdbcTemplate tenant(UUID workspace) {
        return new JdbcTemplate(new DriverManagerDataSource(
                PostgresTestBase.url(databases.databaseName(workspace)),
                PostgresTestBase.APP_USER,
                PostgresTestBase.APP_PASSWORD));
    }

    /** The Registry over its own connections, apart from the pool under test. */
    private static JdbcTemplate registryDb() {
        var variables = databases.routingVariables();
        return new JdbcTemplate(new DriverManagerDataSource(
                variables.get("REGISTRY_DB_URL"),
                variables.get("REGISTRY_DB_USER"),
                variables.get("REGISTRY_DB_PASSWORD")));
    }

    private static List<String> claims() {
        return registryDb()
                .query(
                        "SELECT email, workspace_id FROM workspace_email ORDER BY email",
                        (row, index) -> claim(row.getString(1), row.getObject(2, UUID.class)));
    }

    private static String claim(String email, UUID workspace) {
        return email + " " + workspace;
    }

    private static List<String> accounts(UUID workspace) {
        return tenant(workspace).queryForList("SELECT email FROM app_user ORDER BY email", String.class);
    }

    static class FailingAudit implements AuditService {
        boolean failNext;

        @Override
        public void record(AuditAction action, String targetType, UUID targetId) {
            record(action, targetType, targetId, Map.of());
        }

        @Override
        public void record(AuditAction action, String targetType, UUID targetId, Map<String, Object> details) {
            if (failNext) {
                failNext = false;
                throw new IllegalStateException("test audit failure");
            }
        }

        @Override
        public void recordFor(
                UUID actorId,
                String actorEmail,
                AuditAction action,
                String targetType,
                UUID targetId,
                Map<String, Object> details) {
            record(action, targetType, targetId, details);
        }
    }

    static class FailingSyncAudit implements JiraSyncAuditLog {
        boolean failNext;
        Runnable duringRun;

        @Override
        public void recordRoleChange(UUID accountId, Map<String, Object> details) {
            if (duringRun != null) {
                duringRun.run();
            }
            if (failNext) {
                failNext = false;
                throw new IllegalStateException("test audit failure");
            }
        }

        @Override
        public void recordMappingChange(Map<String, Object> details) {
            throw new AssertionError("Reconciliation does not change the mapping");
        }
    }

    /** The two services that claim, their repositories, and the registry that the application would wire. */
    @TestConfiguration(proxyBeanMethods = false)
    @Import({
        UserCreationServiceImpl.class,
        JiraUserReconcilerImpl.class,
        UserCreationRepository.class,
        UserListRepository.class,
        JiraUserSyncRepository.class,
        UserRoleUpdateRepository.class,
        AccountHandoverRepository.class,
        JiraMappingRepository.class,
        JiraAccountLinkRepository.class
    })
    @ComponentScan(
            basePackages = "vn.tsolve.identity.service.impl",
            useDefaultFilters = false,
            includeFilters =
                    @ComponentScan.Filter(type = FilterType.ASSIGNABLE_TYPE, value = WorkspaceEmailRegistry.class))
    static class Services {

        @Bean
        TenantScope tenantScope(TenantContext context) {
            return new PlatformTenantScope(context);
        }

        @Bean
        WorkspaceLookup workspaceLookup() {
            return new WorkspaceLookup() {
                @Override
                public Optional<WorkspaceRef> findBySiteHost(String host) {
                    return Optional.empty();
                }

                @Override
                public Optional<WorkspaceRef> findById(UUID id) {
                    return Optional.of(new WorkspaceRef(id, "site", DOMAIN, WorkspaceRef.Status.ACTIVE, "slug", null));
                }
            };
        }

        @Bean
        IdentityClock identityClock() {
            return new IdentityClock(Clock.systemUTC());
        }

        @Bean
        ProjectHandoverService projectHandovers() {
            return mock(ProjectHandoverService.class);
        }

        @Bean
        FailingAudit auditService() {
            return new FailingAudit();
        }

        @Bean
        FailingSyncAudit jiraSyncAuditLog() {
            return new FailingSyncAudit();
        }
    }
}
