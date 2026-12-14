package vn.tsolve.platform.service;

import vn.tsolve.platform.dto.WorkspaceSummary;

/**
 * Provisioning entry point for creating Workspaces (STORY-013). Only the Platform Console, the {@code ops} runner and
 * the demo seed may call it (AC-013.20, AC-004.28).
 */
public interface WorkspaceProvisioning {

    WorkspaceSummary create(String siteName, String adminEmail, String googleDomain, String companyName);
}
