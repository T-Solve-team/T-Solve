package vn.tsolve.identity.dto;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

/**
 * Identity publishes this event after the Jira reconciliation commits, with the Workspace still bound.
 * Consumers use synchronous Spring event listeners and receive the event outside a transaction.
 * A propagated failure leaves the hand-over pending and identity retries the same event on the next
 * committed run. Consumers must tolerate replay.
 *
 * <p>The notification listener passes {@code previousAccountId} and {@code recipientAccountIds} as one
 * set to {@code NotificationService.notify}, with type {@code PROJECT_HANDED_OVER}, target
 * {@code PROJECT} ({@code projectId} as text, {@code projectKey} as title, a null key, and
 * {@code departmentName} as projectName), {@code notificationText}, and {@code eventKey}.
 * The key is the originating run ID, a colon, and the previous Account ID. The time and notification
 * arguments are fixed as soon as recipients are available.
 */
public record ProjectHandedOver(
        UUID projectId,
        UUID previousAccountId,
        Set<UUID> recipientAccountIds,
        Instant time,
        String projectKey,
        String departmentName,
        String notificationText,
        String eventKey) {

    public ProjectHandedOver {
        recipientAccountIds = Set.copyOf(recipientAccountIds);
    }
}
