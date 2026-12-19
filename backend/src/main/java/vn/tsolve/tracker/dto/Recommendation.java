package vn.tsolve.tracker.dto;

import java.util.UUID;

/** The Resolver auto-assign picked for an Issue and their score (STORY-023, AC-023.3). */
public record Recommendation(UUID resolverId, String jiraAccountId, double score) {}
