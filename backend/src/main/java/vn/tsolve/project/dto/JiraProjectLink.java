package vn.tsolve.project.dto;

/** Whether a Jira project is already in T-Solve, from the caller's point of view (AC-012.2). */
public enum JiraProjectLink {
    /** No Project of the bound Workspace holds the key. */
    AVAILABLE,
    /** A Removed Project of the caller's Department that the caller may reconnect. */
    REMOVED,
    /** An Active Project of the caller's Department. */
    THIS_DEPARTMENT,
    /** Any other Project holding the key; which Department is not said (AC-012.3). */
    LINKED
}
