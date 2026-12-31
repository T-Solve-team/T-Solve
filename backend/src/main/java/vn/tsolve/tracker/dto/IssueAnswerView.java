package vn.tsolve.tracker.dto;

/**
 * What the answer page shows (AC-017.3, AC-017.4): the Issue key and summary, the answer ({@code null} when the Issue
 * closed with none), whether this request recorded it, whether a Not solved reason may still be sent, and whether T-Solve
 * closed the Issue with it ({@code false} when a person has to close it, AC-017.6).
 */
public record IssueAnswerView(
        String issueKey, String summary, AnswerKind answer, boolean recorded, boolean reasonAllowed, boolean closed) {}
