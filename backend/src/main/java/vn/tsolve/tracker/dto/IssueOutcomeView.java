package vn.tsolve.tracker.dto;

import java.time.Instant;
import java.util.UUID;

public record IssueOutcomeView(
        IssueOutcome outcome, UUID resolverId, String resolverName, String duplicateDecision, Instant closedAt) {}
