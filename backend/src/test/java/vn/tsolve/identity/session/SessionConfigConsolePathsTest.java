package vn.tsolve.identity.session;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.params.provider.Arguments.arguments;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;
import java.net.URI;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.core.type.classreading.CachingMetadataReaderFactory;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import vn.tsolve.identity.signin.AuthHosts;
import vn.tsolve.identity.signin.IdentityClock;
import vn.tsolve.identity.signin.SignInProperties;
import vn.tsolve.identity.signin.port.WorkspaceLookup;
import vn.tsolve.identity.signin.port.WorkspaceRef;

class SessionConfigConsolePathsTest {

    private static final String WORKSPACE_ROUTES = "/api/v1/console/workspaces/";
    private static final String WORKSPACE_ID = "6f9b2c1a-0000-4000-8000-000000000002";
    private static final String ADMIN_HOST = "admin.example.test";
    private static final String OPERATOR = "ops@example.test";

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
        assertGate(method, path, host, email, status);
    }

    @ParameterizedTest
    @ValueSource(strings = {"suspend", "reactivate", "invitation"})
    void operatorReachesTheWorkspaceActions_AC_008_1_AC_008_2_AC_009_2_BUG_539(String action) throws Exception {
        assertGate("POST", WORKSPACE_ROUTES + WORKSPACE_ID + "/" + action, ADMIN_HOST, OPERATOR, 200);
    }

    static Stream<Arguments> refusedWorkspaceActions() {
        Stream<Arguments> perAction = Stream.of("suspend", "reactivate", "invitation")
                .flatMap(action -> {
                    String path = WORKSPACE_ROUTES + WORKSPACE_ID + "/" + action;
                    return Stream.of(
                            arguments("GET", path, ADMIN_HOST, OPERATOR, 403),
                            arguments("DELETE", path, ADMIN_HOST, OPERATOR, 403),
                            arguments("POST", WORKSPACE_ROUTES + "/" + action, ADMIN_HOST, OPERATOR, 403),
                            arguments("POST", path + "/", ADMIN_HOST, OPERATOR, 403),
                            arguments("POST", path + "/again", ADMIN_HOST, OPERATOR, 403),
                            arguments("POST", path, ADMIN_HOST, "former@example.test", 401),
                            arguments("POST", path, "acme.example.test", OPERATOR, 401));
                });
        return Stream.concat(
                perAction,
                Stream.of(arguments("POST", WORKSPACE_ROUTES + WORKSPACE_ID + "/delete", ADMIN_HOST, OPERATOR, 403)));
    }

    @ParameterizedTest
    @MethodSource("refusedWorkspaceActions")
    void workspaceActionsRefuseEverythingElse_AC_011_1_edge_1_BUG_539(
            String method, String path, String host, String email, int status) throws Exception {
        assertGate(method, path, host, email, status);
    }

    @Test
    void everyConsoleEndpointIsOnTheConsoleList_edge_2_BUG_539() throws Exception {
        ConsolePaths paths = new SessionConfig().consolePaths();
        var found = new ArrayList<String>();
        var missing = new ArrayList<String>();
        var readers = new CachingMetadataReaderFactory();
        // Read from the class files: a component scan would drop the conditional and profile-bound nested classes.
        for (var resource : new PathMatchingResourcePatternResolver()
                .getResources("classpath*:vn/tsolve/console/controller/**/*.class")) {
            Class<?> type = Class.forName(
                    readers.getMetadataReader(resource).getClassMetadata().getClassName());
            if (!AnnotatedElementUtils.hasAnnotation(type, RestController.class)) continue;
            var root = AnnotatedElementUtils.findMergedAnnotation(type, RequestMapping.class);
            String prefix = root == null || root.path().length == 0 ? "" : root.path()[0];
            for (var method : type.getDeclaredMethods()) {
                var mapping = AnnotatedElementUtils.findMergedAnnotation(method, RequestMapping.class);
                if (mapping == null) continue;
                for (String path : mapping.path().length == 0 ? new String[] {""} : mapping.path()) {
                    String route = prefix + path;
                    if (!route.startsWith("/api/v1/console/")) continue;
                    for (var verb : mapping.method()) {
                        found.add(verb + " " + route);
                        if (!paths.allows(verb.name(), route.replaceAll("\\{[^/]+}", WORKSPACE_ID))) {
                            missing.add(verb + " " + route);
                        }
                    }
                }
            }
        }

        assertThat(found)
                .as("the scan sees the outer and the nested controllers")
                .contains("GET /api/v1/console/workspaces", "POST /api/v1/console/workspaces/{workspaceId}/suspend");
        assertThat(missing)
                .as("Console endpoints missing from SessionConfig.consolePaths()")
                .isEmpty();
    }

    private static void assertGate(String method, String path, String host, String email, int status) throws Exception {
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
