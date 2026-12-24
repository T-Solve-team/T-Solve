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
     * and {@code IssueAssistActionException} when the issue is unknown, the duplicate is already decided or being
     * decided by somebody else, the Duplicate link type is missing, or Jira refuses or is unavailable.
     */
    void confirmDuplicate(String issueKey, String duplicateOfKey);

    /**
     * Dismisses a Possible duplicate by marking the duplicate decision {@code DISMISSED}, recording
     * {@code DUPLICATE_DISMISSED} once, and posting the Automatic comment through {@code AutomaticCommentPoster} when
     * the stored suggestion is eligible (AC-020.2). A repeated dismissal only posts a missing comment again.
     * Throws {@code IllegalArgumentException} for an invalid issue key, and {@code IssueAssistActionException} when
     * the issue is unknown, somebody else confirmed or is deciding the duplicate, or posting the Automatic comment
     * fails.
     */
    void dismissDuplicate(String issueKey);
}
