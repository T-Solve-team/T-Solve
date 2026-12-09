package vn.tsolve.integration;

import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import vn.tsolve.notification.dto.NotificationTarget;
import vn.tsolve.notification.dto.NotificationTargetType;
import vn.tsolve.notification.dto.NotificationType;
import vn.tsolve.notification.service.NotificationService;
import vn.tsolve.notification.service.NotificationTexts;
import vn.tsolve.tracker.dto.IssueNotice;
import vn.tsolve.tracker.service.IssueAssistNotifier;

/**
 * Bridges tracker's Issue Assist hand-over and action-failure notices (AC-021.1, AC-021.2, AC-021.5, AC-017.6,
 * AC-018.8, AC-019.5) to {@link NotificationService} with the N2 catalogue types {@code ISSUE_HANDED_OVER} and
 * {@code ISSUE_ACTION_FAILED}. Empty recipient sets make no call; any failure is contained and logged with only the
 * type, issue key and recipient count (notification N9, tracker AC-021.7).
 */
@Component
public class IssueAssistNotificationBridge implements IssueAssistNotifier {

    private static final Logger LOG = LoggerFactory.getLogger(IssueAssistNotificationBridge.class);

    private final NotificationService notifications;

    public IssueAssistNotificationBridge(NotificationService notifications) {
        this.notifications = notifications;
    }

    @Override
    public void handedOver(IssueNotice notice, Set<UUID> recipients, String eventKey) {
        handedOver(notice, recipients, null, eventKey);
    }

    @Override
    public void handedOver(IssueNotice notice, Set<UUID> recipients, String text, String eventKey) {
        send(NotificationType.ISSUE_HANDED_OVER, notice, recipients, text, eventKey);
    }

    @Override
    public void actionFailed(IssueNotice notice, Set<UUID> projectManagers, String reasonText, String eventKey) {
        send(NotificationType.ISSUE_ACTION_FAILED, notice, projectManagers, reasonText, eventKey);
    }

    private void send(NotificationType type, IssueNotice notice, Set<UUID> recipients, String text, String eventKey) {
        if (recipients == null || recipients.isEmpty()) {
            return;
        }
        String issueKey = notice == null ? null : notice.issueKey();
        int recipientCount = recipients.size();
        try {
            if (notice == null || issueKey == null || issueKey.isBlank()) {
                throw new IllegalArgumentException("Issue notice requires an issue key");
            }
            String title = notice.title() == null || notice.title().isBlank() ? issueKey : notice.title();
            NotificationTarget target = new NotificationTarget(
                    NotificationTargetType.ISSUE, issueKey, title, issueKey, issueKey, notice.projectKey());
            notifications.notify(Set.copyOf(recipients), type, target, NotificationTexts.fit(text), eventKey);
        } catch (RuntimeException failure) {
            LOG.warn(
                    "Issue assist notification failed for type {}, issue {}, recipient count {}",
                    type,
                    issueKey,
                    recipientCount);
        }
    }
}
