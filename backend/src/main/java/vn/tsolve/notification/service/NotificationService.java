package vn.tsolve.notification.service;

import java.util.Set;
import java.util.UUID;
import vn.tsolve.notification.dto.NotificationTarget;
import vn.tsolve.notification.dto.NotificationType;

public interface NotificationService {

    /** Stores notifications in the caller's Workspace after its transaction commits, or immediately outside one. */
    void notify(
            Set<UUID> recipientAccountIds,
            NotificationType type,
            NotificationTarget target,
            String text,
            String eventKey);
}
