package vn.tsolve.tracker.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import vn.tsolve.tracker.dto.JiraAccount;
import vn.tsolve.tracker.dto.TrackerIssueType;
import vn.tsolve.tracker.exception.JiraUnavailableException;

/** STORY-013: the issue types of a Jira project, read as the T-Solve Jira App. */
class JiraClientIssueTypesTest {

    private static final String CLOUD_ID = "1324a887-45db-1bf4-1e99-ef0ff456d421";
    private static final JiraAccount ACCOUNT = new JiraAccount("https://acme.atlassian.net", CLOUD_ID, "app-token");
    private static final String PROJECT = "https://api.atlassian.com/ex/jira/" + CLOUD_ID + "/rest/api/3/project/DP";

    private MockRestServiceServer jira;
    private JiraClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        jira = MockRestServiceServer.bindTo(builder).build();
        client = new JiraClient(builder);
    }

    @Test
    void readsTheIssueTypesInJirasOrder_AC_013_14() {
        jira.expect(requestTo(PROJECT))
                .andExpect(header("Authorization", "Bearer app-token"))
                .andRespond(withSuccess("""
                    {"key": "DP", "issueTypes": [
                      {"id": "10015", "name": "Task", "subtask": false, "hierarchyLevel": 0},
                      {"id": "10000", "name": "Epic", "subtask": false, "hierarchyLevel": 1},
                      {"id": "10016", "name": "Sub-task", "subtask": true, "hierarchyLevel": -1},
                      {"id": "10020", "name": "Question", "hierarchyLevel": "high"}
                    ]}
                    """, MediaType.APPLICATION_JSON));

        assertThat(client.projectIssueTypes(ACCOUNT, "DP"))
                .containsExactly(
                        new TrackerIssueType("10015", "Task", false, 0),
                        new TrackerIssueType("10000", "Epic", false, 1),
                        new TrackerIssueType("10016", "Sub-task", true, -1),
                        new TrackerIssueType("10020", "Question", false, null));
        jira.verify();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "{\"key\": \"DP\"}",
                "{\"key\": \"DP\", \"issueTypes\": [{\"name\": \"Task\"}]}",
                "{\"key\": \"DP\", \"issueTypes\": [{\"id\": \"10015\", \"name\": \" \"}]}"
            })
    void reportsAnUnreadableAnswerAsUnavailable_AC_013_15(String body) {
        jira.expect(requestTo(PROJECT)).andRespond(withSuccess(body, MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.projectIssueTypes(ACCOUNT, "DP")).isInstanceOf(JiraUnavailableException.class);
    }
}
