package vn.tsolve.common.event;

import java.util.UUID;

/**
 * Published by identity after a Jira synchronisation run commits and consumed by project-integration (design W3,
 * AC-015.1, AC-020.3). Keeping this record in {@code common} avoids a dependency between the two modules.
 */
public record JiraSyncFinished(UUID workspaceId, UUID runId) {}
