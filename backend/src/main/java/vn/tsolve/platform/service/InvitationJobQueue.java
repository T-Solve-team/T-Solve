package vn.tsolve.platform.service;

import java.util.UUID;

/** Port for enqueuing the first-Admin invitation job in the Jobs database after provisioning commits (AC-013.17). */
public interface InvitationJobQueue {

    void queueFirstAdminInvitation(UUID workspaceId, UUID accountId);
}
