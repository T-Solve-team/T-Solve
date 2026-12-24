package vn.tsolve.tracker.service;

import java.util.UUID;
import vn.tsolve.tracker.dto.AnswerKind;
import vn.tsolve.tracker.dto.IssueAnswerPreview;
import vn.tsolve.tracker.dto.IssueAnswerView;

/** The Reporter's answer from the Issue Panel (STORY-010) or public answer page (STORY-017). */
public interface IssueAnswerService {

    /** Whether to show the question to this Jira account in the current Workspace. */
    boolean canAnswerFromPanel(String issueKey, String accountId);

    /** Checks the current Jira Reporter and records one answer across both channels. */
    void answerFromPanel(String issueKey, String accountId, AnswerKind answer);

    /**
     * What a link stands for, recording nothing, so that opening it (or a mail scanner opening it) never closes an
     * Issue (AC-017.3). Throws {@code IssueAnswerException} for an unknown token (404).
     */
    IssueAnswerPreview preview(String rawToken);

    /**
     * Records the answer of a token when the Reporter confirms it (AC-017.1, AC-017.2), or shows the earlier one (AC-017.4).
     * Throws {@code IssueAnswerException} for an unknown token (404) or when Jira cannot be read first (503).
     */
    IssueAnswerView answer(String rawToken);

    /**
     * Adds the Reporter's one-line reason after Not solved to the timeline and posts it on the Issue (AC-017.3). Throws
     * {@code IssueAnswerException}: 404 unknown token, 409 for a Solved or unused token or a second reason, 400 for
     * an empty or too long text.
     */
    void reason(String rawToken, String text);

    /**
     * Closes the Issue after Solved or hands it over after Not solved, once the answer is recorded; run again by the
     * follow-up job when Jira was unavailable (edge row 112), which also posts a reason still missing on the Issue.
     * Does nothing for an Issue already finished.
     */
    void finish(UUID suggestionId);
}
