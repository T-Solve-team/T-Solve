package vn.tsolve.console;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.scheduling.annotation.ScheduledAnnotationBeanPostProcessor;
import vn.tsolve.TSolveApplication;
import vn.tsolve.identity.account.AccountFirstAdminCreator;
import vn.tsolve.identity.keycloak.KeycloakWorkspaceSignInProvisioner;
import vn.tsolve.identity.signin.port.WorkspaceSignInProvisioner;
import vn.tsolve.platform.seed.OpsRunner;
import vn.tsolve.platform.service.FirstAdminCreator;
import vn.tsolve.platform.service.InvitationJobQueue;
import vn.tsolve.platform.service.impl.JobRunrInvitationJobQueue;
import vn.tsolve.platform.service.impl.WorkspaceProvisioningService;
import vn.tsolve.support.GarageTestBase;
import vn.tsolve.support.PostgresTestBase;
import vn.tsolve.worker.dto.OutboundEmail;
import vn.tsolve.worker.service.EmailOutboxService;
import vn.tsolve.worker.service.WorkerTenantService;

/**
 * The whole application started with the {@code console} profile (KAN-600, platform Task 37), from the main
 * configuration and only the variables Compose gives: {@code classpath:/} leaves the test overrides of
 * {@code classpath:/config/} out. One context per profile, shared by the tests.
 */
class ConsoleStartupIT {

    private static final String KEY = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=";
    private static final List<String> WORKSPACE_JOBS = List.of(
            "SessionExpiryPublisher",
            "ConversationRetentionJob",
            "EmbeddingCatchUpJob",
            "SignupCodeCleanupJob",
            "WorkspaceGaugeCollector",
            "PreviewCleanupJob");

    private static String registryUrl;
    private static ConfigurableApplicationContext console;
    private static ConfigurableApplicationContext web;

    @AfterAll
    static void close() {
        if (console != null) console.close();
        if (web != null) web.close();
    }

    @Test
    @DisplayName("AC-013.15 AC-001.61 the console profile starts with the real creation ports")
    void consoleStartsWithTheRealCreationPorts_AC_013_15_AC_001_61() {
        var context = console();

        assertThat(context.getBeanNamesForType(WorkspaceProvisioningService.class))
                .hasSize(1);
        assertThat(context.getBean(InvitationJobQueue.class)).isInstanceOf(JobRunrInvitationJobQueue.class);
        assertThat(context.getBean(FirstAdminCreator.class)).isInstanceOf(AccountFirstAdminCreator.class);
        assertThat(context.getBean(WorkspaceSignInProvisioner.class))
                .isInstanceOf(KeycloakWorkspaceSignInProvisioner.class);
        assertThat(context.getBeanNamesForType(OpsRunner.class)).isEmpty();
    }

    @Test
    @DisplayName("AC-008.3 the Console queues email in the Jobs outbox and runs no worker")
    void consoleQueuesEmailInTheJobsOutbox_AC_008_3() throws ClassNotFoundException {
        var context = console();
        assertThat(context.getBeanNamesForType(EmailOutboxService.class))
                .as("EmailOutboxService beans in the Console")
                .hasSize(1);

        UUID id = context.getBean(EmailOutboxService.class)
                .queuePlatform(new OutboundEmail("contact@console-startup.test", "Suspended", "text", "<p>text</p>"));

        var jobs = new JdbcTemplate(new DriverManagerDataSource(
                PostgresTestBase.url(PostgresTestBase.JOBS_DB),
                PostgresTestBase.JOBS_USER,
                PostgresTestBase.JOBS_PASSWORD));
        // Removed again: the Jobs database is shared with the other ITs.
        assertThat(jobs.update("delete from email_outbox where email_outbox_id = ?", id))
                .isEqualTo(1);
        assertThat(context.getBeanNamesForType(Class.forName("vn.tsolve.worker.config.JobRunrRuntime")))
                .isEmpty();
        assertThat(context.getBeanNamesForType(WorkerTenantService.class)).isEmpty();
    }

    @Test
    @DisplayName("edge 3 the Console runs none of the six Workspace jobs")
    void consoleRunsNoneOfTheSixJobs_edge_3() {
        List<String> tasks = scheduledTasks(console());

        assertThat(tasks).anyMatch(task -> task.contains("ProvisioningTimeoutJob"));
        assertThat(WORKSPACE_JOBS.stream().filter(job -> tasks.stream().anyMatch(task -> task.contains(job))))
                .as("Workspace jobs scheduled in the Console")
                .isEmpty();
    }

    @Test
    @DisplayName("edge 4 the Workspace web process still runs the six jobs")
    void workspaceWebStillRunsTheSixJobs_edge_4() {
        if (web == null) web = start(null);
        List<String> tasks = scheduledTasks(web);

        assertThat(WORKSPACE_JOBS).allSatisfy(job -> assertThat(tasks).as(job).anyMatch(task -> task.contains(job)));
    }

    private static List<String> scheduledTasks(ConfigurableApplicationContext context) {
        return context.getBean(ScheduledAnnotationBeanPostProcessor.class).getScheduledTasks().stream()
                .map(task -> task.getTask().getRunnable().toString())
                .toList();
    }

    private static ConfigurableApplicationContext console() {
        if (console == null) console = start("console");
        return console;
    }

    private static ConfigurableApplicationContext start(String profile) {
        Map<String, String> variables = variables();
        if (profile != null) variables.put("spring.profiles.active", profile);
        return new SpringApplicationBuilder(TSolveApplication.class)
                .run(variables.entrySet().stream()
                        .map(variable -> "--" + variable.getKey() + "=" + variable.getValue())
                        .toArray(String[]::new));
    }

    private static Map<String, String> variables() {
        if (registryUrl == null) registryUrl = PostgresTestBase.emptyDatabase("consolestartup");
        var server = PostgresTestBase.instance();
        String port = String.valueOf(server.getMappedPort(5432));
        return new HashMap<>(Map.ofEntries(
                Map.entry("spring.config.location", "classpath:/"),
                Map.entry("SERVER_PORT", "0"),
                Map.entry("DB_HOST", server.getHost()),
                Map.entry("DB_PORT", port),
                Map.entry("DB_NAME", PostgresTestBase.APP_DB),
                Map.entry("DB_USER", PostgresTestBase.APP_USER),
                Map.entry("DB_PASSWORD", PostgresTestBase.APP_PASSWORD),
                Map.entry("DB_MIGRATION_USER", PostgresTestBase.OWNER_USER),
                Map.entry("DB_MIGRATION_PASSWORD", PostgresTestBase.OWNER_PASSWORD),
                Map.entry("REGISTRY_DB_URL", registryUrl),
                Map.entry("REGISTRY_DB_USER", PostgresTestBase.REGISTRY_USER),
                Map.entry("REGISTRY_DB_PASSWORD", PostgresTestBase.REGISTRY_PASSWORD),
                Map.entry("CATALOG_SECRET_KEY", KEY),
                Map.entry("WORKSPACE_SECRET_KEY", KEY),
                Map.entry("SIGNUP_TOKEN_SECRET", "test-only-signup-secret"),
                Map.entry("TENANT_DB_HOST", server.getHost()),
                Map.entry("TENANT_DB_PORT", port),
                Map.entry("TENANT_DB_POOL_MAX", "2"),
                Map.entry("JOBS_DB_URL", PostgresTestBase.url(PostgresTestBase.JOBS_DB)),
                Map.entry("JOBS_DB_USER", PostgresTestBase.JOBS_USER),
                Map.entry("JOBS_DB_PASSWORD", PostgresTestBase.JOBS_PASSWORD),
                Map.entry("FILE_STORAGE_ENDPOINT", GarageTestBase.endpoint()),
                Map.entry("FILE_STORAGE_ACCESS_KEY", GarageTestBase.accessKey()),
                Map.entry("FILE_STORAGE_SECRET_KEY", GarageTestBase.secretKey()),
                Map.entry("FILE_STORAGE_BUCKET", GarageTestBase.bucket()),
                Map.entry("FILE_STORAGE_PUBLIC_URL_PATTERN", "http://{site}.localhost"),
                // Nothing listens on these: a start must not need Redis, Ollama or Keycloak.
                Map.entry("REDIS_HOST", "127.0.0.1"),
                Map.entry("REDIS_PORT", "1"),
                Map.entry("REDIS_PASSWORD", "unused"),
                Map.entry("OLLAMA_BASE_URL", "http://127.0.0.1:9"),
                Map.entry("OLLAMA_CHAT_MODEL", "test-chat-model"),
                Map.entry("CORS_ALLOWED_ORIGINS", "https://client.example.test"),
                Map.entry("TSOLVE_JIRA_APP_ID", "test-jira-app"),
                Map.entry("FORGE_JWKS_URI", "https://jwks.example.test/keys"),
                Map.entry("TSOLVE_LOGIN_ORIGIN", "https://login.example.test"),
                Map.entry("TSOLVE_ADMIN_ORIGIN", "https://admin.example.test"),
                Map.entry("TSOLVE_SITE_ORIGIN_TEMPLATE", "https://{slug}.example.test"),
                Map.entry("PLATFORM_OPERATOR_EMAILS", "operator@example.test"),
                Map.entry("KEYCLOAK_WEB_CLIENT_SECRET", "test-keycloak-secret"),
                Map.entry("KEYCLOAK_CONSOLE_CLIENT_SECRET", "test-keycloak-console-secret"),
                Map.entry("KEYCLOAK_ADMIN_BASE_URL", "http://127.0.0.1:9"),
                Map.entry("KEYCLOAK_ADMIN_CLIENT_SECRET", "test-keycloak-admin-secret"),
                Map.entry("GOOGLE_CLIENT_ID", "test-google-client"),
                Map.entry("GOOGLE_CLIENT_SECRET", "test-google-secret")));
    }
}
