package vn.tsolve.tracker.service;

import java.time.Instant;

/**
 * Status changes of an Issue seen by jira-app's "issue updated" webhook, with the Workspace bound (TR3, STORY-019).
 * Neither method throws into the webhook: failures are logged, and a failed hand-over is retried by a job.
 */
public interface IssueStatusChanges {

    /**
     * The Issue moved into the Done category: its unused answer links expire (TR3), then "issue closed" is published
     * with CLOSED_IN_JIRA and no bestTicketId, whoever made the move (AC-019.7). No outcome or timeline is changed.
     */
    void movedIntoDone(String issueKey, Instant at);

    /**
     * The Issue moved out of the Done category: recorded as REOPENED and handed to a Resolver when T-Solve closed it
     * within Z days, then "issue reopened" is published with wrongSuggestion true only for a Solved answer
     * (AC-019.2, AC-019.3). Otherwise nothing is recorded or handed over, but "issue reopened" is published with
     * wrongSuggestion false (AC-019.6), also when the lookup or the recording fails (AC-019.8). A failed hand-over
     * defers the eligible reopen's event to the follow-up job (AC-019.9).
     */
    void movedOutOfDone(String issueKey, Instant at);
}
