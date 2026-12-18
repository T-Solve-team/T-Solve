package vn.tsolve.jiraapp.dto;

import java.util.UUID;

/** The Solution the AI reply came from (jira-app AC-015.2, AC-015.3); {@code ticketUrl} null without a site address. */
public record SourceSolution(UUID id, String title, String ticketUrl, boolean needsUpdate) {}
