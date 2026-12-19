package vn.tsolve.identity.service;

import java.util.List;
import java.util.UUID;

/** Read-only port for the Platform Console. It binds the Workspace itself. */
public interface WorkspaceAccountReader {

    /**
     * Accounts of the Workspace with status ACTIVE. Throws for an unknown Workspace; the exception carries no Account
     * data.
     */
    long countActiveAccounts(UUID workspaceId);

    /** Email addresses of Active Accounts holding the Admin role in the Workspace. */
    List<String> activeAdminEmails(UUID workspaceId);
}
