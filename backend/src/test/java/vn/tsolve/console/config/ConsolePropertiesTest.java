package vn.tsolve.console.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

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
                null);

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
                null, 10, 5, 60, 5, 10, 30, 30, 30, 10, 0.05, 20, 24, 300, 100, 30, null, null, null, null, null);
        assertThat(unset.signupFreeEmailDomains()).isEmpty();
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
                null);
    }
}
