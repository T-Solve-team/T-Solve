package vn.tsolve.tracker.dto;

/**
 * The canonical key, project, status, assignee and summary of a Jira issue now (AC-024.6, AC-024.7);
 * {@code assigneeAccountId} may be null.
 */
public record TrackerIssueStatus(
        String key,
        String projectKey,
        String summary,
        String statusId,
        String statusName,
        String statusCategory,
        String assigneeAccountId) {}
