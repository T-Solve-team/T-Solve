package vn.tsolve.tracker.service;

import java.util.UUID;
import vn.tsolve.tracker.dto.IssueAnswerView;

/** The Reporter's answer from the public answer page (STORY-017). */
public interface IssueAnswerService {

    /**
     * Records the answer of a token as the page opens (AC-017.1, AC-017.2), or shows the earlier one (AC-017.4).
     * Throws {@code IssueAnswerException} for an unknown token (404) or when Jira cannot be read first (503).
     */
    IssueAnswerView answer(String rawToken);

    /**
     * Closes the Issue after Solved or hands it over after Not solved, once the answer is recorded; run again by the
     * follow-up job when Jira was unavailable (edge row 112). Does nothing for an Issue already finished.
     */
    void finish(UUID suggestionId);
}
