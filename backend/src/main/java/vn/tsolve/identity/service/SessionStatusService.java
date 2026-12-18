package vn.tsolve.identity.service;

import jakarta.servlet.http.HttpServletRequest;
import java.util.Optional;
import java.util.UUID;

/** Read-only questions about a web session, for long-lived responses that must end with it (notification stream). */
public interface SessionStatusService {

    /** The id of the session the request's cookie names (the id {@code SessionEnded} carries), if any. */
    Optional<String> sessionIdOf(HttpServletRequest request);

    /**
     * True while the session exists for this Workspace and Account and is inside its idle and absolute limits. It
     * never touches the session, so it does not extend the idle time.
     */
    boolean isLive(String sessionId, UUID workspaceId, UUID accountId);
}
