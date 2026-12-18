package vn.tsolve.identity.service;

import java.util.UUID;

/** Read-only port for the Platform Console (platform-console AC-007.1); it binds the Workspace itself. */
public interface WorkspaceAccountReader {

    /**
     * Accounts of the Workspace with status ACTIVE. Throws for an unknown Workspace; the exception carries no Account
     * data.
     */
    long countActiveAccounts(UUID workspaceId);
}
