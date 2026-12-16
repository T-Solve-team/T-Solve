package vn.tsolve.platform.dto;

import java.util.UUID;

/** Published after the commit that set a Workspace back to Active (AC-013.8). */
public record WorkspaceReactivated(UUID workspaceId) {}
