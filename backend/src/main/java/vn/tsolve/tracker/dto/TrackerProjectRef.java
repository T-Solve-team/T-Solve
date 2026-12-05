package vn.tsolve.tracker.dto;

/** One Jira project the Workspace's Jira App can see: its key and name (STORY-015). */
public record TrackerProjectRef(String key, String name) {}
