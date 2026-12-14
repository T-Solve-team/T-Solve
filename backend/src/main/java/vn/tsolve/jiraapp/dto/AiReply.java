package vn.tsolve.jiraapp.dto;

import java.time.Instant;

/** The Automatic comment T-Solve posted on the issue (jira-app AC-015.2); {@code source} null = restricted (AC-015.4). */
public record AiReply(Instant commentedAt, String commentId, int confidence, SourceSolution source) {}
