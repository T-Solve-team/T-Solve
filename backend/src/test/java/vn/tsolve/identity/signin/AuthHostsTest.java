package vn.tsolve.identity.signin;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.mock.web.MockHttpServletRequest;

class AuthHostsTest {

    private final AuthHosts hosts = new AuthHosts(SignInTestFixtures.properties());

    static Stream<Arguments> serverNames() {
        return Stream.of(
                Arguments.of("Acme.Localhost", "acme.localhost", false),
                Arguments.of("Admin.Localhost:8443", "admin.localhost", true),
                Arguments.of("[::1]", "[::1]", false),
                Arguments.of("[::1]:8080", "[::1]:8080", false),
                Arguments.of(":8080", ":8080", false),
                Arguments.of("a:b:c", "a:b:c", false),
                Arguments.of(null, "", false));
    }

    @ParameterizedTest(name = "[{index}] {0} -> {1}")
    @MethodSource("serverNames")
    void normalizesHostAndDetectsAdminOrigin(String serverName, String expectedHost, boolean expectedAdmin) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setServerName(serverName);

        assertThat(hosts.hostOf(request)).isEqualTo(expectedHost);
        assertThat(hosts.isAdminHost(request)).isEqualTo(expectedAdmin);
    }
}
