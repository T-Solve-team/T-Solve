package vn.tsolve.identity.service;

import java.util.UUID;

/** Read-only port for the platform's Workspace gauges (AC-001.81); it binds the Workspace itself. */
public interface AccountActivityReader {

    /** Accounts of the Workspace whose last sign-in is within the 24 hours before now, whatever their status. */
    long activeAccountsInLast24Hours(UUID workspaceId);
}
