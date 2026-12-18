package vn.tsolve.notification.service.impl;

import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import vn.tsolve.notification.dto.NotificationStored;
import vn.tsolve.notification.dto.NotificationUnreadChanged;
import vn.tsolve.notification.service.NotificationSignalService;

/** Turns the committed changes of the inbox into one change signal per commit (AC-002.8). */
@Component
public class NotificationSignalListener {

    private final NotificationSignalService signals;

    public NotificationSignalListener(NotificationSignalService signals) {
        this.signals = signals;
    }

    /** Published by the store after its own transaction committed. */
    @EventListener
    void onStored(NotificationStored stored) {
        Set<UUID> recipients = stored.entries().stream()
                .map(NotificationStored.Entry::recipientAccountId)
                .collect(Collectors.toSet());
        signals.signal(stored.workspaceId(), recipients);
    }

    /** Published inside a read mutation; nothing is sent when it rolls back. */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void onUnreadChanged(NotificationUnreadChanged changed) {
        signals.signal(changed.workspaceId(), changed.recipientAccountIds());
    }
}
