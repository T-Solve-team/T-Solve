package vn.tsolve.tracker.dto;

import java.time.Instant;

/** An {@code assignee} changelog entry of a Jira issue (STORY-018, OD5). */
public record TrackerAssigneeChange(String authorAccountId, Instant created) {}
