package vn.tsolve.ticket.entity;

import java.time.Instant;

/**
 * A comment of a Jira issue as it was at pull time, as plain text; author null when Jira gives none.
 * {@code automatic}: T-Solve's own Jira account wrote it, so the AI draft ignores it (ai AC-004.6). A snapshot stored
 * before BUG-676 has no such value and reads as false.
 */
public record IssueComment(String author, Instant created, String body, boolean automatic) {

    public IssueComment(String author, Instant created, String body) {
        this(author, created, body, false);
    }
}
