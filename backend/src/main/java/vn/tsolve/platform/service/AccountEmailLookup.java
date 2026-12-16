package vn.tsolve.platform.service;

import java.util.UUID;

/**
 * Reads an Account's email for the first-Admin invitation (STORY-013, AC-013.17); identity implements it
 * (AC-010.11). A single method, so a test can pass a lambda.
 */
public interface AccountEmailLookup {

    /**
     * The email of the Account in the bound Workspace, whatever its status. Throws when no Workspace is bound, the
     * bound one is not {@code workspaceId}, or the Account does not exist; the exception carries no Account data.
     */
    String emailOf(UUID workspaceId, UUID accountId);
}
