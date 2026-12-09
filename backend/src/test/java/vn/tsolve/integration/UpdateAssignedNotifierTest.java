package vn.tsolve.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.PlatformTransactionManager;
import vn.tsolve.notification.dto.NotificationTarget;
import vn.tsolve.notification.dto.NotificationTargetType;
import vn.tsolve.notification.dto.NotificationType;
import vn.tsolve.notification.service.NotificationService;
import vn.tsolve.ticket.dto.UpdateAssignedNotice;
import vn.tsolve.ticket.event.UpdateAssignedEvent;
import vn.tsolve.ticket.service.UpdateAssignedNotices;

class UpdateAssignedNotifierTest {

    private final NotificationService notifications = mock(NotificationService.class);
    private final UpdateAssignedNotices notices = mock(UpdateAssignedNotices.class);
    private final UpdateAssignedNotifier notifier =
            new UpdateAssignedNotifier(notifications, notices, mock(PlatformTransactionManager.class));

    private final UUID ticketId = UUID.randomUUID();
    private final UUID assignee = UUID.randomUUID();
    private final Instant assignedAt = Instant.parse("2026-12-09T02:00:00Z");

    @Test
    void N2_SOLUTION_UPDATE_ASSIGNED_notifiesOnlyTheAssigneeWithTheSolutionTarget() {
        when(notices.of(ticketId))
                .thenReturn(Optional.of(new UpdateAssignedNotice(ticketId, "SRC-1", "Login restored", "HELP")));

        notifier.onUpdateAssigned(new UpdateAssignedEvent(ticketId, assignee, assignedAt));

        ArgumentCaptor<NotificationTarget> target = ArgumentCaptor.forClass(NotificationTarget.class);
        verify(notifications)
                .notify(
                        eq(Set.of(assignee)),
                        eq(NotificationType.SOLUTION_UPDATE_ASSIGNED),
                        target.capture(),
                        any(),
                        eq("update-assigned:" + ticketId + ":" + assignedAt));
        assertThat(target.getValue())
                .isEqualTo(new NotificationTarget(
                        NotificationTargetType.SOLUTION, ticketId.toString(), "Login restored", "SRC-1", null, "HELP"));
    }

    @Test
    void AC_001_5_aNotifyFailureNeverEscapes() {
        when(notices.of(ticketId)).thenReturn(Optional.of(new UpdateAssignedNotice(ticketId, "SRC-1", "T", "HELP")));
        doThrow(new IllegalStateException("boom")).when(notifications).notify(any(), any(), any(), any(), any());

        assertThatCode(() -> notifier.onUpdateAssigned(new UpdateAssignedEvent(ticketId, assignee, assignedAt)))
                .doesNotThrowAnyException();
    }

    @Test
    void aTicketThatIsGoneNotifiesNobody() {
        when(notices.of(ticketId)).thenReturn(Optional.empty());

        notifier.onUpdateAssigned(new UpdateAssignedEvent(ticketId, assignee, assignedAt));

        verifyNoInteractions(notifications);
    }
}
