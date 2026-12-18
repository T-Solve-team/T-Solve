package vn.tsolve.notification.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Internal delivery event published in the captured Workspace after the notification transaction commits. */
public record NotificationStored(UUID workspaceId, List<Entry> entries) {

    public NotificationStored {
        entries = List.copyOf(entries);
    }

    public record Entry(
            UUID notificationId,
            UUID recipientAccountId,
            NotificationType type,
            NotificationTarget target,
            String text,
            Instant createdAt) {}
}
