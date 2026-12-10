package vn.tsolve.tracker.service;

import java.util.UUID;

public interface IssueAssistActions {

    /**
     * Reassigns the Issue's Resolver on behalf of a Project Manager of the Issue's Project (AC-021.3, AC-021.4,
     * AC-021.5). Sets the Jira assignee outside any transaction, records {@code REASSIGNED} with the acting Project
     * Manager, the previous Resolver and the new Resolver, and throws {@code IssueAssistActionException} when the issue
     * is unknown, the caller or target lacks the required Project role, or Jira is unavailable.
     */
    void reassign(String issueKey, UUID actorAccountId, UUID resolverAccountId);
}
