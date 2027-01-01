package vn.tsolve.platform.service;

import vn.tsolve.platform.dto.WorkspaceSummary;

/**
 * Provisioning entry point for creating Workspaces (STORY-013). Only the Platform Console, the {@code ops} runner and
 * the demo seed may call it (AC-013.20, AC-004.28).
 */
public interface WorkspaceProvisioning {

    WorkspaceSummary create(String siteName, String adminEmail, String googleDomain, String companyName);

    /** The same creation, reporting each step to {@code progress} (AC-013.33). */
    WorkspaceSummary create(
            String siteName, String adminEmail, String googleDomain, String companyName, ProvisioningProgress progress);

    /** Active to Suspended (AC-013.7); refuses an unknown site or one already Suspended with a rule on {@code siteName}. */
    void suspend(String siteName);

    /** Suspended to Active (AC-013.8); refuses an unknown site or one already Active with a rule on {@code siteName}. */
    void reactivate(String siteName);

    /** Queues the first Admin's invitation again (AC-013.27, AC-013.28). */
    void resendFirstAdminInvitation(String siteName);
}
