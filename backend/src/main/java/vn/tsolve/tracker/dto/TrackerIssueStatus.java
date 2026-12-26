package vn.tsolve.tracker.dto;

/** The status, assignee and summary of a Jira issue now (AC-024.6); {@code assigneeAccountId} may be null. */
public record TrackerIssueStatus(
        String summary, String statusId, String statusName, String statusCategory, String assigneeAccountId) {}
