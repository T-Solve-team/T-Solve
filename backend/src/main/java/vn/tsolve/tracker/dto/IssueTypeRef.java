package vn.tsolve.tracker.dto;

/** The issue type of a Jira issue as far as Issue Assist needs it (project-integration AC-022.10). */
public record IssueTypeRef(String id, boolean subtask, Integer hierarchyLevel) {

    /**
     * The default of project-integration P19: every type at Jira's standard level, so no Epic (or a higher level) and
     * no Sub-task. A type without a level counts as standard.
     */
    public boolean standard() {
        return !subtask && (hierarchyLevel == null || hierarchyLevel == 0);
    }
}
