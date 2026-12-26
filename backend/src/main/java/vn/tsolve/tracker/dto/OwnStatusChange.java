package vn.tsolve.tracker.dto;

/** A move into or out of Done that the assignee made on My Tickets (AC-024.12). */
public record OwnStatusChange(
        String cloudId,
        String issueKey,
        String summary,
        String assigneeAccountId,
        String fromStatusId,
        String toStatusCategory) {}
