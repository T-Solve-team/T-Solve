package vn.tsolve.identity.dto;

import java.time.Instant;

/** End time of the latest SUCCEEDED and the latest FAILED users synchronisation run; null when there is none. */
public record JiraSyncOutcomes(Instant lastSuccessAt, Instant lastFailureAt) {}
