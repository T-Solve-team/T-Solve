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

import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import vn.tsolve.tracker.dto.JiraAccount;
import vn.tsolve.tracker.dto.TrackerIssueRecord;
import vn.tsolve.tracker.exception.JiraRejectedException;
import vn.tsolve.tracker.exception.JiraUnavailableException;

/** AC-022.1, AC-022.2: one page of a project's issues for the dashboard (STORY-022). */
class JiraClientIssueHistoryTest {

    private static final String CLOUD_ID = "1324a887-45db-1bf4-1e99-ef0ff456d421";
    private static final JiraAccount ACCOUNT = new JiraAccount("https://acme.atlassian.net", CLOUD_ID, "secret-token");
    private static final String SEARCH_URL = "https://api.atlassian.com/ex/jira/" + CLOUD_ID + "/rest/api/3/search/jql";
    private static final Instant SINCE = Instant.parse("2026-12-20T10:15:30Z");

    private MockRestServiceServer jira;
    private JiraClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        jira = MockRestServiceServer.bindTo(builder).build();
        client = new JiraClient(builder);
    }

    @Test
    void searchesTheProjectFromFourteenHoursEarlierAndMapsEachIssue_AC_022_1_AC_022_2() {
        jira.expect(requestTo(SEARCH_URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer secret-token"))
                .andExpect(jsonPath("$.jql")
                        .value(
                                "project = \"SUP\" AND (created >= \"2026-12-19 20:15\" OR resolved >= \"2026-12-19 20:15\""
                                        + " OR statusCategoryChangedDate >= \"2026-12-19 20:15\")"
                                        + " ORDER BY created DESC, key DESC"))
                .andExpect(jsonPath("$.maxResults").value(100))
                .andExpect(jsonPath(
                        "$.fields",
                        contains("created", "resolutiondate", "status", "statuscategorychangedate", "reporter")))
                .andExpect(jsonPath("$.nextPageToken").doesNotExist())
                .andRespond(withSuccess("""
                        {"issues": [
                          {"key": "SUP-1", "fields": {
                            "created": "2026-12-20T18:00:00.000+0700",
                            "resolutiondate": "2026-12-21T09:30:00.000+0700",
                            "statuscategorychangedate": "2026-12-21T09:30:00.500+0700",
                            "status": {"statusCategory": {"key": "done"}},
                            "reporter": {"accountId": "acc-an"}}},
                          {"key": "SUP-2", "fields": {
                            "created": "2026-12-21T02:00:00.000+0000",
                            "resolutiondate": null,
                            "status": {"statusCategory": {"key": "new"}},
                            "reporter": null}}
                        ], "nextPageToken": "page-2", "isLast": false}
                        """, MediaType.APPLICATION_JSON));

        var page = client.issuesSince(ACCOUNT, "SUP", SINCE, null);

        assertThat(page.nextPageToken()).isEqualTo("page-2");
        assertThat(page.issues())
                .containsExactly(
                        new TrackerIssueRecord(
                                "SUP-1",
                                Instant.parse("2026-12-20T11:00:00Z"),
                                Instant.parse("2026-12-21T02:30:00Z"),
                                "done",
                                Instant.parse("2026-12-21T02:30:00.500Z"),
                                "acc-an"),
                        new TrackerIssueRecord(
                                "SUP-2", Instant.parse("2026-12-21T02:00:00Z"), null, "new", null, null));
        jira.verify();
    }

    @Test
    void sendsThePageTokenAndEndsOnTheLastPage_AC_022_1() {
        jira.expect(requestTo(SEARCH_URL))
                .andExpect(jsonPath("$.nextPageToken").value("page-2"))
                .andRespond(withSuccess("{\"issues\": [], \"isLast\": true}", MediaType.APPLICATION_JSON));

        var page = client.issuesSince(ACCOUNT, "SUP", SINCE, "page-2");

        assertThat(page.issues()).isEmpty();
        assertThat(page.nextPageToken()).isNull();
        jira.verify();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "{}",
                "not json",
                "{\"issues\": [{\"key\": \"SUP-1\", \"fields\": {}}]}",
                "{\"issues\": [{\"key\": \"SUP-1\", \"fields\": {\"created\": \"yesterday\"}}]}",
            })
    void treatsAnUnreadableAnswerAsUnavailable_AC_022_3(String body) {
        jira.expect(requestTo(SEARCH_URL)).andRespond(withSuccess(body, MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.issuesSince(ACCOUNT, "SUP", SINCE, null))
                .isInstanceOf(JiraUnavailableException.class);
    }

    @Test
    void keepsOnlyTheStatusOfAnErrorAnswer_AC_022_3() {
        jira.expect(requestTo(SEARCH_URL))
                .andRespond(withStatus(HttpStatusCode.valueOf(400)).body("private issue text"));

        assertThatThrownBy(() -> client.issuesSince(ACCOUNT, "SUP", SINCE, null))
                .isInstanceOfSatisfying(JiraRejectedException.class, e -> assertThat(e.getStatus())
                        .isEqualTo(400))
                .hasMessageNotContaining("private")
                .hasNoCause();
    }

    @Test
    void refusesAProjectKeyThatCouldBreakTheQueryWithoutACall_AC_022_1() {
        assertThatThrownBy(() -> client.issuesSince(ACCOUNT, "SUP\" OR project = \"HR", SINCE, null))
                .isInstanceOf(JiraRejectedException.class);
        assertThatThrownBy(() -> client.issuesSince(ACCOUNT, null, SINCE, null))
                .isInstanceOf(JiraRejectedException.class);
        jira.verify();
    }
}
