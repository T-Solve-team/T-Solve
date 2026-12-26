package vn.tsolve.tracker.dto;

/** One visible Jira project. Both category fields are null when it has no category (AC-015.1). */
public record TrackerProjectRef(String key, String name, String categoryId, String categoryName) {}
