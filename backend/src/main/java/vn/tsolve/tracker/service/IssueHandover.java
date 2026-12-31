package vn.tsolve.tracker.service;

import vn.tsolve.tracker.dto.HandoverResult;
import vn.tsolve.tracker.dto.IssueOutcome;

public interface IssueHandover {

    /**
     * Hands an Issue to a Resolver (AC-021.1, AC-021.2, AC-021.5): keeps the current Jira assignee, else assigns the
     * Project's default Resolver in Jira, else leaves it unassigned and notifies every Resolver of the Project.
     * {@code outcome} may be {@code null} to keep the current stored outcome. Throws {@code JiraUnavailableException}
     * without recording anything when Jira cannot be reached or is temporarily unavailable so callers can retry.
     */
    default HandoverResult handOver(String issueKey, IssueOutcome outcome, String cause) {
        return handOver(issueKey, outcome, cause, null);
    }

    /** The same, with {@code notice}: what the Resolver has to do, shown in the notification (AC-017.8). */
    HandoverResult handOver(String issueKey, IssueOutcome outcome, String cause, String notice);
}
