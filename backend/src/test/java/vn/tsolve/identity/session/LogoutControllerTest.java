package vn.tsolve.identity.session;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;
import java.net.URI;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpHeaders;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class LogoutControllerTest {

    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");
    private static final UUID WORKSPACE = UUID.randomUUID();
    private static final UUID ACCOUNT = UUID.randomUUID();

    private WebSessionStore store;
    private KeycloakLogoutUrlBuilder urls;
    private ApplicationEventPublisher events;
    private LogoutController controller;
    private final ObjectMapper mapper = Jackson2ObjectMapperBuilder.json().build();

    @BeforeEach
    void setUp() {
        store = mock(WebSessionStore.class);
        urls = mock(KeycloakLogoutUrlBuilder.class);
        events = mock(ApplicationEventPublisher.class);
        controller = new LogoutController(store, new SessionCookie(), urls, events, mapper);
    }

    @ParameterizedTest
    @CsvSource(
            value = {"NULL, 0", "'', 0", "c, 1"},
            nullValues = "NULL")
    void answersMsg07WhenCookieIsMissingOrEmptyOrSessionIsGone(String cookie, int lookups) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/auth/logout");
        if (cookie != null) {
            request.setCookies(new Cookie(SessionCookie.NAME, cookie));
        }
        when(store.find("c")).thenReturn(Optional.empty());
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertThat(controller.logout(request, response)).isNull();
        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(mapper.readTree(response.getContentAsString()).path("code").asText())
                .isEqualTo("MSG07");
        verify(store, times(lookups)).find(any());
        verifyNoMoreInteractions(store);
        verifyNoInteractions(urls, events);
    }

    @ParameterizedTest
    @CsvSource({"WORKSPACE, true, 1", "WORKSPACE, false, 0", "OPERATOR, true, 0"})
    void endsSessionAndPublishesLogoutOnlyForAClaimedWorkspaceSession(
            WebSession.Kind kind, boolean claimed, int published) throws Exception {
        WebSession session = kind == WebSession.Kind.WORKSPACE
                ? new WebSession(kind, WORKSPACE, ACCOUNT, null, "acme.test", "hint", NOW, NOW)
                : new WebSession(kind, null, null, "ops@example.test", "admin.test", "hint", NOW, NOW);
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/auth/logout");
        request.setCookies(new Cookie(SessionCookie.NAME, "c"));
        MockHttpServletResponse response = new MockHttpServletResponse();
        when(store.find("c")).thenReturn(Optional.of(session));
        when(urls.build(session, request)).thenReturn(URI.create("https://login.example.test/logout"));
        when(store.end("c")).thenReturn(claimed);
        when(store.sessionIdOf("c")).thenReturn("sid-hash");

        Map<String, String> body = controller.logout(request, response);

        assertThat(body).containsExactlyEntriesOf(Map.of("logoutUrl", "https://login.example.test/logout"));
        assertThat(response.getHeader(HttpHeaders.SET_COOKIE)).contains("Max-Age=0");
        verify(events, times(published))
                .publishEvent(new SessionEnded(ACCOUNT, WORKSPACE, "sid-hash", SessionEnded.Reason.LOGOUT));
        verifyNoMoreInteractions(events);
    }
}
