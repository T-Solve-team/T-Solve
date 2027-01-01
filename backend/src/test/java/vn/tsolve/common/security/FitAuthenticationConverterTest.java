package vn.tsolve.common.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.security.oauth2.jwt.Jwt;

class FitAuthenticationConverterTest {

    private static final String API_BASE_URL = "https://api.atlassian.com/ex/jira/cloud-1";
    private static final Map<String, Object> DEFAULT_APP = Map.of("apiBaseUrl", API_BASE_URL);

    private final FitAuthenticationConverter converter = new FitAuthenticationConverter();

    @Test
    void readsTheProjectOfAJiraProjectPageCall_AC_010_13() {
        var principal = principal(
                Map.of(
                        "cloudId",
                        "cloud-1",
                        "extension",
                        Map.of("type", "jira:projectPage", "project", Map.of("id", "10001", "key", "DP"))),
                DEFAULT_APP);

        assertThat(principal).isEqualTo(new JiraAppPrincipal("cloud-1", "account-1", API_BASE_URL, "DP"));
    }

    static Stream<Arguments> missingProjectOrApiBaseUrlClaims() {
        return Stream.of(
                Arguments.of(null, null, null),
                Arguments.of(Map.of("cloudId", "cloud-1"), Map.of("id", "app-1"), null),
                Arguments.of(
                        Map.of("cloudId", "cloud-1", "extension", Map.of("type", "jira:issuePanel")),
                        DEFAULT_APP,
                        API_BASE_URL),
                Arguments.of(
                        Map.of("cloudId", "cloud-1", "extension", Map.of("project", Map.of("id", "10001"))),
                        DEFAULT_APP,
                        API_BASE_URL),
                Arguments.of(
                        Map.of("cloudId", "cloud-1", "extension", Map.of("project", Map.of("key", " "))),
                        DEFAULT_APP,
                        API_BASE_URL));
    }

    @ParameterizedTest
    @MethodSource("missingProjectOrApiBaseUrlClaims")
    void hasNoProjectWhenTheModuleHasNone_AC_010_13(
            Map<String, Object> context, Map<String, Object> app, String expectedApiBaseUrl) {
        var principal = principal(context, app);

        assertThat(principal.projectKey()).isNull();
        assertThat(principal.apiBaseUrl()).isEqualTo(expectedApiBaseUrl);
    }

    static Stream<Arguments> appClaims() {
        return Stream.of(
                Arguments.of(
                        Map.of("appVersion", "3.1.0", "installationId", "ari:installation/1"),
                        "3.1.0",
                        "ari:installation/1"),
                Arguments.of(Map.of("appVersion", " ", "installationId", ""), null, null),
                Arguments.of(Map.of("appVersion", 3), null, null),
                Arguments.of(null, null, null));
    }

    @ParameterizedTest
    @MethodSource("appClaims")
    void readsTheVersionAndTheInstallationOfTheApp_AC_023_1(
            Map<String, Object> app, String version, String installation) {
        var principal = principal(Map.of("cloudId", "cloud-1"), app);

        assertThat(principal.appVersion()).isEqualTo(version);
        assertThat(principal.installationId()).isEqualTo(installation);
    }

    private JiraAppPrincipal principal(Map<String, Object> context, Map<String, Object> app) {
        Jwt.Builder builder = Jwt.withTokenValue("fit")
                .header("alg", "RS256")
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(60))
                .claim("principal", "account-1");
        if (app != null) {
            builder.claim("app", app);
        }
        if (context != null) {
            builder.claim("context", context);
        }
        return (JiraAppPrincipal) converter.convert(builder.build()).getPrincipal();
    }
}
