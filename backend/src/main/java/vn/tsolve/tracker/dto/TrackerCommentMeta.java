package vn.tsolve.tracker.dto;

import java.time.Instant;

/**
 * Metadata of a Jira issue comment needed for countdown checks (STORY-018, AC-021.7). The comment body is never
 * carried here.
 */
public record TrackerCommentMeta(String authorAccountId, Instant created) {}
