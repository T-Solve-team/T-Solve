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
import vn.tsolve.tracker.exception.JiraRejectedException;
import vn.tsolve.tracker.exception.JiraUnavailableException;

/** STORY-020: look up Jira issue link types and create Duplicate issue links through the Jira gateway. */
class JiraClientIssueLinkTest {

    private static final String CLOUD_ID = "1324a887-45db-1bf4-1e99-ef0ff456d421";
    private static final JiraAccount ACCOUNT = new JiraAccount("https://acme.atlassian.net", CLOUD_ID, "secret-token");
    private static final String BEARER = "Bearer secret-token";
    private static final String GATEWAY = "https://api.atlassian.com/ex/jira/" + CLOUD_ID;
    private static final String ISSUE_LINK_TYPE_URL = GATEWAY + "/rest/api/3/issueLinkType";
    private static final String ISSUE_LINK_URL = GATEWAY + "/rest/api/3/issueLink";

    private MockRestServiceServer jira;
    private JiraClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        jira = MockRestServiceServer.bindTo(builder).build();
        client = new JiraClient(builder);
    }

    @Test
    void findsIssueLinkTypeIgnoringCaseThroughTheGateway_AC_020_1() {
        jira.expect(requestTo(ISSUE_LINK_TYPE_URL))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("Authorization", BEARER))
                .andExpect(request -> assertThat(request.getHeaders().get("Authorization"))
                        .containsExactly(BEARER)
                        .noneMatch(value -> value.startsWith("Basic")))
                .andExpect(header("Accept", MediaType.APPLICATION_JSON_VALUE))
                .andRespond(withSuccess("""
                        {
                          "issueLinkTypes": [
                            {"id": "10000", "name": "Blocks", "inward": "is blocked by", "outward": "blocks"},
                            {"id": "10002", "name": "Duplicate", "inward": "is duplicated by", "outward": "duplicates"},
                            {"id": "10003", "name": "Relates", "inward": "relates to", "outward": "relates to"}
                          ]
                        }
                        """, MediaType.APPLICATION_JSON));

        assertThat(client.issueLinkType(ACCOUNT, "duplicate")).contains("Duplicate");
        jira.verify();
    }

    @Test
    void returnsEmptyWhenIssueLinkTypeIsAbsent_E79_AC_020_3() {
        jira.expect(requestTo(ISSUE_LINK_TYPE_URL))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("""
                        {
                          "issueLinkTypes": [
                            {"id": "10000", "name": "Blocks", "inward": "is blocked by", "outward": "blocks"},
                            {"id": "10003", "name": "Relates", "inward": "relates to", "outward": "relates to"}
                          ]
                        }
                        """, MediaType.APPLICATION_JSON));

        assertThat(client.issueLinkType(ACCOUNT, "Duplicate")).isEmpty();
        jira.verify();
    }

    @Test
    void createsDuplicateIssueLinkFromIssueToOtherThroughTheGateway_AC_020_1() {
        jira.expect(requestTo(ISSUE_LINK_URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", BEARER))
                .andExpect(request -> assertThat(request.getHeaders().get("Authorization"))
                        .containsExactly(BEARER)
                        .noneMatch(value -> value.startsWith("Basic")))
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(content().json("""
                                {
                                  "type": {"name": "Duplicate"},
                                  "inwardIssue": {"key": "ITSUP-1"},
                                  "outwardIssue": {"key": "ITSUP-2"}
                                }
                                """, true))
                .andRespond(withStatus(HttpStatus.CREATED));

        client.linkIssues(ACCOUNT, "Duplicate", "ITSUP-1", "ITSUP-2");

        jira.verify();
    }

    @ParameterizedTest
    @ValueSource(ints = {400, 401, 403, 404})
    void reportsIssueLinkTypeRefusalAsRejectedWithStatusAndNoBody_AC_020_3(int status) {
        String body = "secret-token bot@acme.test JIRA-BODY-SECRET Link types forbidden";
        jira.expect(requestTo(ISSUE_LINK_TYPE_URL))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withStatus(HttpStatus.valueOf(status)).body(body));

        assertThatThrownBy(() -> client.issueLinkType(ACCOUNT, "Duplicate"))
                .isInstanceOfSatisfying(JiraRejectedException.class, failure -> assertThat(failure.getStatus())
                        .isEqualTo(status))
                .hasMessageNotContaining("secret-token")
                .hasMessageNotContaining("bot@acme.test")
                .hasMessageNotContaining("JIRA-BODY-SECRET")
                .hasMessageNotContaining("Link types forbidden")
                .hasNoCause();
        jira.verify();
    }

    @ParameterizedTest
    @ValueSource(ints = {400, 401, 403, 404})
    void reportsLinkIssuesRefusalAsRejectedWithStatusAndNoBody_E80_AC_020_3(int status) {
        String body = "secret-token bot@acme.test JIRA-BODY-SECRET No link permission";
        jira.expect(requestTo(ISSUE_LINK_URL))
                .andExpect(method(HttpMethod.POST))
                .andRespond(withStatus(HttpStatus.valueOf(status)).body(body));

        assertThatThrownBy(() -> client.linkIssues(ACCOUNT, "Duplicate", "ITSUP-1", "ITSUP-2"))
                .isInstanceOfSatisfying(JiraRejectedException.class, failure -> assertThat(failure.getStatus())
                        .isEqualTo(status))
                .hasMessageNotContaining("secret-token")
                .hasMessageNotContaining("bot@acme.test")
                .hasMessageNotContaining("JIRA-BODY-SECRET")
                .hasMessageNotContaining("No link permission")
                .hasNoCause();
        jira.verify();
    }

    @ParameterizedTest
    @ValueSource(ints = {503, 500, 429})
    void reportsServerErrorsAndRateLimitsAsUnavailableWithoutBody_AC_020_3(int status) {
        String body = "secret-token JIRA-BODY-SECRET";
        jira.expect(requestTo(ISSUE_LINK_TYPE_URL))
                .andRespond(withStatus(HttpStatus.valueOf(status)).body(body));

        assertThatThrownBy(() -> client.issueLinkType(ACCOUNT, "Duplicate"))
                .isInstanceOfSatisfying(JiraUnavailableException.class, failure -> assertThat(failure.getStatus())
                        .isEqualTo(status))
                .hasMessageNotContaining("secret-token")
                .hasMessageNotContaining("JIRA-BODY-SECRET")
                .hasNoCause();
        jira.verify();

        jira.reset();
        jira.expect(requestTo(ISSUE_LINK_URL))
                .andRespond(withStatus(HttpStatus.valueOf(status)).body(body));

        assertThatThrownBy(() -> client.linkIssues(ACCOUNT, "Duplicate", "ITSUP-1", "ITSUP-2"))
                .isInstanceOfSatisfying(JiraUnavailableException.class, failure -> assertThat(failure.getStatus())
                        .isEqualTo(status))
                .hasMessageNotContaining("secret-token")
                .hasMessageNotContaining("JIRA-BODY-SECRET")
                .hasNoCause();
        jira.verify();
    }

    @Test
    void reportsTimeoutAsUnavailableWithoutCauseOrBody_AC_020_3() {
        jira.expect(requestTo(ISSUE_LINK_TYPE_URL)).andRespond(request -> {
            throw new SocketTimeoutException("Read timed out: JIRA-BODY-SECRET");
        });

        assertThatThrownBy(() -> client.issueLinkType(ACCOUNT, "Duplicate"))
                .isInstanceOfSatisfying(JiraUnavailableException.class, failure -> assertThat(failure.getStatus())
                        .isZero())
                .hasMessageNotContaining("JIRA-BODY-SECRET")
                .hasNoCause();
        jira.verify();

        jira.reset();
        jira.expect(requestTo(ISSUE_LINK_URL)).andRespond(request -> {
            throw new SocketTimeoutException("Read timed out: JIRA-BODY-SECRET");
        });

        assertThatThrownBy(() -> client.linkIssues(ACCOUNT, "Duplicate", "ITSUP-1", "ITSUP-2"))
                .isInstanceOfSatisfying(JiraUnavailableException.class, failure -> assertThat(failure.getStatus())
                        .isZero())
                .hasMessageNotContaining("JIRA-BODY-SECRET")
                .hasNoCause();
        jira.verify();
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"issueLinkTypes\":null}", "{\"issueLinkTypes\":{}}", "null", "", "{not json"})
    void reportsMalformedIssueLinkTypesAsUnavailable_AC_020_3(String body) {
        jira.expect(requestTo(ISSUE_LINK_TYPE_URL)).andRespond(withSuccess(body, MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.issueLinkType(ACCOUNT, "Duplicate"))
                .isInstanceOfSatisfying(JiraUnavailableException.class, failure -> assertThat(failure.getStatus())
                        .isZero())
                .hasNoCause();
        jira.verify();
    }

    @Test
    void rejectsMalformedCloudIdWithoutCallingJira_AC_012_9() {
        JiraAccount badAccount = new JiraAccount(ACCOUNT.siteUrl(), "not-a-uuid", ACCOUNT.apiToken());

        assertThatThrownBy(() -> client.issueLinkType(badAccount, "Duplicate"))
                .isInstanceOfSatisfying(JiraUnavailableException.class, failure -> assertThat(failure.getStatus())
                        .isZero())
                .hasMessageNotContaining(badAccount.apiToken())
                .hasNoCause();
        assertThatThrownBy(() -> client.linkIssues(badAccount, "Duplicate", "ITSUP-1", "ITSUP-2"))
                .isInstanceOfSatisfying(JiraUnavailableException.class, failure -> assertThat(failure.getStatus())
                        .isZero())
                .hasMessageNotContaining(badAccount.apiToken())
                .hasNoCause();
        jira.verify();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   "})
    void rejectsNullOrBlankArgumentsWithoutCallingJira_AC_020_3(String blank) {
        assertThatThrownBy(() -> client.issueLinkType(ACCOUNT, blank)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> client.linkIssues(ACCOUNT, blank, "ITSUP-1", "ITSUP-2"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> client.linkIssues(ACCOUNT, "Duplicate", blank, "ITSUP-2"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> client.linkIssues(ACCOUNT, "Duplicate", "ITSUP-1", blank))
                .isInstanceOf(IllegalArgumentException.class);
        jira.verify();
    }
}
