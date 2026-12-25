package vn.tsolve.tracker.event;

/**
 * Published in a transaction after an Issue T-Solve closed was moved out of Done in Jira within Z days and handed
 * over (AC-019.2). For that path, {@code wrongSuggestion} is true only when the Reporter had answered Solved
 * (AC-019.3); an unavailable Jira defers publication to the follow-up job. Every other move out of Done publishes
 * with wrongSuggestion false, recording nothing and handing over to no one (AC-019.6). Triage marks the issue open
 * again; after-commit listeners must be idempotent.
 */
public record IssueReopenedEvent(String issueKey, boolean wrongSuggestion) {}
