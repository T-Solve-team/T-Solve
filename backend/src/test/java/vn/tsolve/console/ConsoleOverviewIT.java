package vn.tsolve.console;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.Map;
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
import vn.tsolve.console.config.ConsoleRestClients;
import vn.tsolve.console.dto.ConsoleOverview;
import vn.tsolve.console.mapper.OperatorAuditMapperImpl;
import vn.tsolve.console.service.ConsoleOverviewService;
import vn.tsolve.console.service.impl.ConsoleOverviewServiceImpl;
import vn.tsolve.console.service.impl.WorkspaceLoadServiceImpl;
import vn.tsolve.identity.service.WorkspaceAccountReader;
import vn.tsolve.platform.registry.RegistryDataSourceConfig;
import vn.tsolve.support.PostgresTestBase;

/** The overview counts on a real catalog database, with a Prometheus that nothing listens for (STORY-006). */
class ConsoleOverviewIT {

    private static final String KEY = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=";
    private static String registryUrl;

    @BeforeAll
    static void createCatalog() {
        registryUrl = PostgresTestBase.emptyDatabase("console_overview");
    }

    @Test
    void countsFromTheCatalogWhenPrometheusIsUnreachable_AC_006_1_AC_006_2_edge_1() {
        withConsole(context -> {
            var service = context.getBean(ConsoleOverviewService.class);

            assertThat(service.overview()).isEqualTo(new ConsoleOverview(0, 0, null, 0, 0, null, null, 3));

            insertWorkspace("alpha", "ACTIVE");
            insertWorkspace("bravo", "ACTIVE");
            insertWorkspace("charlie", "SUSPENDED");
            insertSignup("delta", "PENDING_APPROVAL");
            insertSignup("echo", "PENDING_APPROVAL");
            insertSignup("foxtrot", "PROVISIONING");
            insertSignup("golf", "APPROVED");
            insertSignup("hotel", "REJECTED");
            insertSignup("india", "REPLACED");

            assertThat(service.overview()).isEqualTo(new ConsoleOverview(2, 1, null, 2, 0, null, null, 3));
        });
    }

    @Test
    void countsStuckAndFailedSignups_BUG_597_AC_006_1() {
        // 20 minutes, so that a fixed 10 fails
        withConsole(Map.of("SIGNUP_PROVISIONING_TIMEOUT_MINUTES", "20"), context -> {
            insertSignup("stuck", "PROVISIONING", null, 25);
            insertSignup("failed", "PENDING_APPROVAL", "3", 1);
            insertSignup("lost", "PENDING_APPROVAL", "timeout", 25);
            insertSignup("busy", "PROVISIONING", "3", 15);
            insertSignup("fresh", "PENDING_APPROVAL");
            insertSignup("rejected", "REJECTED", "3", 25);
            insertSignup("approved", "APPROVED", "3", 25);
            insertSignup("replaced", "REPLACED", "3", 25);

            JsonNode overview = overviewJson(context);

            assertThat(overview.has("signupsNeedAction"))
                    .as("signupsNeedAction is present")
                    .isTrue();
            assertThat(overview.path("signupsNeedAction").asLong()).isEqualTo(3);
            assertThat(overview.has("failing")).isTrue();
            assertThat(overview.path("failing").isNull()).isTrue();
        });
    }

    @Test
    void aFailedSignupIsAlsoStillWaiting_AC_006_1() {
        withConsole(context -> {
            insertSignup("failed", "PENDING_APPROVAL", "3", 1);
            insertSignup("stuck", "PROVISIONING", null, 25);
            insertSignup("fresh", "PENDING_APPROVAL");

            JsonNode overview = overviewJson(context);

            assertThat(overview.path("pendingSignups").asLong()).isEqualTo(2);
            assertThat(overview.has("signupsNeedAction"))
                    .as("signupsNeedAction is present")
                    .isTrue();
            assertThat(overview.path("signupsNeedAction").asLong()).isEqualTo(2);
        });
    }

    private static JsonNode overviewJson(AssertableApplicationContext context) {
        return new ObjectMapper()
                .findAndRegisterModules()
                .valueToTree(context.getBean(ConsoleOverviewService.class).overview());
    }

    private static void withConsole(Consumer<AssertableApplicationContext> body) {
        withConsole(Map.of(), body);
    }

    /** Starts from an empty catalog: the tests share one database, whose tables exist once the context has started. */
    private static void withConsole(Map<String, String> extra, Consumer<AssertableApplicationContext> body) {
        runner(extra).run(context -> {
            assertThat(context).hasNotFailed();
            insert("DELETE FROM workspace_signup");
            insert("DELETE FROM tenant_workspace");
            body.accept(context);
        });
    }

    private static ApplicationContextRunner runner(Map<String, String> extra) {
        Map<String, Object> variables = new LinkedHashMap<>(Map.of(
                "REGISTRY_DB_URL",
                registryUrl,
                "SIGNUP_TOKEN_SECRET",
                "test-only-secret",
                "REGISTRY_DB_USER",
                PostgresTestBase.REGISTRY_USER,
                "REGISTRY_DB_PASSWORD",
                PostgresTestBase.REGISTRY_PASSWORD,
                "CATALOG_SECRET_KEY",
                KEY,
                "CONSOLE_PROMETHEUS_URL",
                "http://127.0.0.1:1"));
        variables.putAll(extra);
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
                        Collaborators.class,
                        ConsoleConfig.class,
                        ConsoleCatalogConfig.class,
                        ConsoleRestClients.class,
                        OperatorAuditMapperImpl.class,
                        WorkspaceLoadServiceImpl.class,
                        ConsoleOverviewServiceImpl.class);
    }

    /** Not annotated: a component scan in another test must not pick this class up; the runner registers it. */
    static class Collaborators {
        @Bean
        TenantContext tenantContext() {
            // the catalog counts bind no Workspace
            return mock(TenantContext.class);
        }

        @Bean
        WorkspaceAccountReader workspaceAccountReader() {
            return mock(WorkspaceAccountReader.class);
        }

        @Bean
        Clock clock() {
            return Clock.systemUTC();
        }
    }

    private static void insertWorkspace(String site, String status) {
        insert(
                "INSERT INTO tenant_workspace (site_name, company_name, status, db_name, db_user, db_password, "
                        + "schema_version, google_domain) VALUES (?, ?, ?, ?, 'u', 'p', 'v', ?)",
                site,
                site + " Ltd",
                status,
                "db_" + site,
                site + ".example");
    }

    private static void insertSignup(String site, String status) {
        insert(
                "INSERT INTO workspace_signup (status, company_name, site_name, google_domain, email, mx_not_google, "
                        + "submitted_at) VALUES (?, ?, ?, ?, ?, false, now())",
                status,
                site + " Ltd",
                site,
                site + ".example",
                "admin@" + site + ".example");
    }

    /** A Sign-up that an Operator acted on: the failing step it still holds and how long ago. */
    private static void insertSignup(String site, String status, String failureStep, int actedMinutesAgo) {
        insertSignup(site, status);
        insert(
                "UPDATE workspace_signup SET failure_step=?, acted_by='operator@tsolve.io.vn', "
                        + "acted_at=now() - (? || ' minutes')::interval WHERE site_name=?",
                failureStep,
                String.valueOf(actedMinutesAgo),
                site);
    }

    private static void insert(String sql, String... values) {
        try (Connection connection = DriverManager.getConnection(
                        registryUrl, PostgresTestBase.REGISTRY_USER, PostgresTestBase.REGISTRY_PASSWORD);
                PreparedStatement statement = connection.prepareStatement(sql)) {
            for (int i = 0; i < values.length; i++) {
                statement.setString(i + 1, values[i]);
            }
            statement.executeUpdate();
        } catch (SQLException exception) {
            throw new IllegalStateException(exception);
        }
    }
}
