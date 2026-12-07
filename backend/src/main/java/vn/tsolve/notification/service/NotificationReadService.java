package vn.tsolve.notification.service;

import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import vn.tsolve.notification.dto.NotificationResponse;
import vn.tsolve.notification.dto.UnreadNotificationCount;

public interface NotificationReadService {

    Page<NotificationResponse> list(UUID accountId, boolean unreadOnly, Pageable page);

    UnreadNotificationCount unreadCount(UUID accountId);

    /** Keeps the first read time; a missing or foreign id is a 404 (MSG04) that does not tell which. */
    void markRead(UUID accountId, UUID notificationId);

    /** Returns how many notifications changed. */
    UnreadNotificationCount markAllRead(UUID accountId);
}
