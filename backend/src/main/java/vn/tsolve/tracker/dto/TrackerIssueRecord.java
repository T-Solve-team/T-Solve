package vn.tsolve.tracker.dto;

import java.time.Instant;

/** An issue's times for the dashboard; {@code resolvedAt} and {@code reporterAccountId} are null when Jira has none. */
public record TrackerIssueRecord(
        String key,
        Instant createdAt,
        Instant resolvedAt,
        String statusCategory,
        Instant statusCategoryChangedAt,
        String reporterAccountId) {}
