package vn.tsolve.console.dto;

import java.time.Instant;
import java.util.List;

/** The Workspace load table (STORY-007); {@code loadAvailable} is false when Prometheus could not be read. */
public record WorkspaceLoadList(
        boolean loadAvailable, Instant updatedAt, int refreshSeconds, List<WorkspaceLoadRow> rows) {}
