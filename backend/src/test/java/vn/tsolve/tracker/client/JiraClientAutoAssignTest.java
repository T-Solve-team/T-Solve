package vn.tsolve.tracker.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.ExpectedCount;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import vn.tsolve.tracker.dto.JiraAccount;
import vn.tsolve.tracker.dto.TrackerUrgencyFields;
import vn.tsolve.tracker.exception.JiraRejectedException;
import vn.tsolve.tracker.exception.JiraUnavailableException;

/** AC-023.2: the Jira assignee and open-issue reads of auto-assign (STORY-023). */
class JiraClientAutoAssignTest {

    private static final String CLOUD_ID = "1324a887-45db-1bf4-1e99-ef0ff456d421";
    private static final JiraAccount ACCOUNT = new JiraAccount("https://acme.atlassian.net", CLOUD_ID, "secret-token");
    private static final String SEARCH_URL = "https://api.atlassian.com/ex/jira/" + CLOUD_ID + "/rest/api/3/search/jql";
    private static final String BULK_FETCH_URL =
            "https://api.atlassian.com/ex/jira/" + CLOUD_ID + "/rest/api/3/issue/bulkfetch";

    private static final String FIELD_URL = "https://api.atlassian.com/ex/jira/" + CLOUD_ID + "/rest/api/3/field";
    private static final String ISSUE_URL =
            "https://api.atlassian.com/ex/jira/" + CLOUD_ID + "/rest/api/3/issue/SUP-99?fields=";
    private static final String SLA_FIELD = "customfield_10052";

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
    void readsTheUrgencyFieldsOfOpenIssuesAcrossPages_AC_023_2() {
        jira.expect(requestTo(SEARCH_URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer secret-token"))
                .andExpect(jsonPath("$.jql")
                        .value("project = \"SUP\" AND assignee in (\"acc-an\", \"acc-binh\")"
                                + " AND statusCategory != Done"))
                .andExpect(jsonPath("$.fields", contains("assignee", "priority", "duedate", SLA_FIELD)))
                .andExpect(jsonPath("$.nextPageToken").doesNotExist())
                .andRespond(withSuccess("""
                        {"issues": [
                          {"key": "SUP-7", "fields": {"assignee": {"accountId": "acc-an"},
                            "priority": {"name": "High"}, "duedate": "2026-12-31",
                            "customfield_10052": {"ongoingCycle": {
                              "breachTime": {"epochMillis": 1798423200000}, "breached": false, "paused": false}}}},
                          {"key": "SUP-8", "fields": {"assignee": null}}
                        ], "nextPageToken": "page-2", "isLast": false}
                        """, MediaType.APPLICATION_JSON));
        jira.expect(requestTo(SEARCH_URL))
                .andExpect(jsonPath("$.nextPageToken").value("page-2"))
                .andRespond(withSuccess("""
                        {"issues": [
                          {"key": "SUP-9", "fields": {"assignee": {"accountId": "acc-binh"}, "priority": null,
                            "duedate": null, "customfield_10052": null}}
                        ], "isLast": true}
                        """, MediaType.APPLICATION_JSON));

        assertThat(client.openIssues(ACCOUNT, "SUP", List.of("acc-an", "acc-binh"), SLA_FIELD))
                .containsExactly(
                        new TrackerUrgencyFields(
                                "acc-an", "High", LocalDate.of(2026, 12, 31), Instant.ofEpochMilli(1798423200000L)),
                        new TrackerUrgencyFields("acc-binh", null, null, null));
        jira.verify();
    }

    @Test
    void readsAtMostFivePagesOfOpenIssues_AC_023_2() {
        jira.expect(ExpectedCount.times(5), requestTo(SEARCH_URL))
                .andExpect(jsonPath("$.fields", contains("assignee", "priority", "duedate")))
                .andRespond(withSuccess("""
                        {"issues": [{"key": "SUP-1", "fields": {"assignee": {"accountId": "acc-an"}}}],
                         "nextPageToken": "more", "isLast": false}
                        """, MediaType.APPLICATION_JSON));

        assertThat(client.openIssues(ACCOUNT, "SUP", List.of("acc-an"), null)).hasSize(5);
        jira.verify();
    }

    @Test
    void asksNothingWithoutAProjectOrAssignees_AC_023_2() {
        assertThat(client.openIssues(ACCOUNT, "SUP", List.of(), null)).isEmpty();
        assertThat(client.openIssues(ACCOUNT, "SUP\" OR project = \"X", List.of("acc-an"), null))
                .isEmpty();
        assertThat(client.openIssues(ACCOUNT, "SUP", List.of("acc\" OR 1=1"), null))
                .isEmpty();
        jira.verify();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "{\"completedCycles\": []}",
                "{\"ongoingCycle\": {\"paused\": true, \"breachTime\": {\"epochMillis\": 1798423200000}}}",
                "{\"ongoingCycle\": {\"paused\": false}}",
                "null"
            })
    void takesNoSlaFromAPausedCompletedOrMissingCycle_AC_023_13(String sla) {
        jira.expect(requestTo(startsWith(ISSUE_URL)))
                .andExpect(method(HttpMethod.GET))
                .andExpect(requestTo(containsString(SLA_FIELD)))
                .andRespond(withSuccess(
                        "{\"fields\": {\"priority\": {\"name\": \"Low\"}, \"duedate\": \"soon\", \"" + SLA_FIELD
                                + "\": " + sla + "}}",
                        MediaType.APPLICATION_JSON));

        assertThat(client.urgencyFields(ACCOUNT, "SUP-99", SLA_FIELD))
                .isEqualTo(new TrackerUrgencyFields(null, "Low", null, null));
        jira.verify();
    }

    @Test
    void findsTheResolutionSlaFieldByTypeAndOriginalName_AC_023_13() {
        jira.expect(requestTo(FIELD_URL)).andRespond(withSuccess("""
                [{"id": "resolution", "name": "Resolution", "schema": {"system": "resolution"}},
                 {"id": "customfield_10001", "name": "Time to resolution", "schema": {"custom": "acme:text"}},
                 {"id": "customfield_10051", "name": "Time to first response",
                  "schema": {"custom": "com.atlassian.servicedesk:sd-sla-field"}},
                 {"id": "customfield_10052", "name": "Thời gian xử lý", "untranslatedName": "Time to resolution",
                  "schema": {"custom": "com.atlassian.servicedesk:sd-sla-field"}}]
                """, MediaType.APPLICATION_JSON));

        assertThat(client.resolutionSlaField(ACCOUNT)).contains(SLA_FIELD);
        jira.verify();
    }

    @Test
    void findsNoSlaFieldOnASiteWithoutServiceManagement_AC_023_17() {
        jira.expect(requestTo(FIELD_URL))
                .andRespond(withSuccess("[{\"id\": \"duedate\", \"name\": \"Due date\"}]", MediaType.APPLICATION_JSON));

        assertThat(client.resolutionSlaField(ACCOUNT)).isEmpty();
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

        assertThatThrownBy(() -> client.openIssues(ACCOUNT, "SUP", List.of("acc-an"), null))
                .isInstanceOf(JiraRejectedException.class);
    }
}
