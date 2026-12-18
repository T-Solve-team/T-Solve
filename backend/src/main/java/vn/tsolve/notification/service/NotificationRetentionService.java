package vn.tsolve.notification.service;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

public interface NotificationRetentionService {

    /**
     * Deletes, in the bound Workspace, every notification created strictly before {@code cutoff}, read or unread, in
     * one transaction. Returns the Accounts that lost at least one unread notification; signal them after this
     * returns, once the delete has committed.
     */
    Set<UUID> deleteCreatedBefore(Instant cutoff);
}
