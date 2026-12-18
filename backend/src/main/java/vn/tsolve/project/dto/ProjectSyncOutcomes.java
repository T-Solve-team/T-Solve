package vn.tsolve.project.dto;

import java.time.Instant;

/**
 * End time of the last Department pass that decided every Department and of the last one that ended as AC-015.4; null
 * when there is none (AC-015.9, AC-015.10).
 */
public record ProjectSyncOutcomes(Instant lastSuccessAt, Instant lastFailureAt) {}
