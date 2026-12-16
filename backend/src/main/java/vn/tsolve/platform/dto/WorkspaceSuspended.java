package vn.tsolve.platform.dto;

import java.util.UUID;

/** Published after the commit that set a Workspace to Suspended (AC-013.7). */
public record WorkspaceSuspended(UUID workspaceId) {}
