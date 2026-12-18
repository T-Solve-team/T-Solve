package vn.tsolve.tracker.dto;

/**
 * The fields of a Jira issue needed for hand-over and countdown checks (STORY-021, STORY-018). Any field absent or
 * null in Jira's response is {@code null}.
 */
public record TrackerIssueState(
        String statusCategoryKey,
        String priorityName,
        String assigneeAccountId,
        String reporterAccountId,
        String projectKey,
        String projectTypeKey) {}
