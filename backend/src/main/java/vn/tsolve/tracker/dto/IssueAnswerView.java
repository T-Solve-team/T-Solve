package vn.tsolve.tracker.dto;

/**
 * What the answer page shows (AC-017.3, AC-017.4): the Issue key and summary, the answer ({@code null} when the Issue
 * closed with none), whether this request recorded it, and whether a Not solved reason may still be sent.
 */
public record IssueAnswerView(
        String issueKey, String summary, AnswerKind answer, boolean recorded, boolean reasonAllowed) {}
