package vn.tsolve.integration;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import vn.tsolve.identity.dto.ProjectHandedOver;
import vn.tsolve.notification.dto.NotificationTarget;
import vn.tsolve.notification.dto.NotificationTargetType;
import vn.tsolve.notification.dto.NotificationType;
import vn.tsolve.notification.service.NotificationService;
import vn.tsolve.notification.service.NotificationTexts;

/**
 * Bridges identity's {@link ProjectHandedOver} event to the notification port (D1, identity AC-016.1–016.6,
 * notification N2) so identity and notification stay decoupled. Synchronous so any failure propagates and keeps the
 * hand-over pending for retry with the same {@code eventKey}.
 */
@Component
public class ProjectHandoverNotifier {

    private final NotificationService notifications;

    public ProjectHandoverNotifier(NotificationService notifications) {
        this.notifications = notifications;
    }

    @EventListener
    public void onProjectHandedOver(ProjectHandedOver event) {
        Set<UUID> recipients = new HashSet<>(event.recipientAccountIds());
        if (event.previousAccountId() != null) {
            recipients.add(event.previousAccountId());
        }
        NotificationTarget target = new NotificationTarget(
                NotificationTargetType.PROJECT,
                event.projectId().toString(),
                event.projectKey(),
                null,
                null,
                event.departmentName());
        notifications.notify(
                Set.copyOf(recipients),
                NotificationType.PROJECT_HANDED_OVER,
                target,
                NotificationTexts.fit(event.notificationText()),
                event.eventKey());
    }
}
