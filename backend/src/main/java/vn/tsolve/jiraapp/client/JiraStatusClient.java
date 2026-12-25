package vn.tsolve.jiraapp.client;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.Optional;
import vn.tsolve.tracker.dto.JiraAccount;

/** Reads from Jira, with the Workspace's app token, what the issue-updated event does not carry (jira-app AC-005.7). */
public interface JiraStatusClient {

    /** The status category key of the status ({@code done} for Done); empty when Jira cannot tell. Never throws. */
    Optional<String> categoryOf(JiraAccount account, String statusId);

    /** The issue's description (ADF); empty when it has none or Jira cannot tell. Never throws. */
    Optional<JsonNode> descriptionOf(JiraAccount account, String issueKey);
}
