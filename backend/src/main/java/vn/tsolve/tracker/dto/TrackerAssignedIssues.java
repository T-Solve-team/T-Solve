package vn.tsolve.tracker.dto;

import java.time.Instant;
import java.util.List;

/**
 * Issues assigned to one Jira account, last updated first (AC-024.1).
 *
 * @param truncated Jira has more matching issues than were read (AC-024.2)
 */
public record TrackerAssignedIssues(List<Issue> issues, boolean truncated) {

    /** {@code priority} is null when the project does not use priorities. */
    public record Issue(
            String key,
            String summary,
            String projectKey,
            String projectName,
            String priority,
            String statusName,
            String statusCategory,
            Instant updatedAt) {}
}
