package vn.tsolve.integration;

import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import vn.tsolve.identity.service.WorkspaceAccountReader;
import vn.tsolve.notification.dto.NotificationTarget;
import vn.tsolve.notification.dto.NotificationTargetType;
import vn.tsolve.notification.dto.NotificationType;
import vn.tsolve.notification.service.NotificationService;
import vn.tsolve.workspace.dto.JiraAppRemoved;

/**
 * Tells every active Admin that the Jira App left the Workspace's site (workspace AC-023.6, notification N2), so
 * workspace and notification stay decoupled. Synchronous, with the Workspace bound by the publisher.
 */
@Component
public class JiraAppRemovedNotifier {

    static final String TEXT =
            "T-Solve no longer answers or updates issues on this Jira site. Your data is kept. Install the app again to"
                    + " continue.";

    private final WorkspaceAccountReader accounts;
    private final NotificationService notifications;

    public JiraAppRemovedNotifier(WorkspaceAccountReader accounts, NotificationService notifications) {
        this.accounts = accounts;
        this.notifications = notifications;
    }

    @EventListener
    public void onJiraAppRemoved(JiraAppRemoved event) {
        notifications.notify(
                accounts.activeAdminIds(event.workspaceId()),
                NotificationType.JIRA_APP_REMOVED,
                new NotificationTarget(
                        NotificationTargetType.WORKSPACE,
                        event.workspaceId().toString(),
                        event.jiraSite(),
                        null,
                        null,
                        null),
                TEXT,
                // Each install has a new id, so a repeated call tells nobody twice and the next removal is told again.
                event.installationId() == null
                        ? null
                        : NotificationType.JIRA_APP_REMOVED + ":" + event.installationId());
    }
}
