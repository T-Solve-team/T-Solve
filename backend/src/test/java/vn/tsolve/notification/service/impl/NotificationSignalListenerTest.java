package vn.tsolve.notification.service.impl;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import vn.tsolve.notification.dto.NotificationStored;
import vn.tsolve.notification.dto.NotificationTarget;
import vn.tsolve.notification.dto.NotificationTargetType;
import vn.tsolve.notification.dto.NotificationType;
import vn.tsolve.notification.dto.NotificationUnreadChanged;
import vn.tsolve.notification.service.NotificationSignalService;

class NotificationSignalListenerTest {

    private static final UUID WORKSPACE = UUID.randomUUID();

    private final NotificationSignalService signals = mock(NotificationSignalService.class);
    private final NotificationSignalListener listener = new NotificationSignalListener(signals);

    @Test
    void AC_002_8_signalsDistinctRecipientsWhenNotificationsAreStored() {
        var first = UUID.randomUUID();
        var second = UUID.randomUUID();
        var target = new NotificationTarget(NotificationTargetType.SOLUTION, "sol-1", "Title", null, null, null);
        var now = Instant.now();
        var stored = new NotificationStored(
                WORKSPACE,
                List.of(
                        new NotificationStored.Entry(
                                UUID.randomUUID(), first, NotificationType.SOLUTION_REJECTED, target, null, now),
                        new NotificationStored.Entry(
                                UUID.randomUUID(), first, NotificationType.SOLUTION_APPROVED, target, null, now),
                        new NotificationStored.Entry(
                                UUID.randomUUID(), second, NotificationType.SOLUTION_APPROVED, target, null, now)));

        listener.onStored(stored);

        verify(signals).signal(WORKSPACE, Set.of(first, second));
    }

    @Test
    void AC_002_8_signalsRecipientsWhenUnreadCountChanges() {
        var recipients = Set.of(UUID.randomUUID(), UUID.randomUUID());

        listener.onUnreadChanged(new NotificationUnreadChanged(WORKSPACE, recipients));

        verify(signals).signal(WORKSPACE, recipients);
    }
}
