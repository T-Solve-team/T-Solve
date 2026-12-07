package vn.tsolve.notification.service.impl;

import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.tsolve.common.exception.NotFoundException;
import vn.tsolve.notification.dto.NotificationResponse;
import vn.tsolve.notification.dto.UnreadNotificationCount;
import vn.tsolve.notification.mapper.NotificationMapper;
import vn.tsolve.notification.repository.NotificationRepository;
import vn.tsolve.notification.service.NotificationReadService;

@Service
public class NotificationReadServiceImpl implements NotificationReadService {

    private final NotificationRepository notifications;
    private final NotificationMapper mapper;

    public NotificationReadServiceImpl(NotificationRepository notifications, NotificationMapper mapper) {
        this.notifications = notifications;
        this.mapper = mapper;
    }

    @Override
    @Transactional(readOnly = true)
    public Page<NotificationResponse> list(UUID accountId, boolean unreadOnly, Pageable page) {
        var rows = notifications.findPage(accountId, unreadOnly, page.getPageSize(), page.getOffset()).stream()
                .map(mapper::toResponse)
                .toList();
        return new PageImpl<>(rows, page, notifications.count(accountId, unreadOnly));
    }

    @Override
    @Transactional(readOnly = true)
    public UnreadNotificationCount unreadCount(UUID accountId) {
        return new UnreadNotificationCount(notifications.count(accountId, true));
    }

    @Override
    @Transactional
    public void markRead(UUID accountId, UUID notificationId) {
        if (notifications.markRead(notificationId, accountId) == 0
                && !notifications.existsFor(notificationId, accountId)) {
            throw new NotFoundException("MSG04", Map.of());
        }
    }

    @Override
    @Transactional
    public UnreadNotificationCount markAllRead(UUID accountId) {
        return new UnreadNotificationCount(notifications.markAllRead(accountId));
    }
}
