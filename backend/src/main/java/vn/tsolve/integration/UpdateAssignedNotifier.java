package vn.tsolve.integration;

import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;
import vn.tsolve.notification.dto.NotificationTarget;
import vn.tsolve.notification.dto.NotificationTargetType;
import vn.tsolve.notification.dto.NotificationType;
import vn.tsolve.notification.service.NotificationService;
import vn.tsolve.notification.service.NotificationTexts;
import vn.tsolve.ticket.dto.UpdateAssignedNotice;
import vn.tsolve.ticket.event.UpdateAssignedEvent;
import vn.tsolve.ticket.service.UpdateAssignedNotices;

/**
 * Bridges the committed {@link UpdateAssignedEvent} (ticket-review AC-018.2, D-R7) to the notification port (D1,
 * notification N2: SOLUTION_UPDATE_ASSIGNED to the assignee). Same shape as {@link NeedsUpdateNotifier}: after commit,
 * in a new transaction; a failure never undoes the assignment (N9) and logs only the Ticket UUID.
 */
@Component
public class UpdateAssignedNotifier {

    private static final Logger LOG = LoggerFactory.getLogger(UpdateAssignedNotifier.class);

    private final NotificationService notifications;
    private final UpdateAssignedNotices notices;
    private final TransactionTemplate newTransaction;

    public UpdateAssignedNotifier(
            NotificationService notifications, UpdateAssignedNotices notices, PlatformTransactionManager transactions) {
        this.notifications = notifications;
        this.notices = notices;
        this.newTransaction = new TransactionTemplate(transactions);
        this.newTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onUpdateAssigned(UpdateAssignedEvent event) {
        try {
            newTransaction.executeWithoutResult(
                    status -> notices.of(event.ticketId()).ifPresent(notice -> send(event, notice)));
        } catch (RuntimeException failure) {
            LOG.warn(
                    "Update assignment notification failed for ticket {} ({})",
                    event.ticketId(),
                    failure.getClass().getSimpleName());
        }
    }

    private void send(UpdateAssignedEvent event, UpdateAssignedNotice notice) {
        NotificationTarget target = new NotificationTarget(
                NotificationTargetType.SOLUTION,
                notice.ticketId().toString(),
                notice.title(),
                notice.key(),
                null,
                notice.projectKey());
        notifications.notify(
                Set.of(event.assigneeId()),
                NotificationType.SOLUTION_UPDATE_ASSIGNED,
                target,
                NotificationTexts.fit(notice.title()),
                "update-assigned:" + event.ticketId() + ":" + event.assignedAt());
    }
}
