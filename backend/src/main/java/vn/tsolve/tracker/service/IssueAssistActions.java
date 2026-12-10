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

    /**
     * Confirms a Possible duplicate by creating a Jira Duplicate link from {@code issueKey} to {@code duplicateOfKey},
     * marking the duplicate decision {@code CONFIRMED} and recording {@code DUPLICATE_LINKED} without posting an
     * Automatic comment (AC-020.1, AC-020.3). Throws {@code IllegalArgumentException} for invalid or identical keys,
     * and {@code IssueAssistActionException} when the issue is unknown, the Duplicate link type is missing, or Jira
     * refuses or is unavailable.
     */
    void confirmDuplicate(String issueKey, String duplicateOfKey);
}
