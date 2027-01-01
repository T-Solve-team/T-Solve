package vn.tsolve.tracker.dto;

/** One issue type of a Jira project (AC-013.14); {@code hierarchyLevel} is {@code null} when Jira sends none. */
public record TrackerIssueType(String id, String name, boolean subtask, Integer hierarchyLevel) {

    public IssueTypeRef ref() {
        return new IssueTypeRef(id, subtask, hierarchyLevel);
    }
}
