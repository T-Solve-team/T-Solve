package vn.tsolve.notification.dto;

import java.util.Set;
import java.util.UUID;

/** Published inside the transaction of a read mutation; only a commit delivers it. Names the Accounts whose count changed. */
public record NotificationUnreadChanged(UUID workspaceId, Set<UUID> recipientAccountIds) {

    public NotificationUnreadChanged {
        recipientAccountIds = Set.copyOf(recipientAccountIds);
    }
}
