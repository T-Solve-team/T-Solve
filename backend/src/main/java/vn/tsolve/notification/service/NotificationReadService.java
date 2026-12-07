package vn.tsolve.notification.service;

import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import vn.tsolve.notification.dto.NotificationResponse;
import vn.tsolve.notification.dto.UnreadNotificationCount;

public interface NotificationReadService {

    Page<NotificationResponse> list(UUID accountId, boolean unreadOnly, Pageable page);

    UnreadNotificationCount unreadCount(UUID accountId);
}
