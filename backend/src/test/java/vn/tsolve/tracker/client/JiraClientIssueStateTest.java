package vn.tsolve.tracker.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.net.SocketTimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import vn.tsolve.tracker.dto.JiraAccount;
import vn.tsolve.tracker.dto.TrackerIssueState;
import vn.tsolve.tracker.exception.JiraRejectedException;
import vn.tsolve.tracker.exception.JiraUnavailableException;

/** STORY-021: read an issue's state, assign a Resolver and read the app's own account id through the Jira gateway. */
class JiraClientIssueStateTest {

    private static final String CLOUD_ID = "1324a887-45db-1bf4-1e99-ef0ff456d421";
    private static final JiraAccount ACCOUNT = new JiraAccount("https://acme.atlassian.net", CLOUD_ID, "secret-token");
    private static final String BEARER = "Bearer secret-token";
    private static final String GATEWAY = "https://api.atlassian.com/ex/jira/" + CLOUD_ID;
    private static final String ISSUE_STATE_URL =
            GATEWAY + "/rest/api/3/issue/ITSUP-1?fields=status,priority,assignee,reporter,project";
    private static final String ASSIGNEE_URL = GATEWAY + "/rest/api/3/issue/ITSUP-1/assignee";
    private static final String MYSELF_URL = GATEWAY + "/rest/api/3/myself";

    private MockRestServiceServer jira;
    private JiraClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        jira = MockRestServiceServer.bindTo(builder).build();
        client = new JiraClient(builder);
    }

    @Test
    void readsIssueStateFieldsThroughTheGateway_AC_021_1_AC_012_9() {
        jira.expect(requestTo(ISSUE_STATE_URL))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("Authorization", BEARER))
                .andExpect(request -> assertThat(request.getHeaders().get("Authorization"))
                        .containsExactly(BEARER)
                        .noneMatch(value -> value.startsWith("Basic")))
                .andExpect(header("Accept", MediaType.APPLICATION_JSON_VALUE))
                .andRespond(withSuccess("""
                        {
                          "key": "ITSUP-1",
                          "fields": {
                            "status": {"name": "In Progress", "statusCategory": {"key": "indeterminate"}},
                            "priority": {"name": "High"},
                            "assignee": {"accountId": "acc-assignee"},
                            "reporter": {"accountId": "acc-reporter"},
                            "project": {"key": "ITSUP", "projectTypeKey": "software"}
                          }
                        }
                        """, MediaType.APPLICATION_JSON));

        TrackerIssueState state = client.issueState(ACCOUNT, "ITSUP-1");

        assertThat(state)
                .isEqualTo(new TrackerIssueState(
                        "indeterminate", "High", "acc-assignee", "acc-reporter", "ITSUP", "software"));
        jira.verify();
    }

    @Test
    void readsNullAssigneeAndJsmProjectTypeKey_AC_021_1() {
        jira.expect(requestTo(ISSUE_STATE_URL))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("""
                        {
                          "key": "ITSUP-1",
                          "fields": {
                            "status": {"statusCategory": {"key": "new"}},
                            "priority": null,
                            "assignee": null,
                            "reporter": {"accountId": "acc-reporter"},
                            "project": {"key": "ITSUP", "projectTypeKey": "service_desk"}
                          }
                        }
                        """, MediaType.APPLICATION_JSON));

        TrackerIssueState state = client.issueState(ACCOUNT, "ITSUP-1");

        assertThat(state).isEqualTo(new TrackerIssueState("new", null, null, "acc-reporter", "ITSUP", "service_desk"));
        jira.verify();
    }

    @Test
    void putsTheAssigneeAccountIdThroughTheGateway_AC_021_1_AC_012_9() {
        jira.expect(requestTo(ASSIGNEE_URL))
                .andExpect(method(HttpMethod.PUT))
                .andExpect(header("Authorization", BEARER))
                .andExpect(request -> assertThat(request.getHeaders().get("Authorization"))
                        .containsExactly(BEARER)
                        .noneMatch(value -> value.startsWith("Basic")))
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(content().json("{\"accountId\":\"acc-resolver\"}", true))
                .andRespond(withStatus(HttpStatus.NO_CONTENT));

        client.assign(ACCOUNT, "ITSUP-1", "acc-resolver");

        jira.verify();
    }

    @Test
    void readsSelfAccountIdThroughTheGateway_AC_021_1_AC_012_9() {
        jira.expect(requestTo(MYSELF_URL))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("Authorization", BEARER))
                .andExpect(header("Accept", MediaType.APPLICATION_JSON_VALUE))
                .andRespond(withSuccess("{\"accountId\":\"app-bot-1\"}", MediaType.APPLICATION_JSON));

        assertThat(client.selfAccountId(ACCOUNT)).isEqualTo("app-bot-1");
        jira.verify();
    }

    @ParameterizedTest
    @ValueSource(ints = {400, 401, 403, 404})
    void reportsAssignRefusalAsRejectedWithStatusAndNoBody_AC_021_5_AC_021_7(int status) {
        String body = "secret-token bot@acme.test JIRA-BODY-SECRET User cannot be assigned";
        jira.expect(requestTo(ASSIGNEE_URL))
                .andExpect(method(HttpMethod.PUT))
                .andRespond(withStatus(HttpStatus.valueOf(status)).body(body));

        assertThatThrownBy(() -> client.assign(ACCOUNT, "ITSUP-1", "acc-resolver"))
                .isInstanceOfSatisfying(JiraRejectedException.class, failure -> assertThat(failure.getStatus())
                        .isEqualTo(status))
                .hasMessageNotContaining("secret-token")
                .hasMessageNotContaining("bot@acme.test")
                .hasMessageNotContaining("JIRA-BODY-SECRET")
                .hasMessageNotContaining("User cannot be assigned")
                .hasNoCause();
        jira.verify();
    }

    @ParameterizedTest
    @ValueSource(ints = {400, 401, 403, 404})
    void reportsIssueStateAndSelfAccountIdRefusalsAsRejectedWithoutBody_AC_021_5_AC_021_7(int status) {
        String body = "secret-token JIRA-BODY-SECRET";
        jira.expect(requestTo(ISSUE_STATE_URL))
                .andRespond(withStatus(HttpStatus.valueOf(status)).body(body));

        assertThatThrownBy(() -> client.issueState(ACCOUNT, "ITSUP-1"))
                .isInstanceOfSatisfying(JiraRejectedException.class, failure -> assertThat(failure.getStatus())
                        .isEqualTo(status))
                .hasMessageNotContaining("secret-token")
                .hasMessageNotContaining("JIRA-BODY-SECRET")
                .hasNoCause();
        jira.verify();

        jira.reset();
        jira.expect(requestTo(MYSELF_URL))
                .andRespond(withStatus(HttpStatus.valueOf(status)).body(body));

        assertThatThrownBy(() -> client.selfAccountId(ACCOUNT))
                .isInstanceOfSatisfying(JiraRejectedException.class, failure -> assertThat(failure.getStatus())
                        .isEqualTo(status))
                .hasMessageNotContaining("secret-token")
                .hasMessageNotContaining("JIRA-BODY-SECRET")
                .hasNoCause();
        jira.verify();
    }

    @ParameterizedTest
    @ValueSource(ints = {503, 500, 429})
    void reportsServerErrorsAndRateLimitsAsUnavailableWithoutBody_AC_021_5_AC_021_7(int status) {
        String body = "secret-token JIRA-BODY-SECRET";
        jira.expect(requestTo(ASSIGNEE_URL))
                .andRespond(withStatus(HttpStatus.valueOf(status)).body(body));

        assertThatThrownBy(() -> client.assign(ACCOUNT, "ITSUP-1", "acc-resolver"))
                .isInstanceOfSatisfying(JiraUnavailableException.class, failure -> assertThat(failure.getStatus())
                        .isEqualTo(status))
                .hasMessageNotContaining("secret-token")
                .hasMessageNotContaining("JIRA-BODY-SECRET")
                .hasNoCause();
        jira.verify();

        jira.reset();
        jira.expect(requestTo(ISSUE_STATE_URL))
                .andRespond(withStatus(HttpStatus.valueOf(status)).body(body));

        assertThatThrownBy(() -> client.issueState(ACCOUNT, "ITSUP-1"))
                .isInstanceOfSatisfying(JiraUnavailableException.class, failure -> assertThat(failure.getStatus())
                        .isEqualTo(status))
                .hasMessageNotContaining("secret-token")
                .hasMessageNotContaining("JIRA-BODY-SECRET")
                .hasNoCause();
        jira.verify();

        jira.reset();
        jira.expect(requestTo(MYSELF_URL))
                .andRespond(withStatus(HttpStatus.valueOf(status)).body(body));

        assertThatThrownBy(() -> client.selfAccountId(ACCOUNT))
                .isInstanceOfSatisfying(JiraUnavailableException.class, failure -> assertThat(failure.getStatus())
                        .isEqualTo(status))
                .hasMessageNotContaining("secret-token")
                .hasMessageNotContaining("JIRA-BODY-SECRET")
                .hasNoCause();
        jira.verify();
    }

    @Test
    void reportsTimeoutAsUnavailableWithoutCauseOrBody_AC_021_5_AC_021_7() {
        jira.expect(requestTo(ASSIGNEE_URL)).andRespond(request -> {
            throw new SocketTimeoutException("Read timed out: JIRA-BODY-SECRET");
        });

        assertThatThrownBy(() -> client.assign(ACCOUNT, "ITSUP-1", "acc-resolver"))
                .isInstanceOfSatisfying(JiraUnavailableException.class, failure -> assertThat(failure.getStatus())
                        .isZero())
                .hasMessageNotContaining("JIRA-BODY-SECRET")
                .hasNoCause();
        jira.verify();

        jira.reset();
        jira.expect(requestTo(ISSUE_STATE_URL)).andRespond(request -> {
            throw new SocketTimeoutException("Read timed out: JIRA-BODY-SECRET");
        });

        assertThatThrownBy(() -> client.issueState(ACCOUNT, "ITSUP-1"))
                .isInstanceOfSatisfying(JiraUnavailableException.class, failure -> assertThat(failure.getStatus())
                        .isZero())
                .hasMessageNotContaining("JIRA-BODY-SECRET")
                .hasNoCause();
        jira.verify();
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"fields\":[]}", "{\"fields\":null}", "null", "", "{not json"})
    void reportsMalformedIssueStateAsUnavailable_AC_021_5(String body) {
        jira.expect(requestTo(ISSUE_STATE_URL)).andRespond(withSuccess(body, MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.issueState(ACCOUNT, "ITSUP-1"))
                .isInstanceOfSatisfying(JiraUnavailableException.class, failure -> assertThat(failure.getStatus())
                        .isZero())
                .hasNoCause();
        jira.verify();
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"accountId\":\"\"}", "{\"accountId\":\"   \"}", "{\"accountId\":12}", ""})
    void reportsMissingOrInvalidSelfAccountIdAsUnavailable_AC_021_5(String body) {
        jira.expect(requestTo(MYSELF_URL)).andRespond(withSuccess(body, MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.selfAccountId(ACCOUNT))
                .isInstanceOfSatisfying(JiraUnavailableException.class, failure -> assertThat(failure.getStatus())
                        .isZero())
                .hasNoCause();
        jira.verify();
    }

    @Test
    void rejectsMalformedCloudIdWithoutCallingJira_AC_012_9() {
        JiraAccount badAccount = new JiraAccount(ACCOUNT.siteUrl(), "not-a-uuid", ACCOUNT.apiToken());

        assertThatThrownBy(() -> client.issueState(badAccount, "ITSUP-1"))
                .isInstanceOfSatisfying(JiraUnavailableException.class, failure -> assertThat(failure.getStatus())
                        .isZero())
                .hasMessageNotContaining(badAccount.apiToken())
                .hasNoCause();
        assertThatThrownBy(() -> client.assign(badAccount, "ITSUP-1", "acc-resolver"))
                .isInstanceOfSatisfying(JiraUnavailableException.class, failure -> assertThat(failure.getStatus())
                        .isZero())
                .hasMessageNotContaining(badAccount.apiToken())
                .hasNoCause();
        assertThatThrownBy(() -> client.selfAccountId(badAccount))
                .isInstanceOfSatisfying(JiraUnavailableException.class, failure -> assertThat(failure.getStatus())
                        .isZero())
                .hasMessageNotContaining(badAccount.apiToken())
                .hasNoCause();
        jira.verify();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   "})
    void rejectsNullOrBlankAssigneeAccountIdWithoutCallingJira_AC_021_5_AC_021_7(String accountId) {
        assertThatThrownBy(() -> client.assign(ACCOUNT, "ITSUP-1", accountId))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Jira account id is required");
        jira.verify();
    }
}
