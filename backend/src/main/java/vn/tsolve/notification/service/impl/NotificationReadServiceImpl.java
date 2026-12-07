package vn.tsolve.notification.service.impl;

import java.util.Map;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.tsolve.common.exception.NotFoundException;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.notification.dto.NotificationResponse;
import vn.tsolve.notification.dto.NotificationUnreadChanged;
import vn.tsolve.notification.dto.UnreadNotificationCount;
import vn.tsolve.notification.mapper.NotificationMapper;
import vn.tsolve.notification.repository.NotificationRepository;
import vn.tsolve.notification.service.NotificationReadService;

@Service
public class NotificationReadServiceImpl implements NotificationReadService {

    private final NotificationRepository notifications;
    private final NotificationMapper mapper;
    private final TenantContext tenant;
    private final ApplicationEventPublisher events;

    public NotificationReadServiceImpl(
            NotificationRepository notifications,
            NotificationMapper mapper,
            TenantContext tenant,
            ApplicationEventPublisher events) {
        this.notifications = notifications;
        this.mapper = mapper;
        this.tenant = tenant;
        this.events = events;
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
        var changed = notifications.markRead(notificationId, accountId);
        if (changed.isEmpty() && !notifications.existsFor(notificationId, accountId)) {
            throw new NotFoundException("MSG04", Map.of());
        }
        publish(changed);
    }

    @Override
    @Transactional
    public UnreadNotificationCount markAllRead(UUID accountId) {
        var changed = notifications.markAllRead(accountId);
        publish(changed);
        return new UnreadNotificationCount(
                changed.values().stream().mapToInt(Integer::intValue).sum());
    }

    /** Only a change signals; the listener runs after the commit, so a rollback signals nothing. */
    private void publish(Map<UUID, Integer> changed) {
        if (!changed.isEmpty()) {
            events.publishEvent(new NotificationUnreadChanged(tenant.requireWorkspaceId(), changed.keySet()));
        }
    }
}
