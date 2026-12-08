package vn.tsolve.notification.service.impl;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.tsolve.notification.repository.NotificationRepository;
import vn.tsolve.notification.service.NotificationRetentionService;

@Service
public class NotificationRetentionServiceImpl implements NotificationRetentionService {

    private final NotificationRepository notifications;

    public NotificationRetentionServiceImpl(NotificationRepository notifications) {
        this.notifications = notifications;
    }

    @Override
    @Transactional
    public Set<UUID> deleteCreatedBefore(Instant cutoff) {
        return notifications.deleteCreatedBefore(cutoff);
    }
}
