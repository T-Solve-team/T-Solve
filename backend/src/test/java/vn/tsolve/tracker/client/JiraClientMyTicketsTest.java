package vn.tsolve.tracker.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withBadRequest;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withForbiddenRequest;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withResourceNotFound;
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
import vn.tsolve.tracker.exception.JiraRejectedException;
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
                .andExpect(jsonPath("$.fields[5]").value("assignee"))
                .andRespond(json("""
                        {"issues": [{"key": "SUP-1", "fields": {
                            "summary": "VPN drops", "assignee": {"accountId": "acc:1"},
                            "project": {"key": "SUP", "name": "Support"},
                            "priority": {"name": "High"},
                            "status": {"id": "3", "name": "In Progress", "statusCategory": {"key": "indeterminate"}},
                            "updated": "2026-12-20T18:00:00.000+0700"}},
                          {"key": "OPS-2", "fields": {
                            "summary": "Disk", "assignee": {"accountId": "acc:1"},
                            "project": {"key": "OPS", "name": "Operations"},
                            "priority": null,
                            "status": {"id": "1", "name": "To Do", "statusCategory": {"key": "new"}},
                            "updated": "2026-12-19T18:00:00.000+0700"}}], "isLast": true}
                        """));

        TrackerAssignedIssues found =
                client.assignedIssues(ACCOUNT, "acc:1", List.of("SUP", "OPS"), false, List.of(), null);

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
                        null));
    }

    @Test
    void includesDoneIssuesOnRequestAndTellsWhenTheListIsCut_AC_024_2() {
        jira.expect(requestTo(BASE + "/search/jql"))
                .andExpect(jsonPath("$.jql")
                        .value("assignee = \"acc\" AND project in (\"SUP\") ORDER BY updated DESC, key DESC"))
                .andRespond(json("{\"issues\": [], \"nextPageToken\": \"next\", \"isLast\": false}"));

        assertThat(client.assignedIssues(ACCOUNT, "acc", List.of("SUP"), true, List.of(), null)
                        .nextPageToken())
                .isEqualTo("next");
    }

    @Test
    void passesTheTokenAndOnlyNumericStatusIdsInJql_E145_AC_024_20() {
        jira.expect(requestTo(BASE + "/search/jql"))
                .andExpect(jsonPath("$.jql")
                        .value("assignee = \"acc\" AND project in (\"SUP\")"
                                + " AND statusCategory != Done AND status in (1, 2) ORDER BY updated DESC, key DESC"))
                .andExpect(jsonPath("$.nextPageToken").value("next!"))
                .andRespond(json("{\"issues\": [], \"nextPageToken\": \"ignored\", \"isLast\": true}"));

        assertThat(client.assignedIssues(
                                ACCOUNT,
                                "acc",
                                List.of("SUP"),
                                false,
                                List.of("1", "bad' OR 1=1", "2", "1", "12345678901234567890"),
                                "next!")
                        .nextPageToken())
                .isNull();
        jira.verify();
    }

    @Test
    void leavesOutOtherAssigneesUnassignedAndOtherProjectsWhateverTheToken_E144_AC_024_24() {
        jira.expect(requestTo(BASE + "/search/jql"))
                .andExpect(jsonPath("$.nextPageToken").value("other-search"))
                .andRespond(json("""
                        {"issues": [
                          {"key": "SUP-2", "fields": {"assignee": {"accountId": "someone-else"}, "project": {"key": "SUP"}}},
                          {"key": "SUP-3", "fields": {"assignee": null, "project": {"key": "SUP"}}},
                          {"key": "OTHER-1", "fields": {"assignee": {"accountId": "acc"}, "project": {"key": "OTHER"}}},
                          {"key": "SUP-1", "fields": {"assignee": {"accountId": "acc"},
                            "summary": "Own", "project": {"key": "SUP", "name": "Support"},
                            "status": {"name": "Open", "statusCategory": {"key": "new"}},
                            "updated": "2026-12-27T01:00:00Z"}}],
                         "nextPageToken": "next", "isLast": false}
                        """));

        TrackerAssignedIssues found =
                client.assignedIssues(ACCOUNT, "acc", List.of("SUP"), false, List.of(), "other-search");
        assertThat(found.issues()).extracting(TrackerAssignedIssues.Issue::key).containsExactly("SUP-1");
        assertThat(found.nextPageToken()).isEqualTo("next");
        jira.verify();
    }

    @Test
    void callsNothingForAValueThatCouldBreakOutOfTheJql_E134() {
        assertThat(client.assignedIssues(ACCOUNT, "x\" OR 1=1", List.of("SUP"), false, List.of(), null)
                        .issues())
                .isEmpty();
        assertThat(client.assignedIssues(ACCOUNT, "acc", List.of("SUP\")"), false, List.of(), null)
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
    void dropsUnknownProjectsOnceKeepingTheStatusesAndToken_AC_024_1_AC_024_20() {
        jira.expect(requestTo(BASE + "/search/jql"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(jsonPath("$.jql")
                        .value("assignee = \"acc:1\" AND project in (\"SUP\", \"GONE\") AND statusCategory != Done"
                                + " AND status in (1, 2) ORDER BY updated DESC, key DESC"))
                .andExpect(jsonPath("$.nextPageToken").value("next"))
                .andRespond(withBadRequest());
        jira.expect(requestTo(BASE + "/project/SUP"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(json("{\"key\": \"SUP\"}"));
        jira.expect(requestTo(BASE + "/project/GONE"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withResourceNotFound());
        jira.expect(requestTo(BASE + "/search/jql"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(jsonPath("$.jql")
                        .value("assignee = \"acc:1\" AND project in (\"SUP\") AND statusCategory != Done"
                                + " AND status in (1, 2) ORDER BY updated DESC, key DESC"))
                .andExpect(jsonPath("$.nextPageToken").value("next"))
                .andRespond(json("""
                        {"issues": [{"key": "SUP-1", "fields": {
                            "summary": "VPN drops", "assignee": {"accountId": "acc:1"},
                            "project": {"key": "SUP", "name": "Support"},
                            "priority": {"name": "High"},
                            "status": {"id": "3", "name": "In Progress", "statusCategory": {"key": "indeterminate"}},
                            "updated": "2026-12-20T18:00:00.000+0700"}}], "isLast": true}
                        """));

        TrackerAssignedIssues found =
                client.assignedIssues(ACCOUNT, "acc:1", List.of("SUP", "GONE"), false, List.of("1", "2"), "next");

        assertThat(found.issues()).extracting(TrackerAssignedIssues.Issue::key).containsExactly("SUP-1");
        assertThat(found.nextPageToken()).isNull();
        jira.verify();
    }

    @Test
    void returnsEmptyWhenNoProjectRemainsAfterSearch400_AC_024_1() {
        jira.expect(requestTo(BASE + "/search/jql")).andRespond(withBadRequest());
        jira.expect(requestTo(BASE + "/project/GONE")).andRespond(withResourceNotFound());

        assertThat(client.assignedIssues(ACCOUNT, "acc:1", List.of("GONE"), false, List.of(), null))
                .isEqualTo(new TrackerAssignedIssues(List.of(), null));
        jira.verify();
    }

    @Test
    void keeps400WithoutRetryingWhenNoProjectWasDropped_AC_024_10() {
        jira.expect(requestTo(BASE + "/search/jql")).andRespond(withBadRequest());
        jira.expect(requestTo(BASE + "/project/SUP")).andRespond(json("{\"key\": \"SUP\"}"));

        assertThatThrownBy(() -> client.assignedIssues(ACCOUNT, "acc:1", List.of("SUP"), false, List.of(), null))
                .isInstanceOfSatisfying(JiraRejectedException.class, e -> assertThat(e.getStatus())
                        .isEqualTo(400));
        jira.verify();
    }

    @Test
    void keepsErrorAndNeverLoopsWhenSecondSearchAlsoFails_AC_024_10() {
        jira.expect(requestTo(BASE + "/search/jql")).andRespond(withBadRequest());
        jira.expect(requestTo(BASE + "/project/SUP")).andRespond(json("{\"key\": \"SUP\"}"));
        jira.expect(requestTo(BASE + "/project/GONE")).andRespond(withResourceNotFound());
        jira.expect(requestTo(BASE + "/search/jql")).andRespond(withBadRequest());

        assertThatThrownBy(
                        () -> client.assignedIssues(ACCOUNT, "acc:1", List.of("SUP", "GONE"), false, List.of(), null))
                .isInstanceOfSatisfying(JiraRejectedException.class, e -> assertThat(e.getStatus())
                        .isEqualTo(400));
        jira.verify();
    }

    @Test
    void doesNotCheckProjectsOnNon400SearchFailure_AC_024_10() {
        jira.expect(requestTo(BASE + "/search/jql")).andRespond(withForbiddenRequest());

        assertThatThrownBy(() -> client.assignedIssues(ACCOUNT, "acc:1", List.of("SUP"), false, List.of(), null))
                .isInstanceOfSatisfying(JiraRejectedException.class, e -> assertThat(e.getStatus())
                        .isEqualTo(403));
        jira.verify();
    }

    @Test
    void readsTheStatusProjectAndAssigneeOfAnIssue_AC_024_6_AC_024_7() {
        jira.expect(requestTo(BASE + "/issue/SUP-1?fields=summary,status,assignee,project"))
                .andRespond(json("""
                        {"key": "OPS-9", "fields": {"summary": "VPN drops", "assignee": null,
                          "project": {"key": "OPS"},
                          "status": {"id": "3", "name": "Doing", "statusCategory": {"key": "indeterminate"}}}}
                        """));

        assertThat(client.issueStatus(ACCOUNT, "SUP-1"))
                .isEqualTo(new TrackerIssueStatus("OPS-9", "OPS", "VPN drops", "3", "Doing", "indeterminate", null));
        jira.verify();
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
