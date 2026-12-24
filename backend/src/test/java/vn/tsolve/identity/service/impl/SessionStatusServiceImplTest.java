package vn.tsolve.identity.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import jakarta.servlet.http.Cookie;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import vn.tsolve.identity.session.SessionCookie;
import vn.tsolve.identity.session.WebSession;
import vn.tsolve.identity.session.WebSessionStore;
import vn.tsolve.identity.signin.IdentityClock;

class SessionStatusServiceImplTest {

    private static final Instant NOW = Instant.parse("2026-12-08T09:00:00Z");
    private final UUID workspace = UUID.randomUUID();
    private final UUID account = UUID.randomUUID();
    private final WebSessionStore store = mock(WebSessionStore.class);
    private final SessionStatusServiceImpl service = new SessionStatusServiceImpl(
            store, new SessionCookie(), new IdentityClock(Clock.fixed(NOW, ZoneOffset.UTC)));

    private WebSession session(UUID inWorkspace, UUID forAccount) {
        return new WebSession(WebSession.Kind.WORKSPACE, inWorkspace, forAccount, null, "acme", null, NOW, NOW);
    }

    @Test
    void AC_002_10_readsTheSessionIdFromTheRequestCookieOnly() {
        when(store.sessionIdOf("cookie-value")).thenReturn("abc123");
        var request = new MockHttpServletRequest();
        assertThat(service.sessionIdOf(request)).isEmpty();
        request.setCookies(new Cookie(SessionCookie.NAME, ""));
        assertThat(service.sessionIdOf(request)).isEmpty();
        request.setCookies(new Cookie(SessionCookie.NAME, "cookie-value"));
        assertThat(service.sessionIdOf(request)).contains("abc123");
    }

    @Test
    void AC_002_10_isLiveOnlyForTheSameWorkspaceAndAccountInsideTheLimits() {
        var current = session(workspace, account);
        when(store.findBySessionId("sid")).thenReturn(Optional.of(current));
        when(store.isWithinLimits(current, NOW)).thenReturn(true);
        var operator =
                new WebSession(WebSession.Kind.OPERATOR, null, null, "ops@example.test", "admin.test", null, NOW, NOW);
        when(store.findBySessionId("ops")).thenReturn(Optional.of(operator));

        assertThat(service.isLive("sid", workspace, account)).isTrue();
        assertThat(service.isLive("sid", UUID.randomUUID(), account)).isFalse();
        assertThat(service.isLive("sid", workspace, UUID.randomUUID())).isFalse();
        assertThat(service.isLive("ops", workspace, account)).isFalse();
    }

    @Test
    void AC_002_10_isNotLiveWhenTheSessionIsGoneOrPastALimit() {
        when(store.findBySessionId("gone")).thenReturn(Optional.empty());
        assertThat(service.isLive("gone", workspace, account)).isFalse();

        var old = session(workspace, account);
        when(store.findBySessionId("old")).thenReturn(Optional.of(old));
        when(store.isWithinLimits(old, NOW)).thenReturn(false);
        assertThat(service.isLive("old", workspace, account)).isFalse();
    }

    @Test
    void AC_002_10_neverTouchesTheSessionWhileValidating() {
        var current = session(workspace, account);
        when(store.findBySessionId("sid")).thenReturn(Optional.of(current));
        when(store.isWithinLimits(any(), any())).thenReturn(true);

        service.isLive("sid", workspace, account);

        verify(store, never()).touch(any(), any());
    }
}
