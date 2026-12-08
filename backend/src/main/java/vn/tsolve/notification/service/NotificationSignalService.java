package vn.tsolve.notification.service;

import java.util.Collection;
import java.util.UUID;

public interface NotificationSignalService {

    /**
     * Tells every web replica of the Workspace that these Accounts' unread counts changed. Call it after the change has
     * committed: the signal is sent in its own database transaction and carries the Account ids only.
     */
    void signal(UUID workspaceId, Collection<UUID> recipientAccountIds);
}
