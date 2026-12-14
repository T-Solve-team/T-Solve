package vn.tsolve.tracker.service;

import java.time.Instant;

/**
 * Status changes of an Issue seen by jira-app's "issue updated" webhook, with the Workspace bound (TR3, STORY-019).
 * Neither method throws into the webhook: failures are logged, and a hand-over Jira cannot reach is retried by a job.
 */
public interface IssueStatusChanges {

    /** The Issue moved into the Done category: its unused answer links expire (TR3). */
    void movedIntoDone(String issueKey, Instant at);

    /**
     * The Issue moved out of the Done category: recorded as REOPENED and handed to a Resolver when T-Solve closed it
     * within Z days (AC-019.2, AC-019.3); otherwise nothing (AC-019.6).
     */
    void movedOutOfDone(String issueKey, Instant at);
}
