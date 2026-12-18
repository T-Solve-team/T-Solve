package vn.tsolve.integration;

import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;
import vn.tsolve.identity.service.ProjectRoles;
import vn.tsolve.notification.dto.NotificationTarget;
import vn.tsolve.notification.dto.NotificationTargetType;
import vn.tsolve.notification.dto.NotificationType;
import vn.tsolve.notification.service.NotificationService;
import vn.tsolve.review.dto.DeadlineNearTicket;
import vn.tsolve.review.service.ReviewDeadlineNotifier;

/**
 * Bridges JOB-02's deadline step (ticket-review AC-020.4) to the notification port (notification N4:
 * REVIEW_DEADLINE_NEAR to the Project Managers). It runs inside the job's tenant, outside any transaction, so
 * {@code notify} writes right away. The event key holds the due date: a Ticket is told once per due date.
 */
@Component
public class ReviewDeadlineNearNotifier implements ReviewDeadlineNotifier {

    private final NotificationService notifications;
    private final ProjectRoles roles;

    public ReviewDeadlineNearNotifier(NotificationService notifications, ProjectRoles roles) {
        this.notifications = notifications;
        this.roles = roles;
    }

    @Override
    public void deadlineNear(DeadlineNearTicket ticket) {
        Set<UUID> managers = roles.projectManagers(ticket.projectId());
        if (managers.isEmpty()) {
            return;
        }
        NotificationTarget target = new NotificationTarget(
                NotificationTargetType.SOLUTION,
                ticket.ticketId().toString(),
                ticket.title(),
                ticket.key(),
                null,
                ticket.projectKey());
        notifications.notify(
                Set.copyOf(managers),
                NotificationType.REVIEW_DEADLINE_NEAR,
                target,
                null,
                "deadline-near:" + ticket.ticketId() + ":" + ticket.dueDate());
    }
}
