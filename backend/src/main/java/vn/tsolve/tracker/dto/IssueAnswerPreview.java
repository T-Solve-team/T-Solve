package vn.tsolve.tracker.dto;

/**
 * What the answer page shows before the Reporter confirms (AC-017.3). While {@code confirmable}, {@code answer} is the
 * one the link stands for and nothing is recorded; otherwise it is the earlier answer, {@code null} when there is none.
 */
public record IssueAnswerPreview(
        String issueKey, String summary, AnswerKind answer, boolean confirmable, boolean reasonAllowed) {}
