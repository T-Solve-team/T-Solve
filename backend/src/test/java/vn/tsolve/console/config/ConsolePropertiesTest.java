package vn.tsolve.console.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.ClassPathResource;

class ConsolePropertiesTest {

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"  "})
    void requiresTokenSecretToServeSignUp_AC_001_6(String secret) {
        var properties = new ConsoleProperties(
                List.of("gmail.com"),
                10,
                5,
                60,
                5,
                10,
                30,
                30,
                30,
                10,
                0.05,
                20,
                24,
                300,
                100,
                30,
                null,
                null,
                secret,
                null,
                null,
                3,
                15);

        assertThatThrownBy(() -> SignupCodeConfig.requireTokenSecret(properties))
                .hasMessageContaining("SIGNUP_TOKEN_SECRET");
    }

    @Test
    void opsProcessStartsWithoutTokenSecret_BUG_521() {
        new org.springframework.boot.test.context.runner.ApplicationContextRunner()
                .withUserConfiguration(ConsoleConfig.class)
                .withPropertyValues("tsolve.registry.url=jdbc:test", "tsolve.console.signup-token-secret= ")
                .run(context -> assertThat(context).hasNotFailed());
    }

    @Test
    void replacesTheSiteNameInTheGrafanaDashboardUrl_AC_007_9() {
        var properties = withGrafana("https://grafana.tsolve.io.vn/d/tenant-load?var-workspace={siteName}");

        assertThat(properties.hasGrafanaLink()).isTrue();
        assertThat(properties.grafanaDashboardFor("bluefin"))
                .contains("https://grafana.tsolve.io.vn/d/tenant-load?var-workspace=bluefin");
        assertThat(ConsoleConfig.warnWithoutGrafanaLink(properties)).isFalse();
        assertThat(properties.toString())
                .isEqualTo("ConsoleProperties[redacted]")
                .doesNotContain("grafana.tsolve.io.vn");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"  ", "https://grafana.tsolve.io.vn/d/tenant-load?var-workspace=${workspaceId}"})
    void showsNoLinkAndWarnsOnceWithoutTheSiteNameToken_AC_007_10(String url) {
        var properties = withGrafana(url);

        assertThat(properties.hasGrafanaLink()).isFalse();
        assertThat(properties.grafanaDashboardFor("bluefin")).isEmpty();
        assertThat(ConsoleConfig.warnWithoutGrafanaLink(properties)).isTrue();
    }

    @Test
    void checksTheLinkOnceAtStartUpAndGivesNoLinkWithoutASiteName_AC_007_10() {
        var properties = withGrafana("https://grafana.tsolve.io.vn/d/tenant-load?var-workspace={siteName}");

        new ConsoleConfig().grafanaLinkCheck(properties).afterSingletonsInstantiated();

        assertThat(properties.grafanaDashboardFor(" ")).isEmpty();
        assertThat(properties.grafanaDashboardFor(null)).isEmpty();
        var unset = new ConsoleProperties(
                null, 10, 5, 60, 5, 10, 30, 30, 30, 10, 0.05, 20, 24, 300, 100, 30, null, null, null, null, null, 3,
                15);
        assertThat(unset.signupFreeEmailDomains()).isEmpty();
    }

    @Test
    void pollSecondsComeFromTheEnvironment_AC_013_2() {
        withApplicationYaml("7").run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context.getBean(ConsoleProperties.class))
                    .extracting("progressPollSeconds")
                    .isEqualTo(7);
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1"})
    void pollSecondsBelowOneStopTheStart_edge_5(String seconds) {
        withApplicationYaml(seconds).run(context -> {
            assertThat(context).hasFailed();
            assertThat(context.getStartupFailure()).hasStackTraceContaining("CONSOLE_PROGRESS_POLL_SECONDS");
        });
    }

    @ParameterizedTest
    @CsvSource({",15", "7,7"})
    void logRetentionDaysComeFromTheEnvironment_AC_013_12(String variable, int days) {
        var variables = variable == null
                ? Map.<String, Object>of()
                : Map.<String, Object>of("CONSOLE_LOG_RETENTION_DAYS", variable);

        withApplicationYaml(variables).run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context.getBean(ConsoleProperties.class))
                    .extracting("logRetentionDays")
                    .isEqualTo(days);
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1"})
    void logRetentionBelowOneStopsTheStart_edge_2(String days) {
        withApplicationYaml(Map.of("CONSOLE_LOG_RETENTION_DAYS", days)).run(context -> {
            assertThat(context).hasFailed();
            assertThat(context.getStartupFailure()).hasStackTraceContaining("CONSOLE_LOG_RETENTION_DAYS");
        });
    }

    private static ApplicationContextRunner withApplicationYaml(String pollSeconds) {
        return withApplicationYaml(Map.of("CONSOLE_PROGRESS_POLL_SECONDS", (Object) pollSeconds));
    }

    /** The real application.yml, with no variable of this machine: only the ones given here. */
    private static ApplicationContextRunner withApplicationYaml(Map<String, Object> given) {
        var variables = new HashMap<String, Object>(given);
        variables.put("REGISTRY_DB_URL", "jdbc:test");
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
                    sources.addFirst(new MapPropertySource("variables", variables));
                })
                .withUserConfiguration(ConsoleConfig.class);
    }

    private static ConsoleProperties withGrafana(String url) {
        return new ConsoleProperties(
                List.of("gmail.com"),
                10,
                5,
                60,
                5,
                10,
                30,
                30,
                30,
                10,
                0.05,
                20,
                24,
                300,
                100,
                30,
                url,
                null,
                null,
                null,
                null,
                3,
                15);
    }
}
