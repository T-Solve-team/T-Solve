package vn.tsolve.jiraapp.client;

import java.util.Optional;
import vn.tsolve.tracker.dto.JiraAccount;

/** Reads who reported an issue and in which Jira project, with the Workspace's app token (jira-app AC-010.21). */
public interface JiraIssueRefClient {

    /** The issue's key, project key and reporter; empty when Jira cannot tell. Never throws. */
    Optional<IssueRef> find(JiraAccount account, String issueId);

    record IssueRef(String key, String projectKey, String reporterAccountId) {}
}
