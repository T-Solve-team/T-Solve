package vn.tsolve.identity.session;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;
import java.net.URI;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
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
    @NullAndEmptySource
    void answersMsg07WhenCookieIsMissingOrEmpty(String cookie) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/auth/logout");
        if (cookie != null) {
            request.setCookies(new Cookie(SessionCookie.NAME, cookie));
        }
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertThat(controller.logout(request, response)).isNull();
        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(mapper.readTree(response.getContentAsString()).path("code").asText())
                .isEqualTo("MSG07");
        verifyNoInteractions(store, urls, events);
    }

    @Test
    void answersMsg07WhenSessionIsAlreadyGone() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/auth/logout");
        request.setCookies(new Cookie(SessionCookie.NAME, "c"));
        when(store.find("c")).thenReturn(Optional.empty());
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertThat(controller.logout(request, response)).isNull();
        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(mapper.readTree(response.getContentAsString()).path("code").asText())
                .isEqualTo("MSG07");
        verifyNoInteractions(urls, events);
    }

    @Test
    void publishesLogoutEventWhenClaimingWorkspaceSession() throws Exception {
        WebSession session =
                new WebSession(WebSession.Kind.WORKSPACE, WORKSPACE, ACCOUNT, null, "acme.test", "hint", NOW, NOW);
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/auth/logout");
        request.setCookies(new Cookie(SessionCookie.NAME, "c"));
        MockHttpServletResponse response = new MockHttpServletResponse();
        when(store.find("c")).thenReturn(Optional.of(session));
        when(urls.build(session, request)).thenReturn(URI.create("https://login.example.test/logout"));
        when(store.end("c")).thenReturn(true);
        when(store.sessionIdOf("c")).thenReturn("sid-hash");

        Map<String, String> body = controller.logout(request, response);

        assertThat(body).containsExactlyEntriesOf(Map.of("logoutUrl", "https://login.example.test/logout"));
        assertThat(response.getHeader(HttpHeaders.SET_COOKIE)).contains("Max-Age=0");
        verify(events).publishEvent(new SessionEnded(ACCOUNT, WORKSPACE, "sid-hash", SessionEnded.Reason.LOGOUT));
    }

    @ParameterizedTest
    @CsvSource({"WORKSPACE, false", "OPERATOR, true"})
    void endsSessionWithoutPublishingWhenUnclaimedOrOperator(WebSession.Kind kind, boolean claimed) throws Exception {
        WebSession session = kind == WebSession.Kind.WORKSPACE
                ? new WebSession(kind, WORKSPACE, ACCOUNT, null, "acme.test", "hint", NOW, NOW)
                : new WebSession(kind, null, null, "ops@example.test", "admin.test", "hint", NOW, NOW);
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/auth/logout");
        request.setCookies(new Cookie(SessionCookie.NAME, "c"));
        MockHttpServletResponse response = new MockHttpServletResponse();
        when(store.find("c")).thenReturn(Optional.of(session));
        when(urls.build(session, request)).thenReturn(URI.create("https://login.example.test/logout"));
        when(store.end("c")).thenReturn(claimed);

        Map<String, String> body = controller.logout(request, response);

        assertThat(body).containsExactlyEntriesOf(Map.of("logoutUrl", "https://login.example.test/logout"));
        assertThat(response.getHeader(HttpHeaders.SET_COOKIE)).contains("Max-Age=0");
        verifyNoInteractions(events);
    }
}
