package vn.tsolve.tracker.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.ExpectedCount;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import vn.tsolve.tracker.dto.JiraAccount;
import vn.tsolve.tracker.exception.JiraRejectedException;
import vn.tsolve.tracker.exception.JiraUnavailableException;

/** AC-023.2: the Jira assignee and open-issue reads of auto-assign (STORY-023). */
class JiraClientAutoAssignTest {

    private static final String CLOUD_ID = "1324a887-45db-1bf4-1e99-ef0ff456d421";
    private static final JiraAccount ACCOUNT = new JiraAccount("https://acme.atlassian.net", CLOUD_ID, "secret-token");
    private static final String SEARCH_URL = "https://api.atlassian.com/ex/jira/" + CLOUD_ID + "/rest/api/3/search/jql";
    private static final String BULK_FETCH_URL =
            "https://api.atlassian.com/ex/jira/" + CLOUD_ID + "/rest/api/3/issue/bulkfetch";

    private MockRestServiceServer jira;
    private JiraClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        jira = MockRestServiceServer.bindTo(builder).build();
        client = new JiraClient(builder);
    }

    @Test
    void readsTheAssigneesOfTheGivenIssuesInOneBulkFetch_AC_023_2() {
        jira.expect(ExpectedCount.once(), requestTo(BULK_FETCH_URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer secret-token"))
                .andExpect(jsonPath("$.issueIdsOrKeys", contains("SUP-1", "SUP-2", "SUP-3")))
                .andExpect(jsonPath("$.fields[0]").value("assignee"))
                .andRespond(withSuccess("""
                        {"issues": [
                          {"key": "SUP-1", "fields": {"assignee": {"accountId": "acc-an"}}},
                          {"key": "SUP-2", "fields": {"assignee": null}},
                          {"key": "SUP-3", "fields": {"assignee": {"accountId": "acc-binh"}}}
                        ], "issueErrors": []}
                        """, MediaType.APPLICATION_JSON));

        Map<String, String> assignees = client.assignees(ACCOUNT, List.of("SUP-1", "SUP-2", "SUP-3"));

        assertThat(assignees).containsExactlyInAnyOrderEntriesOf(Map.of("SUP-1", "acc-an", "SUP-3", "acc-binh"));
        jira.verify();
    }

    @Test
    void leavesOutKeysJiraCannotReturn_AC_023_2() {
        jira.expect(ExpectedCount.once(), requestTo(BULK_FETCH_URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(jsonPath("$.issueIdsOrKeys", contains("SUP-1", "SUP-2")))
                .andExpect(jsonPath("$.fields[0]").value("assignee"))
                .andRespond(withSuccess("""
                        {"issues": [
                          {"key": "SUP-1", "fields": {"assignee": {"accountId": "acc-an"}}}
                        ], "issueErrors": [
                          {"issueIdOrKey": "SUP-2", "errorCollection": {
                            "errorMessages": ["Issue does not exist or you do not have permission to see it."]
                          }}
                        ]}
                        """, MediaType.APPLICATION_JSON));

        assertThat(client.assignees(ACCOUNT, List.of("SUP-1", "SUP-2")))
                .containsExactlyInAnyOrderEntriesOf(Map.of("SUP-1", "acc-an"));
        jira.verify();
    }

    @Test
    void dropsIssueKeysThatCouldBreakTheQuery_AC_023_2() {
        jira.expect(requestTo(BULK_FETCH_URL))
                .andExpect(jsonPath("$.issueIdsOrKeys", contains("SUP-1")))
                .andExpect(jsonPath("$.fields[0]").value("assignee"))
                .andRespond(withSuccess("{\"issues\": [], \"issueErrors\": []}", MediaType.APPLICATION_JSON));

        assertThat(client.assignees(ACCOUNT, List.of("SUP-1", "SUP-2\") OR (1=1", " ")))
                .isEmpty();
        jira.verify();
    }

    @Test
    void asksNothingWithoutIssueKeys_AC_023_2() {
        assertThat(client.assignees(ACCOUNT, List.of())).isEmpty();
        assertThat(client.assignees(ACCOUNT, List.of("not a key"))).isEmpty();
        jira.verify();
    }

    @Test
    void countsOpenIssuesPerAssigneeAcrossPages_AC_023_2() {
        jira.expect(requestTo(SEARCH_URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer secret-token"))
                .andExpect(jsonPath("$.jql")
                        .value("project = \"SUP\" AND assignee in (\"acc-an\", \"acc-binh\")"
                                + " AND statusCategory != Done"))
                .andExpect(jsonPath("$.nextPageToken").doesNotExist())
                .andRespond(withSuccess("""
                        {"issues": [
                          {"key": "SUP-7", "fields": {"assignee": {"accountId": "acc-an"}}},
                          {"key": "SUP-8", "fields": {"assignee": {"accountId": "acc-an"}}}
                        ], "nextPageToken": "page-2", "isLast": false}
                        """, MediaType.APPLICATION_JSON));
        jira.expect(requestTo(SEARCH_URL))
                .andExpect(jsonPath("$.nextPageToken").value("page-2"))
                .andRespond(withSuccess("""
                        {"issues": [
                          {"key": "SUP-9", "fields": {"assignee": {"accountId": "acc-binh"}}}
                        ], "isLast": true}
                        """, MediaType.APPLICATION_JSON));

        Map<String, Integer> counts = client.openIssueCounts(ACCOUNT, "SUP", List.of("acc-an", "acc-binh"));

        assertThat(counts).containsExactlyInAnyOrderEntriesOf(Map.of("acc-an", 2, "acc-binh", 1));
        jira.verify();
    }

    @Test
    void readsAtMostFivePagesOfOpenIssues_AC_023_2() {
        jira.expect(ExpectedCount.times(5), requestTo(SEARCH_URL))
                .andRespond(withSuccess("""
                        {"issues": [{"key": "SUP-1", "fields": {"assignee": {"accountId": "acc-an"}}}],
                         "nextPageToken": "more", "isLast": false}
                        """, MediaType.APPLICATION_JSON));

        assertThat(client.openIssueCounts(ACCOUNT, "SUP", List.of("acc-an"))).containsEntry("acc-an", 5);
        jira.verify();
    }

    @Test
    void asksNothingWithoutAProjectOrAssignees_AC_023_2() {
        assertThat(client.openIssueCounts(ACCOUNT, "SUP", List.of())).isEmpty();
        assertThat(client.openIssueCounts(ACCOUNT, "SUP\" OR project = \"X", List.of("acc-an")))
                .isEmpty();
        assertThat(client.openIssueCounts(ACCOUNT, "SUP", List.of("acc\" OR 1=1")))
                .isEmpty();
        jira.verify();
    }

    @Test
    void throwsUnavailableOnAServerError_AC_023_2() {
        jira.expect(requestTo(BULK_FETCH_URL)).andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));

        assertThatThrownBy(() -> client.assignees(ACCOUNT, List.of("SUP-1")))
                .isInstanceOf(JiraUnavailableException.class);
    }

    @Test
    void throwsUnavailableOnAnEmptyAssigneeResponse_AC_023_2() {
        jira.expect(requestTo(BULK_FETCH_URL)).andRespond(withSuccess());

        assertThatThrownBy(() -> client.assignees(ACCOUNT, List.of("SUP-1")))
                .isInstanceOf(JiraUnavailableException.class);
        jira.verify();
    }

    @Test
    void throwsRejectedOnAClientError_AC_023_2() {
        jira.expect(requestTo(SEARCH_URL)).andRespond(withStatus(HttpStatus.BAD_REQUEST));

        assertThatThrownBy(() -> client.openIssueCounts(ACCOUNT, "SUP", List.of("acc-an")))
                .isInstanceOf(JiraRejectedException.class);
    }
}
