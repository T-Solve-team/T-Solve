package vn.tsolve.workspace.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.common.KeyValue;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.slf4j.LoggerFactory;
import org.springframework.http.server.observation.ServerRequestObservationContext;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import vn.tsolve.common.security.JiraAppPrincipal;
import vn.tsolve.common.tenant.TenantMetrics;
import vn.tsolve.common.tenant.TenantServerRequestObservationConvention;
import vn.tsolve.common.tenant.ThreadLocalTenantContext;
import vn.tsolve.identity.signin.port.PlatformTenantScope;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.jiraapp.service.JiraWorkspaceLookup;
import vn.tsolve.workspace.dto.JiraAppToken;
import vn.tsolve.workspace.exception.JiraAppSiteNotRegisteredException;
import vn.tsolve.workspace.exception.JiraAppTokenRejectedException;
import vn.tsolve.workspace.repository.JiraAppTokenStore;

class JiraAppTokenServiceImplTest {
    private static final UUID WORKSPACE = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final String CLOUD = "1324a887-45db-1bf4-1e99-ef0ff456d421";
    private static final String BASE = "https://api.atlassian.com/ex/jira/" + CLOUD;
    private static final Instant NOW = Instant.parse("2026-11-17T03:00:00Z");

    private final JiraWorkspaceLookup lookup = mock(JiraWorkspaceLookup.class);
    private final TenantScope scope = mock(TenantScope.class);
    private final JiraAppTokenStore store = mock(JiraAppTokenStore.class);
    private JiraAppTokenServiceImpl service;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        when(lookup.workspaceOf(CLOUD)).thenReturn(Optional.of(WORKSPACE));
        when(scope.runIn(any(), any())).thenAnswer(call -> ((Supplier<Object>) call.getArgument(1)).get());
        service =
                new JiraAppTokenServiceImpl(lookup, scope, store, new ObjectMapper(), Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private static JiraAppPrincipal caller(String cloudId, String apiBaseUrl) {
        return new JiraAppPrincipal(cloudId, null, apiBaseUrl);
    }

    private static String jwt(String payload) {
        Base64.Encoder url = Base64.getUrlEncoder().withoutPadding();
        return url.encodeToString("{\"alg\":\"RS256\"}".getBytes(StandardCharsets.UTF_8)) + "."
                + url.encodeToString(payload.getBytes(StandardCharsets.UTF_8)) + ".signature";
    }

    private static String token(long expSeconds) {
        return jwt("{\"exp\":" + expSeconds + ",\"sub\":\"app\"}");
    }

    @Test
    void holdsTheTokenForTheWorkspaceOfTheSiteUntilItsExp_AC_014_1() {
        long exp = NOW.getEpochSecond() + 3 * 3600;
        String token = token(exp);

        service.receive(caller(CLOUD, BASE), token);

        verify(scope).runIn(eq(WORKSPACE), any());
        verify(store).hold(WORKSPACE, new JiraAppToken(token, CLOUD, NOW, Instant.ofEpochSecond(exp)));
    }

    @Test
    void keepsTheVersionAndTheInstallationWithTheToken_AC_023_1_AC_023_12() {
        long exp = NOW.getEpochSecond() + 3600;
        String token = token(exp);

        service.receive(new JiraAppPrincipal(CLOUD, null, BASE, null, "3.1.0", "installation-1"), token);

        verify(store)
                .hold(
                        WORKSPACE,
                        new JiraAppToken(token, CLOUD, NOW, Instant.ofEpochSecond(exp), "3.1.0", "installation-1"));
    }

    @Test
    void readsCurrentTokenFromStore_AC_014_1() {
        JiraAppToken held = new JiraAppToken(token(NOW.getEpochSecond() + 3600), CLOUD, NOW, NOW.plusSeconds(3600));
        when(store.current(WORKSPACE)).thenReturn(Optional.of(held));

        assertThat(service.current(WORKSPACE)).contains(held);
    }

    @Test
    void refusesASiteWithoutAWorkspace_AC_014_2() {
        when(lookup.workspaceOf(CLOUD)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.receive(caller(CLOUD, BASE), token(NOW.getEpochSecond() + 60)))
                .isInstanceOf(JiraAppSiteNotRegisteredException.class);
        verifyNoInteractions(store);
    }

    static Stream<Arguments> invalidReceiveInputs() {
        String validToken = token(NOW.getEpochSecond() + 60);
        return Stream.of(
                Arguments.of(CLOUD, BASE, null),
                Arguments.of(CLOUD, BASE, ""),
                Arguments.of(CLOUD, BASE, "   "),
                Arguments.of(CLOUD, BASE, "no-dots"),
                Arguments.of(CLOUD, BASE, "a.!!!.c"),
                Arguments.of(CLOUD, BASE, "a.e30.c"),
                Arguments.of(CLOUD, BASE, token(NOW.getEpochSecond())),
                Arguments.of(CLOUD, "https://evil.example/ex/jira/" + CLOUD, validToken),
                Arguments.of(
                        CLOUD, "https://api.atlassian.com/ex/jira/2324a887-45db-1bf4-1e99-ef0ff456d421", validToken),
                Arguments.of(CLOUD, "http://api.atlassian.com/ex/jira/" + CLOUD, validToken),
                Arguments.of(CLOUD, BASE + "/../x", validToken),
                Arguments.of("not-a-uuid", "https://api.atlassian.com/ex/jira/not-a-uuid", validToken),
                Arguments.of(null, BASE, validToken));
    }

    @ParameterizedTest
    @MethodSource("invalidReceiveInputs")
    void refusesInvalidTokenOrTarget_AC_014_3_AC_014_4(String cloudId, String apiBaseUrl, String token) {
        assertThatThrownBy(() -> service.receive(caller(cloudId, apiBaseUrl), token))
                .isInstanceOf(JiraAppTokenRejectedException.class);
        verifyNoInteractions(store);
    }

    @Test
    void logsOnlyTheWorkspaceAndNeverTheToken_AC_014_6() {
        String token = token(NOW.getEpochSecond() + 3600);
        Logger logger = (Logger) LoggerFactory.getLogger(JiraAppTokenServiceImpl.class);
        ListAppender<ILoggingEvent> logs = new ListAppender<>();
        logs.start();
        logger.addAppender(logs);
        try {
            service.receive(caller(CLOUD, BASE), token);
        } finally {
            logger.detachAppender(logs);
        }
        assertThat(logs.list).isNotEmpty().allSatisfy(event -> assertThat(event.getFormattedMessage())
                .contains(WORKSPACE.toString())
                .doesNotContain(token));
        assertThat(new JiraAppToken(token, CLOUD, NOW, NOW.plusSeconds(3600)).toString())
                .contains(CLOUD)
                .doesNotContain(token);
        assertThatThrownBy(() -> service.receive(caller(CLOUD, BASE), "x.y.z")).hasMessageNotContaining("x.y.z");
    }

    @Test
    @DisplayName("BUG-431 AC-016.1 labels the app-token request with the site name of the Workspace it binds")
    void labelsTheAppTokenRequestWithItsWorkspace_BUG_431_AC_016_1() {
        // The production wiring (SignInConfig): TenantScope delegates to the one ThreadLocalTenantContext.
        var holder = new ThreadLocalTenantContext(Set.of(WORKSPACE)::contains);
        var appToken = new JiraAppTokenServiceImpl(
                lookup, new PlatformTenantScope(holder), store, new ObjectMapper(), Clock.fixed(NOW, ZoneOffset.UTC));
        var request = new MockHttpServletRequest("POST", "/api/v1/jira-app/app-token");
        TenantMetrics.install(holder, id -> Optional.of("bluefin"));
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        try {
            appToken.receive(caller(CLOUD, BASE), token(NOW.getEpochSecond() + 3600));
        } finally {
            RequestContextHolder.resetRequestAttributes();
            TenantMetrics.reset();
        }

        var observed = new TenantServerRequestObservationConvention()
                .getLowCardinalityKeyValues(
                        new ServerRequestObservationContext(request, new MockHttpServletResponse()));
        assertThat(observed.stream().filter(keyValue -> keyValue.getKey().equals(TenantMetrics.WORKSPACE_TAG)))
                .extracting(KeyValue::getValue)
                .containsExactly("bluefin");
    }
}
