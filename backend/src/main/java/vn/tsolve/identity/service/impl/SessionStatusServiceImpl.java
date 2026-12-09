package vn.tsolve.identity.service.impl;

import jakarta.servlet.http.HttpServletRequest;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import vn.tsolve.identity.service.SessionStatusService;
import vn.tsolve.identity.session.SessionCookie;
import vn.tsolve.identity.session.WebSession;
import vn.tsolve.identity.session.WebSessionStore;
import vn.tsolve.identity.signin.IdentityClock;

@Service
public class SessionStatusServiceImpl implements SessionStatusService {

    private final WebSessionStore store;
    private final SessionCookie cookies;
    private final IdentityClock clock;

    public SessionStatusServiceImpl(WebSessionStore store, SessionCookie cookies, IdentityClock clock) {
        this.store = store;
        this.cookies = cookies;
        this.clock = clock;
    }

    @Override
    public Optional<String> sessionIdOf(HttpServletRequest request) {
        String cookie = cookies.valueOf(request);
        return cookie == null || cookie.isEmpty() ? Optional.empty() : Optional.of(store.sessionIdOf(cookie));
    }

    @Override
    public boolean isLive(String sessionId, UUID workspaceId, UUID accountId) {
        Optional<WebSession> found = store.findBySessionId(sessionId);
        return found.isPresent()
                && found.get().kind() == WebSession.Kind.WORKSPACE
                && workspaceId.equals(found.get().workspaceId())
                && accountId.equals(found.get().accountId())
                && store.isWithinLimits(found.get(), clock.now());
    }
}
