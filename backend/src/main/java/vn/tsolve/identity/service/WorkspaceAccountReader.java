package vn.tsolve.identity.service;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import vn.tsolve.identity.dto.SignInActivity;

/** Read-only port for the Platform Console. It binds the Workspace itself. */
public interface WorkspaceAccountReader {

    /**
     * Accounts of the Workspace with status ACTIVE. Throws for an unknown Workspace; the exception carries no Account
     * data.
     */
    long countActiveAccounts(UUID workspaceId);

    /** Email addresses of Active Accounts holding the Admin role in the Workspace. */
    List<String> activeAdminEmails(UUID workspaceId);

    /** Ids of the Active Accounts holding the Admin role in the Workspace. */
    Set<UUID> activeAdminIds(UUID workspaceId);

    /** True when an Account with the Admin role (any status) has signed in at least once. */
    boolean hasAdminSignedIn(UUID workspaceId);

    /** Email of one Account. Throws for an unknown Account; the exception carries no Account data. */
    String accountEmail(UUID workspaceId, UUID accountId);

    /** Sign-in activity of the Workspace's Accounts, of every status. */
    SignInActivity signInActivity(UUID workspaceId, Instant since);
}
