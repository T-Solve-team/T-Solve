package vn.tsolve.platform.seed;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import vn.tsolve.TSolveApplication;
import vn.tsolve.support.PostgresTestBase;

/**
 * The {@code ops} profile started as the container starts it: the whole application in a JVM of its own, the main
 * resources only and environment variables only. {@code OpsRunnerIT} wires chosen classes into a context runner, so it
 * runs neither Boot's Liquibase auto-configuration nor the component-scanned security configurations (BUG_497, BUG_498).
 * A child JVM, because the runner ends its process.
 */
class OpsStartupIT {

    private static final String KEY = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=";

    @TempDir
    Path directory; // no .env here or above it

    @Test
    @DisplayName(
            "AC-013.1 AC-013.30 the ops process starts from the environment alone, creates a Workspace and records "
                    + "it in the Operator Audit")
    void opsProcessStartsCreatesAWorkspaceAndRecordsIt_AC_013_1_AC_013_30_BUG_497_BUG_498() throws Exception {
        String registryUrl = PostgresTestBase.emptyDatabase("opsstartup");
        // Test classes and resources hold overrides the image does not have.
        String classpath = Arrays.stream(System.getProperty("java.class.path").split(File.pathSeparator))
                .filter(entry -> !entry.endsWith("test-classes"))
                .collect(Collectors.joining(File.pathSeparator));
        Path arguments = directory.resolve("java.args"); // the classpath is too long for a Windows command line
        Files.writeString(arguments, "-cp \"" + classpath.replace("\\", "\\\\") + "\"");
        Path log = directory.resolve("ops.log");
        var process = new ProcessBuilder(
                        Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                        "@" + arguments,
                        TSolveApplication.class.getName(),
                        "create",
                        "--site",
                        "startup",
                        "--admin-email",
                        "admin@startup.test",
                        "--google-domain",
                        "startup.test",
                        "--company-name",
                        "Startup Ltd")
                .directory(directory.toFile())
                .redirectErrorStream(true)
                .redirectOutput(log.toFile());
        Map<String, String> environment = process.environment();
        environment.keySet().removeIf(name -> !List.of("PATH", "SYSTEMROOT", "TEMP", "TMP", "HOME")
                .contains(name.toUpperCase()));
        environment.putAll(variables(registryUrl));

        Process started = process.start();
        boolean ended = started.waitFor(3, TimeUnit.MINUTES);
        started.destroyForcibly();

        String output = Files.readString(log);
        assertThat(ended).as(output).isTrue();
        assertThat(started.exitValue()).as(output).isZero();
        assertThat(output).contains("Workspace created: http://startup.localhost");

        var registry = new JdbcTemplate(new DriverManagerDataSource(
                registryUrl, PostgresTestBase.REGISTRY_USER, PostgresTestBase.REGISTRY_PASSWORD));
        List<Map<String, Object>> entries =
                registry.queryForList("select actor, action, site_name, result, at from operator_audit_entry");
        assertThat(entries).as(output).hasSize(1);
        Map<String, Object> entry = entries.getFirst();
        assertThat(entry.get("actor")).isEqualTo("ops-script:startup-tester");
        assertThat(entry.get("action")).isEqualTo("create");
        assertThat(entry.get("site_name")).isEqualTo("startup");
        assertThat(entry.get("result")).isEqualTo("DONE");
        assertThat(entry.get("at")).isNotNull();
        assertThat(List.of("actor", "action", "site_name", "result"))
                .allSatisfy(column -> assertThat((String) entry.get(column)).doesNotContain("@"));
    }

    private static Map<String, String> variables(String registryUrl) {
        var server = PostgresTestBase.instance();
        String port = String.valueOf(server.getMappedPort(5432));
        return Map.ofEntries(
                Map.entry("SPRING_PROFILES_ACTIVE", "ops"),
                Map.entry("SERVER_PORT", "0"),
                Map.entry("DB_HOST", server.getHost()),
                Map.entry("DB_PORT", port),
                Map.entry("DB_NAME", PostgresTestBase.APP_DB),
                Map.entry("DB_USER", PostgresTestBase.APP_USER),
                Map.entry("DB_PASSWORD", PostgresTestBase.APP_PASSWORD),
                Map.entry("DB_MIGRATION_USER", PostgresTestBase.OWNER_USER),
                Map.entry("DB_MIGRATION_PASSWORD", PostgresTestBase.OWNER_PASSWORD),
                Map.entry("REGISTRY_DB_URL", registryUrl),
                Map.entry("TSOLVE_OPS_ACTOR", "startup-tester"),
                Map.entry("REGISTRY_DB_USER", PostgresTestBase.REGISTRY_USER),
                Map.entry("REGISTRY_DB_PASSWORD", PostgresTestBase.REGISTRY_PASSWORD),
                Map.entry("CATALOG_SECRET_KEY", KEY),
                Map.entry("WORKSPACE_SECRET_KEY", KEY),
                Map.entry("TENANT_DB_HOST", server.getHost()),
                Map.entry("TENANT_DB_PORT", port),
                Map.entry("TENANT_DB_NAME_PREFIX", "tsolve_startup_ws_"),
                Map.entry("JOBS_DB_URL", PostgresTestBase.url(PostgresTestBase.JOBS_DB)),
                Map.entry("JOBS_DB_USER", PostgresTestBase.JOBS_USER),
                Map.entry("JOBS_DB_PASSWORD", PostgresTestBase.JOBS_PASSWORD),
                // Nothing listens here: a create must not need Redis, Ollama or the Jira keys.
                Map.entry("REDIS_HOST", "127.0.0.1"),
                Map.entry("REDIS_PORT", "1"),
                Map.entry("REDIS_PASSWORD", "unused"),
                Map.entry("OLLAMA_BASE_URL", "http://127.0.0.1:9"),
                Map.entry("OLLAMA_CHAT_MODEL", "test-chat-model"),
                Map.entry("CORS_ALLOWED_ORIGINS", "https://client.example.test"),
                Map.entry("TSOLVE_JIRA_APP_ID", "test-jira-app"),
                Map.entry("FORGE_JWKS_URI", "https://jwks.example.test/keys"),
                Map.entry("TSOLVE_LOGIN_ORIGIN", "http://login.localhost"),
                Map.entry("TSOLVE_ADMIN_ORIGIN", "http://admin.localhost"),
                Map.entry("TSOLVE_SITE_ORIGIN_TEMPLATE", "http://{slug}.localhost"),
                Map.entry("PLATFORM_OPERATOR_EMAILS", "operator@example.test"),
                Map.entry("KEYCLOAK_WEB_CLIENT_SECRET", "test-keycloak-secret"),
                Map.entry("KEYCLOAK_CONSOLE_CLIENT_SECRET", "test-keycloak-console-secret"));
    }
}
