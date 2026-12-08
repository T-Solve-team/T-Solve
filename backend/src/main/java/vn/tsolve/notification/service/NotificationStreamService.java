package vn.tsolve.notification.service;

import java.util.UUID;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

public interface NotificationStreamService {

    /**
     * Opens the unread-count stream of one Account's session. The stream sends the current count at once, then again on
     * each change, and ends when the session does.
     */
    SseEmitter subscribe(UUID workspaceId, UUID accountId, String sessionId);
}
