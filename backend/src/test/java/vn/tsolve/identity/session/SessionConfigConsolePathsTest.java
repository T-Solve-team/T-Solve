package vn.tsolve.identity.session;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;
import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import vn.tsolve.identity.signin.AuthHosts;
import vn.tsolve.identity.signin.IdentityClock;
import vn.tsolve.identity.signin.SignInProperties;
import vn.tsolve.identity.signin.port.WorkspaceLookup;
import vn.tsolve.identity.signin.port.WorkspaceRef;

class SessionConfigConsolePathsTest {

    // Approving a Sign-up is the creation route. The real Console session gate, on it and on the Workspace list.
    @ParameterizedTest
    @CsvSource({
        "GET, /api/v1/console/workspaces, admin.example.test, ops@example.test, 200",
        "GET, /api/v1/console/workspaces, admin.example.test, former@example.test, 401",
        "GET, /api/v1/console/workspaces, acme.example.test, ops@example.test, 401",
        "POST, /api/v1/console/workspaces, admin.example.test, ops@example.test, 403",
        "POST, /api/v1/console/signups/6f9b2c1a-0000-4000-8000-000000000001/approve, admin.example.test, ops@example.test, 200",
        "POST, /api/v1/console/signups/6f9b2c1a-0000-4000-8000-000000000001/approve, admin.example.test, former@example.test, 401",
        "POST, /api/v1/console/signups/6f9b2c1a-0000-4000-8000-000000000001/approve, acme.example.test, ops@example.test, 401",
        "GET, /api/v1/console/signups/6f9b2c1a-0000-4000-8000-000000000001/approve, admin.example.test, ops@example.test, 403"
    })
    void onlyConsoleCanCreateOverHttp_AC_013_20(String method, String path, String host, String email, int status)
            throws Exception {
        var config = new SessionConfig();
        var properties = mock(SignInProperties.class);
        when(properties.adminOrigin()).thenReturn(URI.create("https://admin.example.test"));
        var workspaces = mock(WorkspaceLookup.class);
        when(workspaces.findBySiteHost("acme.example.test")).thenReturn(Optional.of(mock(WorkspaceRef.class)));
        var store = mock(WebSessionStore.class);
        var cookies = new SessionCookie();
        String cookie = cookies.newValue();
        when(store.find(cookie))
                .thenReturn(Optional.of(new WebSession(
                        WebSession.Kind.OPERATOR,
                        null,
                        null,
                        email,
                        "admin.example.test",
                        null,
                        Instant.EPOCH,
                        Instant.EPOCH)));
        var clock = mock(IdentityClock.class);
        when(clock.now()).thenReturn(Instant.EPOCH);
        var filter = config.webSessionFilter(
                store,
                cookies,
                new AuthHosts(properties),
                workspaces,
                null,
                null,
                null,
                clock,
                null,
                new ObjectMapper(),
                new OperatorAllowList("ops@example.test"),
                config.consolePaths());
        var request = new MockHttpServletRequest(method, path);
        request.setServerName(host);
        request.setCookies(new Cookie(SessionCookie.NAME, cookie));
        var response = new MockHttpServletResponse();
        var chain = new MockFilterChain();
        try {
            filter.doFilter(request, response, chain);
            assertThat(response.getStatus()).isEqualTo(status);
            if (status == 200) {
                assertThat(chain.getRequest()).isSameAs(request);
                assertThat(SecurityContextHolder.getContext()
                                .getAuthentication()
                                .getPrincipal())
                        .isEqualTo(new OperatorPrincipal(email));
            } else {
                assertThat(chain.getRequest()).isNull();
            }
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    @Test
    void letsAnOperatorSessionReadTheWorkspaceLoad_AC_011_1() {
        ConsolePaths paths = new SessionConfig().consolePaths();

        assertThat(paths.allows("GET", "/api/v1/console/workspaces")).isTrue();
        assertThat(paths.allows("POST", "/api/v1/console/workspaces")).isFalse();
    }

    @Test
    void letsAnOperatorSessionActOnOneWorkspace_BUG_539_AC_008_1_AC_008_2_AC_009_2() {
        ConsolePaths paths = new SessionConfig().consolePaths();
        String workspace = "/api/v1/console/workspaces/9e7d6c5b-4a3f-4e2d-8c1b-0a9f8e7d6c5b";

        for (String action : List.of("suspend", "reactivate", "invitation")) {
            assertThat(paths.allows("POST", workspace + "/" + action))
                    .as(action)
                    .isTrue();
            assertThat(paths.allows("GET", workspace + "/" + action)).as(action).isFalse();
            assertThat(paths.allows("POST", "/api/v1/console/workspaces//" + action))
                    .as(action)
                    .isFalse();
        }
        assertThat(paths.allows("POST", workspace)).isFalse();
        assertThat(paths.allows("POST", workspace + "/delete")).isFalse();
    }

    @Test
    void allowsOnlyTheListedSignupMethodsAndWholeSegments_AC_011_1() {
        var paths = new SessionConfig().consolePaths();
        String base = "/api/v1/console/signups";
        assertThat(paths.allows("GET", base)).isTrue();
        assertThat(paths.allows("POST", base)).isFalse();
        assertThat(paths.allows("POST", base + "/one/approve")).isTrue();
        assertThat(paths.allows("POST", base + "/two/reject")).isTrue();
        assertThat(paths.allows("GET", base + "/one/approve")).isFalse();
        assertThat(paths.allows("POST", base + "//reject")).isFalse();
        assertThat(paths.allows("POST", base + "/one/two/reject")).isFalse();
        assertThat(paths.allows("POST", base + "/one/approve/")).isFalse();
        assertThat(paths.allows("POST", base + "/one/approved")).isFalse();
    }

    @Test
    void letsAnOperatorSessionReadTheOverview_AC_011_1() {
        ConsolePaths paths = new SessionConfig().consolePaths();

        assertThat(paths.allows("GET", "/api/v1/console/overview")).isTrue();
        assertThat(paths.allows("POST", "/api/v1/console/overview")).isFalse();
    }
}
