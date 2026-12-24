package vn.tsolve.console;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.boot.test.context.assertj.AssertableApplicationContext;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.ClassPathResource;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.console.config.ConsoleCatalogConfig;
import vn.tsolve.console.config.ConsoleConfig;
import vn.tsolve.console.dto.AuditEntryResponse;
import vn.tsolve.console.mapper.OperatorAuditMapperImpl;
import vn.tsolve.console.service.OperatorAuditService;
import vn.tsolve.platform.registry.RegistryDataSourceConfig;
import vn.tsolve.platform.service.OperatorAuditTrail;
import vn.tsolve.support.PostgresTestBase;

/**
 * The Operator Audit on a real catalog database: the changelog applied the way the web process applies it, the
 * console beans wired as in the application. One database for the class; each test uses its own actor, because the
 * table is append-only.
 */
class OperatorAuditIT {

    private static final String KEY = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=";
    private static String registryUrl;

    @BeforeAll
    static void createCatalog() {
        registryUrl = PostgresTestBase.emptyDatabase("console_audit");
        // applies the catalog changelog before a test writes a Workspace row of its own
        withConsole(context -> {});
    }

    @Test
    void refusesUpdateDeleteAndTruncateOfAnEntry_AC_010_2_AC_010_11() {
        String actor = actor();
        withConsole(context -> {
            context.getBean(OperatorAuditTrail.class).record(actor, "suspend", "nosuch", "DONE");

            List<String> changes = List.of(
                    "UPDATE operator_audit_entry SET result = 'CHANGED' WHERE actor = '" + actor + "'",
                    "DELETE FROM operator_audit_entry WHERE actor = '" + actor + "'",
                    "TRUNCATE operator_audit_entry");
            for (String change : changes) {
                assertThatThrownBy(() -> execute(change))
                        .isInstanceOf(SQLException.class)
                        .hasMessageContaining("append-only");
            }
            assertThat(count(actor)).isEqualTo(1);
        });
    }

    @Test
    void recordsAScriptActionWithTheWorkspaceOfItsSite_AC_010_8_AC_010_11() {
        String actor = actor();
        String site = "s" + UUID.randomUUID().toString().substring(0, 8);
        UUID workspaceId = insertWorkspace(site, "Bluefin Ltd");
        withConsole(context -> {
            context.getBean(OperatorAuditTrail.class).record(actor, "suspend", site, "REFUSED: already suspended");

            var page = context.getBean(OperatorAuditService.class).list(null, actor, null, null, null, null, 0, 50);
            assertThat(page.getContent()).singleElement().satisfies(row -> {
                assertThat(row.actor()).isEqualTo(actor);
                assertThat(row.action()).isEqualTo("suspend");
                assertThat(row.result()).isEqualTo("REFUSED: already suspended");
                assertThat(row.targetType()).isEqualTo("WORKSPACE");
                assertThat(row.targetId()).isEqualTo(workspaceId);
                assertThat(row.companyName()).isEqualTo("Bluefin Ltd");
                assertThat(row.siteName()).isEqualTo(site);
                assertThat(row.at()).isNotNull();
            });
            assertThat(context.getBean(OperatorAuditService.class)
                            .list("suspend", null, workspaceId, null, null, null, 0, 50)
                            .getContent())
                    .extracting(AuditEntryResponse::actor)
                    .containsExactly(actor);
        });
    }

    @Test
    void storesNothingWhenTheEntryCannotBeWritten_AC_010_9() {
        String actor = actor();
        withConsole(context -> {
            assertThatThrownBy(() ->
                            context.getBean(OperatorAuditTrail.class).record(actor, "a".repeat(41), "nosuch", "DONE"))
                    .isInstanceOf(RuntimeException.class);
            assertThat(count(actor)).isZero();
        });
    }

    @Test
    void offersTheTrailInTheOpsProfileAndInTheWebProfile_AC_010_10() {
        withConsole(context -> assertThat(context).hasSingleBean(OperatorAuditTrail.class));
        runner().withInitializer(context -> context.getEnvironment().setActiveProfiles("ops"))
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(OperatorAuditTrail.class);
                });
    }

    @Test
    void listsNewestFirstInPagesOf50_AC_010_4() {
        String actor = actor();
        withConsole(context -> {
            var trail = context.getBean(OperatorAuditTrail.class);
            for (int i = 0; i < 52; i++) {
                trail.record(actor, "step-" + i, "nosuch", "DONE");
            }
            var service = context.getBean(OperatorAuditService.class);

            var first = service.list(null, actor, null, null, null, null, 0, 50);
            var second = service.list(null, actor, null, null, null, null, 1, 50);

            assertThat(first.getTotalElements()).isEqualTo(52);
            assertThat(first.getContent()).hasSize(50);
            assertThat(first.getContent().get(0).action()).isEqualTo("step-51");
            assertThat(second.getContent())
                    .extracting(AuditEntryResponse::action)
                    .containsExactly("step-1", "step-0");
        });
    }

    private static String actor() {
        return "ops-script:" + UUID.randomUUID();
    }

    private static void withConsole(Consumer<AssertableApplicationContext> body) {
        runner().run(context -> {
            assertThat(context).hasNotFailed();
            body.accept(context);
        });
    }

    private static ApplicationContextRunner runner() {
        Map<String, Object> variables = Map.of(
                "REGISTRY_DB_URL",
                registryUrl,
                "SIGNUP_TOKEN_SECRET",
                "test-only-secret",
                "REGISTRY_DB_USER",
                PostgresTestBase.REGISTRY_USER,
                "REGISTRY_DB_PASSWORD",
                PostgresTestBase.REGISTRY_PASSWORD,
                "CATALOG_SECRET_KEY",
                KEY);
        return new ApplicationContextRunner()
                .withInitializer(context -> {
                    var sources = context.getEnvironment().getPropertySources();
                    sources.remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
                    sources.remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
                    try {
                        for (var source : new YamlPropertySourceLoader()
                                .load("application.yml", new ClassPathResource("application.yml"))) {
                            sources.addLast(source);
                        }
                    } catch (IOException exception) {
                        throw new UncheckedIOException(exception);
                    }
                    sources.addFirst(new MapPropertySource("registryVariables", new LinkedHashMap<>(variables)));
                })
                .withUserConfiguration(
                        RegistryDataSourceConfig.class,
                        NoTenantContext.class,
                        ConsoleConfig.class,
                        ConsoleCatalogConfig.class,
                        OperatorAuditMapperImpl.class);
    }

    /** Not annotated: a component scan in another test must not pick this class up; the runner registers it. */
    static class NoTenantContext {
        @Bean
        TenantContext tenantContext() {
            // the catalog reads by site name bind no Workspace
            return mock(TenantContext.class);
        }
    }

    private static UUID insertWorkspace(String site, String companyName) {
        try (Connection connection = connection();
                PreparedStatement insert = connection.prepareStatement(
                        "INSERT INTO tenant_workspace (site_name, company_name, status, db_name, db_user, db_password, "
                                + "schema_version, google_domain) VALUES (?, ?, 'ACTIVE', ?, 'u', 'p', 'v', ?) "
                                + "RETURNING workspace_id")) {
            insert.setString(1, site);
            insert.setString(2, companyName);
            insert.setString(3, "db_" + site);
            insert.setString(4, site + ".example");
            try (ResultSet row = insert.executeQuery()) {
                row.next();
                return row.getObject(1, UUID.class);
            }
        } catch (SQLException exception) {
            throw new IllegalStateException(exception);
        }
    }

    private static void execute(String sql) throws SQLException {
        try (Connection connection = connection();
                Statement statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }

    private static long count(String actor) {
        try (Connection connection = connection();
                PreparedStatement query =
                        connection.prepareStatement("SELECT count(*) FROM operator_audit_entry WHERE actor = ?")) {
            query.setString(1, actor);
            try (ResultSet row = query.executeQuery()) {
                row.next();
                return row.getLong(1);
            }
        } catch (SQLException exception) {
            throw new IllegalStateException(exception);
        }
    }

    private static Connection connection() throws SQLException {
        return DriverManager.getConnection(
                registryUrl, PostgresTestBase.REGISTRY_USER, PostgresTestBase.REGISTRY_PASSWORD);
    }
}
