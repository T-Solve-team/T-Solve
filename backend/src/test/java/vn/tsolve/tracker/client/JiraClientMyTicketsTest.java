package vn.tsolve.tracker.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import vn.tsolve.tracker.dto.JiraAccount;
import vn.tsolve.tracker.dto.TrackerAssignedIssues;
import vn.tsolve.tracker.dto.TrackerIssueStatus;
import vn.tsolve.tracker.dto.TrackerTransition;
import vn.tsolve.tracker.exception.JiraUnavailableException;

/** The Jira reads of My Tickets (STORY-024). */
class JiraClientMyTicketsTest {

    private static final String CLOUD_ID = "1324a887-45db-1bf4-1e99-ef0ff456d421";
    private static final JiraAccount ACCOUNT = new JiraAccount("https://acme.atlassian.net", CLOUD_ID, "secret-token");
    private static final String BASE = "https://api.atlassian.com/ex/jira/" + CLOUD_ID + "/rest/api/3";

    private MockRestServiceServer jira;
    private JiraClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        jira = MockRestServiceServer.bindTo(builder).build();
        client = new JiraClient(builder);
    }

    @Test
    void searchesTheOpenIssuesOfTheAccountInItsProjects_AC_024_1() {
        jira.expect(requestTo(BASE + "/search/jql"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer secret-token"))
                .andExpect(jsonPath("$.jql")
                        .value("assignee = \"acc:1\" AND project in (\"SUP\", \"OPS\") AND statusCategory != Done"
                                + " ORDER BY updated DESC, key DESC"))
                .andExpect(jsonPath("$.maxResults").value(100))
                .andRespond(json("""
                        {"issues": [{"key": "SUP-1", "fields": {
                            "summary": "VPN drops",
                            "project": {"key": "SUP", "name": "Support"},
                            "priority": {"name": "High"},
                            "status": {"id": "3", "name": "In Progress", "statusCategory": {"key": "indeterminate"}},
                            "updated": "2026-12-20T18:00:00.000+0700"}},
                          {"key": "OPS-2", "fields": {
                            "summary": "Disk",
                            "project": {"key": "OPS", "name": "Operations"},
                            "priority": null,
                            "status": {"id": "1", "name": "To Do", "statusCategory": {"key": "new"}},
                            "updated": "2026-12-19T18:00:00.000+0700"}}], "isLast": true}
                        """));

        TrackerAssignedIssues found = client.assignedIssues(ACCOUNT, "acc:1", List.of("SUP", "OPS"), false);

        assertThat(found)
                .isEqualTo(new TrackerAssignedIssues(
                        List.of(
                                new TrackerAssignedIssues.Issue(
                                        "SUP-1",
                                        "VPN drops",
                                        "SUP",
                                        "Support",
                                        "High",
                                        "In Progress",
                                        "indeterminate",
                                        Instant.parse("2026-12-20T11:00:00Z")),
                                new TrackerAssignedIssues.Issue(
                                        "OPS-2",
                                        "Disk",
                                        "OPS",
                                        "Operations",
                                        null,
                                        "To Do",
                                        "new",
                                        Instant.parse("2026-12-19T11:00:00Z"))),
                        false));
    }

    @Test
    void includesDoneIssuesOnRequestAndTellsWhenTheListIsCut_AC_024_2() {
        jira.expect(requestTo(BASE + "/search/jql"))
                .andExpect(jsonPath("$.jql")
                        .value("assignee = \"acc\" AND project in (\"SUP\") ORDER BY updated DESC, key DESC"))
                .andRespond(json("{\"issues\": [], \"nextPageToken\": \"next\", \"isLast\": false}"));

        assertThat(client.assignedIssues(ACCOUNT, "acc", List.of("SUP"), true).truncated())
                .isTrue();
    }

    @Test
    void callsNothingForAValueThatCouldBreakOutOfTheJql_E134() {
        assertThat(client.assignedIssues(ACCOUNT, "x\" OR 1=1", List.of("SUP"), false)
                        .issues())
                .isEmpty();
        assertThat(client.assignedIssues(ACCOUNT, "acc", List.of("SUP\")"), false)
                        .issues())
                .isEmpty();
        jira.verify();
    }

    @Test
    void readsEveryTransitionAndMarksTheOnesThatNeedInput_AC_024_5_AC_024_8() {
        jira.expect(requestTo(BASE + "/issue/SUP-1/transitions?expand=transitions.fields"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(json("""
                        {"transitions": [
                          {"id": "11", "to": {"name": "To Do", "statusCategory": {"key": "new"}}, "fields": {}},
                          {"id": "21", "to": {"name": "Review", "statusCategory": {"key": "indeterminate"}},
                           "fields": {"a": {"required": false}, "b": {"required": true, "hasDefaultValue": true}}},
                          {"id": "31", "to": {"name": "Done", "statusCategory": {"key": "done"}},
                           "fields": {"resolution": {"required": true, "hasDefaultValue": false}}}]}
                        """));

        assertThat(client.transitions(ACCOUNT, "SUP-1"))
                .containsExactly(
                        new TrackerTransition("11", "To Do", "new", false),
                        new TrackerTransition("21", "Review", "indeterminate", false),
                        new TrackerTransition("31", "Done", "done", true));
    }

    @Test
    void readsTheStatusAndAssigneeOfAnIssue_AC_024_6() {
        jira.expect(requestTo(BASE + "/issue/SUP-1?fields=summary,status,assignee"))
                .andRespond(json("""
                        {"fields": {"summary": "VPN drops", "assignee": null,
                          "status": {"id": "3", "name": "Doing", "statusCategory": {"key": "indeterminate"}}}}
                        """));

        assertThat(client.issueStatus(ACCOUNT, "SUP-1"))
                .isEqualTo(new TrackerIssueStatus("VPN drops", "3", "Doing", "indeterminate", null));
    }

    @Test
    void treatsAnUnreadableAnswerAsUnavailable_AC_024_10() {
        jira.expect(requestTo(BASE + "/issue/SUP-1/transitions?expand=transitions.fields"))
                .andRespond(json("{}"));

        assertThatThrownBy(() -> client.transitions(ACCOUNT, "SUP-1")).isInstanceOf(JiraUnavailableException.class);
    }

    private static org.springframework.test.web.client.ResponseCreator json(String body) {
        return withSuccess(body, MediaType.APPLICATION_JSON);
    }
}
