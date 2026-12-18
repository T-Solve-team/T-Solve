package vn.tsolve.integration;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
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
import vn.tsolve.ticket.dto.NeedsUpdateNotice;
import vn.tsolve.ticket.event.TicketsNeedUpdateEvent;
import vn.tsolve.ticket.service.NeedsUpdateNotices;

/**
 * Bridges ticket-repository's committed "tickets need update" event (AC-012.8) to the notification port (D1,
 * notification N2: SOLUTION_NEEDS_UPDATE to the author and the Project Managers). It runs after commit in a new
 * transaction, so the originating, finished transaction is suspended and {@code notify} writes right away. A failure
 * never undoes the move (N9) and logs no ticket content.
 */
@Component
public class NeedsUpdateNotifier {

    private static final Logger LOG = LoggerFactory.getLogger(NeedsUpdateNotifier.class);

    private final NotificationService notifications;
    private final NeedsUpdateNotices notices;
    private final TransactionTemplate newTransaction;

    public NeedsUpdateNotifier(
            NotificationService notifications, NeedsUpdateNotices notices, PlatformTransactionManager transactions) {
        this.notifications = notifications;
        this.notices = notices;
        this.newTransaction = new TransactionTemplate(transactions);
        this.newTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onTicketsNeedUpdate(TicketsNeedUpdateEvent event) {
        try {
            newTransaction.executeWithoutResult(
                    status -> notices.of(event.ticketIds(), event.movedAt()).forEach(this::send));
        } catch (RuntimeException failure) {
            LOG.warn(
                    "Needs update notification failed for {} tickets ({})",
                    event.ticketIds().size(),
                    failure.getClass().getSimpleName());
        }
    }

    private void send(NeedsUpdateNotice notice) {
        try {
            Set<UUID> recipients = new HashSet<>(notice.projectManagerIds());
            if (notice.writerId() != null) {
                recipients.add(notice.writerId());
            }
            NotificationTarget target = new NotificationTarget(
                    NotificationTargetType.SOLUTION,
                    notice.ticketId().toString(),
                    notice.title(),
                    notice.key(),
                    null,
                    notice.projectKey());
            // The move time names this move: a Ticket that returns to Needs update later notifies again (D2).
            notifications.notify(
                    Set.copyOf(recipients),
                    NotificationType.SOLUTION_NEEDS_UPDATE,
                    target,
                    NotificationTexts.fit(notice.reason()),
                    "needs-update:" + notice.movedAt());
        } catch (RuntimeException failure) {
            LOG.warn(
                    "Needs update notification failed for ticket {} ({})",
                    notice.ticketId(),
                    failure.getClass().getSimpleName());
        }
    }
}
