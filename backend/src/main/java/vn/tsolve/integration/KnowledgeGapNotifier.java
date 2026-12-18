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
import vn.tsolve.knowledgegap.event.KnowledgeGapAssignedEvent;
import vn.tsolve.knowledgegap.event.KnowledgeGapReopenedEvent;
import vn.tsolve.notification.dto.NotificationTarget;
import vn.tsolve.notification.dto.NotificationTargetType;
import vn.tsolve.notification.dto.NotificationType;
import vn.tsolve.notification.service.NotificationService;

/**
 * Bridges committed Knowledge gap assignment, hand-over and reopening events (knowledge-gap AC-004.2, AC-006.2,
 * AC-008.2) to the notification port (notification N2: {@code KNOWLEDGE_GAP_ASSIGNED} and
 * {@code KNOWLEDGE_GAP_REOPENED} to the assignee). Same shape as {@link UpdateAssignedNotifier}: after commit, in a new
 * transaction; a failure never undoes the change (AC-004.9, AC-006.5, notification N9) and logs only the gap UUID.
 */
@Component
public class KnowledgeGapNotifier {

    private static final Logger LOG = LoggerFactory.getLogger(KnowledgeGapNotifier.class);

    private final NotificationService notifications;
    private final TransactionTemplate newTransaction;

    public KnowledgeGapNotifier(NotificationService notifications, PlatformTransactionManager transactions) {
        this.notifications = notifications;
        this.newTransaction = new TransactionTemplate(transactions);
        this.newTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onKnowledgeGapAssigned(KnowledgeGapAssignedEvent event) {
        try {
            newTransaction.executeWithoutResult(status -> sendAssigned(event));
        } catch (RuntimeException failure) {
            LOG.warn(
                    "Knowledge gap assignment notification failed for gap {} ({})",
                    event.gapId(),
                    failure.getClass().getSimpleName());
        }
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onKnowledgeGapReopened(KnowledgeGapReopenedEvent event) {
        try {
            newTransaction.executeWithoutResult(status -> sendReopened(event));
        } catch (RuntimeException failure) {
            LOG.warn(
                    "Knowledge gap reopening notification failed for gap {} ({})",
                    event.gapId(),
                    failure.getClass().getSimpleName());
        }
    }

    private void sendAssigned(KnowledgeGapAssignedEvent event) {
        NotificationTarget target = targetOf(event.gapId().toString(), event.title(), event.departmentName());
        String text = event.dueDate() != null ? "Due " + event.dueDate() : null;
        notifications.notify(
                Set.of(event.assigneeId()), NotificationType.KNOWLEDGE_GAP_ASSIGNED, target, text, event.eventKey());
    }

    private void sendReopened(KnowledgeGapReopenedEvent event) {
        NotificationTarget target = targetOf(event.gapId().toString(), event.title(), event.departmentName());
        notifications.notify(
                Set.of(event.assigneeId()),
                NotificationType.KNOWLEDGE_GAP_REOPENED,
                target,
                "Reopened after " + event.newSignals() + " new signals",
                "reopen:" + event.reopenedAt());
    }

    private static NotificationTarget targetOf(String gapId, String title, String departmentName) {
        String projectName = departmentName == null || departmentName.isBlank() ? null : departmentName;
        return new NotificationTarget(NotificationTargetType.KNOWLEDGE_GAP, gapId, title, null, null, projectName);
    }
}
