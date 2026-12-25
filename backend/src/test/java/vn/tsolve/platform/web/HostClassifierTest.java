package vn.tsolve.platform.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.params.provider.Arguments.arguments;

import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/** Task 10a (KAN-258): which kind of host a raw {@code Host} header names. */
class HostClassifierTest {

    private static final String TEMPLATE = "https://{slug}.tsolve.io.vn";
    private static final String STAGING_TEMPLATE = "https://{slug}.staging.tsolve.io.vn";
    private static final String LOCAL_TEMPLATE = "http://{slug}.localhost:5173";
    private static final String VARIABLE = "TSOLVE_SITE_ORIGIN_TEMPLATE";

    private static final HostKind NOT_A_SITE = new HostKind.NotASite();
    private static final HostKind LOGIN = new HostKind.Login();
    private static final HostKind API = new HostKind.Api();
    private static final HostKind ADMIN = new HostKind.Admin();
    private static final HostKind BASE_DOMAIN = new HostKind.BaseDomain();

    private static HostKind site(String label) {
        return new HostKind.Site(label);
    }

    static Stream<Arguments> classifiedHosts() {
        String longest = "a".repeat(63);
        Stream<Arguments> siteAndBadLabels = Stream.of(
                arguments(TEMPLATE, "ACME.tsolve.io.vn:443", site("acme")),
                arguments(TEMPLATE, "Acme.TSOLVE.IO.VN", site("acme")),
                arguments(TEMPLATE, "acme.tsolve.io.vn:8080", site("acme")),
                arguments(TEMPLATE, "xn--bcher-kva.tsolve.io.vn", site("xn--bcher-kva")),
                arguments(TEMPLATE, longest + ".tsolve.io.vn", site(longest)),
                arguments(TEMPLATE, "a".repeat(64) + ".tsolve.io.vn", NOT_A_SITE),
                arguments(TEMPLATE, "-acme.tsolve.io.vn", NOT_A_SITE),
                arguments(TEMPLATE, "acme-.tsolve.io.vn", NOT_A_SITE),
                arguments(TEMPLATE, "a_b.tsolve.io.vn", NOT_A_SITE),
                arguments(TEMPLATE, "ac%6De.tsolve.io.vn", NOT_A_SITE),
                arguments(TEMPLATE, ".tsolve.io.vn", NOT_A_SITE),
                arguments(TEMPLATE, "acme.tsolve.io.vn.", NOT_A_SITE));
        Stream<Arguments> noSite = Stream.of(
                        "tsolve.io.vn.",
                        "www.tsolve.io.vn",
                        "staging.tsolve.io.vn",
                        "WWW.tsolve.io.vn",
                        "a.b.tsolve.io.vn",
                        "acme.example.com",
                        "acmetsolve.io.vn",
                        "acme.tsolve.io.vn.evil.com",
                        "localhost:8080",
                        "[::1]:8080",
                        null,
                        "",
                        "   ")
                .map(host -> arguments(TEMPLATE, host, NOT_A_SITE));
        Stream<Arguments> reserved = Stream.of(
                arguments(TEMPLATE, "login.tsolve.io.vn", LOGIN),
                arguments(TEMPLATE, "LOGIN.TSolve.io.vn:443", LOGIN),
                arguments(TEMPLATE, "api.tsolve.io.vn", API),
                arguments(TEMPLATE, "Api.tsolve.io.vn:8080", API),
                arguments(TEMPLATE, "admin.tsolve.io.vn", ADMIN),
                arguments(TEMPLATE, "ADMIN.tsolve.io.vn:443", ADMIN));
        Stream<Arguments> baseDomain = Stream.of(
                arguments(TEMPLATE, "tsolve.io.vn", BASE_DOMAIN),
                arguments(TEMPLATE, "tsolve.io.vn:443", BASE_DOMAIN),
                arguments(TEMPLATE, "TSOLVE.IO.VN", BASE_DOMAIN),
                arguments(TEMPLATE, "Tsolve.Io.Vn:8080", BASE_DOMAIN),
                arguments(STAGING_TEMPLATE, "staging.tsolve.io.vn", BASE_DOMAIN),
                arguments(STAGING_TEMPLATE, "STAGING.tsolve.io.vn:443", BASE_DOMAIN),
                arguments(STAGING_TEMPLATE, "www.staging.tsolve.io.vn", NOT_A_SITE),
                arguments(STAGING_TEMPLATE, "staging.tsolve.io.vn.", NOT_A_SITE),
                arguments(STAGING_TEMPLATE, "tsolve.io.vn", NOT_A_SITE));
        Stream<Arguments> local = Stream.of(
                arguments(LOCAL_TEMPLATE, "localhost", BASE_DOMAIN),
                arguments(LOCAL_TEMPLATE, "localhost:5173", BASE_DOMAIN),
                arguments(LOCAL_TEMPLATE, "LOCALHOST:8080", BASE_DOMAIN),
                arguments(LOCAL_TEMPLATE, "acme.localhost", site("acme")),
                arguments(LOCAL_TEMPLATE, "acme.localhost:5173", site("acme")),
                arguments(LOCAL_TEMPLATE, "acme.localhost:80", site("acme")),
                arguments(LOCAL_TEMPLATE, "login.localhost:80", LOGIN),
                arguments(LOCAL_TEMPLATE, "127.0.0.1:8080", NOT_A_SITE),
                arguments(LOCAL_TEMPLATE, "[::1]:8080", NOT_A_SITE));
        return Stream.of(siteAndBadLabels, noSite, reserved, baseDomain, local).flatMap(stream -> stream);
    }

    @ParameterizedTest(name = "{0}: {1} is {2}")
    @MethodSource("classifiedHosts")
    @DisplayName("AC-002.3 AC-002.4 AC-002.6 AC-002.10 AC-002.17 AC-002.26 edge 19 edge 99 edge 101 classifies hosts "
            + "without case or port into site, reserved, base domain or not-a-site")
    void classifiesHosts_AC_002_3_AC_002_4_AC_002_6_AC_002_10_AC_002_17_AC_002_26_edge_101(
            String template, String host, HostKind expected) {
        assertThat(HostClassifier.fromTemplate(template).classify(host)).isEqualTo(expected);
    }

    static Stream<Arguments> validTemplates() {
        return Stream.of(
                arguments(TEMPLATE, "tsolve.io.vn", List.of()),
                arguments(
                        STAGING_TEMPLATE,
                        "staging.tsolve.io.vn",
                        List.of("staging.staging.tsolve.io.vn", "acme.tsolve.io.vn")),
                arguments(LOCAL_TEMPLATE, "localhost", List.of()),
                arguments("https://{slug}.TSolve.io.vn/", "tsolve.io.vn", List.of()));
    }

    @ParameterizedTest(name = "template {0} gives {1}")
    @MethodSource("validTemplates")
    @DisplayName("AC-002.2 edge 86 the base domain is the host part of TSOLVE_SITE_ORIGIN_TEMPLATE after {slug}.")
    void readsTheBaseDomainFromValidTemplates_AC_002_2(String template, String baseDomain, List<String> noSiteHosts) {
        HostClassifier classifier = HostClassifier.fromTemplate(template);

        assertThat(classifier.baseDomain()).isEqualTo(baseDomain);
        assertThat(noSiteHosts)
                .allSatisfy(host -> assertThat(classifier.classify(host)).isEqualTo(NOT_A_SITE));
    }

    static Stream<String> invalidTemplates() {
        return Stream.of(
                null,
                "",
                "   ",
                "https://tsolve.io.vn",
                "https://{slug}.",
                "https://{slug}.{slug}.tsolve.io.vn",
                "https://{slug}.tsolve .io.vn",
                "https://app-{slug}.tsolve.io.vn",
                "https://x.{slug}.tsolve.io.vn",
                "https://{slug}.tsolve.io.vn/%zz");
    }

    @ParameterizedTest(name = "refuses template [{0}]")
    @MethodSource("invalidTemplates")
    @DisplayName("AC-002.2 edge 86 refuses invalid TSOLVE_SITE_ORIGIN_TEMPLATE without echoing the value")
    void refusesInvalidTemplatesWithoutEchoingThem_AC_002_2(String template) {
        assertThatThrownBy(() -> HostClassifier.fromTemplate(template))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("TSOLVE_SITE_ORIGIN_TEMPLATE must be an origin URL whose first host label is {slug}")
                .hasMessageContaining(VARIABLE);
    }
}
