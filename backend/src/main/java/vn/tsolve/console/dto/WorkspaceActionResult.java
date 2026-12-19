package vn.tsolve.console.dto;

import vn.tsolve.platform.dto.WorkspaceStatus;

public record WorkspaceActionResult(WorkspaceStatus status, int version, boolean emailQueued) {}
