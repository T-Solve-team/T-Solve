package vn.tsolve.platform.service;

import java.util.UUID;

/**
 * Port declared by {@code platform} and implemented by {@code identity}, always called inside
 * {@code TenantContext.runIn(workspaceId)}.
 */
public interface FirstAdminCreator {

    /** Creates the first Admin Account, Active with the role Admin, and returns its id (platform AC-013.14). */
    UUID createFirstAdmin(UUID workspaceId, String email);

    /**
     * Whether the Account has completed at least one sign-in (platform AC-013.29; identity AC-010.9). Throws when no
     * Workspace is bound, the bound one is not {@code workspaceId}, or the Account does not exist (AC-010.10).
     */
    boolean hasSignedIn(UUID workspaceId, UUID accountId);
}
