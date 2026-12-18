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
 * {@code ISSUE_ACTION_FAILED}. Empty recipient sets make no call; a notice without an issue key is keyed by its event
 * key (notification AC-005.11); any failure is contained and logged with only the type, issue key (or "no key") and
 * recipient count (notification N9, tracker AC-021.7).
 */
@Component
public class IssueAssistNotificationBridge implements IssueAssistNotifier {

    private static final Logger LOG = LoggerFactory.getLogger(IssueAssistNotificationBridge.class);

    private final NotificationService notifications;

    public IssueAssistNotificationBridge(NotificationService notifications) {
        this.notifications = notifications;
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
        if (issueKey == null || issueKey.isBlank()) {
            sendWithoutIssueKey(type, notice, recipients, text, eventKey);
            return;
        }
        try {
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

    /**
     * A notice without an issue key is still stored, keyed by its event key, with no target key and so no link
     * (notification AC-005.11); without an event key as well, nothing is stored.
     */
    private void sendWithoutIssueKey(
            NotificationType type, IssueNotice notice, Set<UUID> recipients, String text, String eventKey) {
        int recipientCount = recipients.size();
        if (eventKey == null || eventKey.isBlank()) {
            LOG.warn(
                    "Issue assist notification skipped for type {}, missing issue key, recipient count {}",
                    type,
                    recipientCount);
            return;
        }
        try {
            String noticeTitle = notice == null ? null : notice.title();
            String title = noticeTitle == null || noticeTitle.isBlank() ? "Jira issue" : noticeTitle;
            String projectKey = notice == null ? null : notice.projectKey();
            NotificationTarget target =
                    new NotificationTarget(NotificationTargetType.ISSUE, eventKey, title, null, null, projectKey);
            notifications.notify(Set.copyOf(recipients), type, target, NotificationTexts.fit(text), eventKey);
        } catch (RuntimeException failure) {
            LOG.warn("Issue assist notification failed for type {}, no key, recipient count {}", type, recipientCount);
        }
    }
}
