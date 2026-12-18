package vn.tsolve.tracker.event;

/**
 * Published after an Issue T-Solve closed was moved out of Done in Jira within Z days (AC-019.2). {@code
 * wrongSuggestion} is true only when the Reporter had answered Solved (AC-019.3). Triage marks the issue open again.
 */
public record IssueReopenedEvent(String issueKey, boolean wrongSuggestion) {}
