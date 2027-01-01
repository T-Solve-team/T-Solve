package vn.tsolve.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import vn.tsolve.identity.service.WorkspaceAccountReader;
import vn.tsolve.notification.dto.NotificationTarget;
import vn.tsolve.notification.dto.NotificationTargetType;
import vn.tsolve.notification.dto.NotificationType;
import vn.tsolve.notification.service.NotificationService;
import vn.tsolve.workspace.dto.JiraAppRemoved;

class JiraAppRemovedNotifierTest {

    private final WorkspaceAccountReader accounts = mock(WorkspaceAccountReader.class);
    private final NotificationService notifications = mock(NotificationService.class);

    @ParameterizedTest
    @CsvSource({"installation-1, JIRA_APP_REMOVED:installation-1", ", "})
    void tellsEveryActiveAdminOncePerInstallation_AC_023_6(String installation, String eventKey) {
        UUID workspace = UUID.randomUUID();
        Set<UUID> admins = Set.of(UUID.randomUUID(), UUID.randomUUID());
        when(accounts.activeAdminIds(workspace)).thenReturn(admins);

        new JiraAppRemovedNotifier(accounts, notifications)
                .onJiraAppRemoved(new JiraAppRemoved(workspace, "fake.atlassian.net", installation));

        assertThat(NotificationType.JIRA_APP_REMOVED.sendsEmail()).isTrue();
        verify(notifications)
                .notify(
                        admins,
                        NotificationType.JIRA_APP_REMOVED,
                        new NotificationTarget(
                                NotificationTargetType.WORKSPACE,
                                workspace.toString(),
                                "fake.atlassian.net",
                                null,
                                null,
                                null),
                        JiraAppRemovedNotifier.TEXT,
                        eventKey);
    }
}
