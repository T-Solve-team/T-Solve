package vn.tsolve.tracker.dto;

import java.time.Instant;

public record IssueTimelineEntry(
        String type,
        Instant at,
        String actorName,
        String reason,
        String resolverName,
        String previousResolverName,
        String text) {}
