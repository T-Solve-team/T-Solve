package vn.tsolve.workspace.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

class JiraAppReleaseTest {

    @ParameterizedTest
    @CsvSource({
        "3, 2.31.0, true",
        "3, 2, true",
        "10, 9.0.0, true",
        "3, 3.0.0, false",
        "3, 4.1.0, false",
        "3, , false",
        "3, v2.1, false",
        "3, 2a.1, false",
        "3, 99999999999.1, false",
        ", 2.31.0, false"
    })
    void tellsWhenANewerMajorVersionWaits_AC_023_3(Integer latest, String installed, boolean expected) {
        assertThat(new JiraAppRelease(latest, null).isNewerThan(installed)).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({
        "https://developer.atlassian.com/console/install/x, https://developer.atlassian.com/console/install/x",
        "' https://a.test ', https://a.test",
        "http://a.test, ",
        "javascript:alert(1), ",
        "'  ', ",
        ", "
    })
    void givesOnlyAnHttpsInstallLink_AC_023_4(String configured, String expected) {
        assertThat(new JiraAppRelease(null, configured).installUrl()).isEqualTo(expected);
    }

    @Test
    void bindsTheEmptyDefaults_AC_023_3_AC_023_4() {
        var source = new MapConfigurationPropertySource(
                Map.of("tsolve.workspace.jira-app.latest-major", "", "tsolve.workspace.jira-app.install-url", ""));

        var release = new Binder(source)
                .bind("tsolve.workspace.jira-app", JiraAppRelease.class)
                .get();

        assertThat(release).isEqualTo(new JiraAppRelease(null, null));
    }
}
