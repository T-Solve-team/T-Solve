package vn.tsolve.tracker.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import vn.tsolve.tracker.dto.JiraAccount;
import vn.tsolve.tracker.exception.JiraUnavailableException;

/** AC-011.12: read a Jira user's email through the gateway; hidden or refused gives no email. */
class JiraClientUserEmailTest {

    private static final String CLOUD_ID = "1324a887-45db-1bf4-1e99-ef0ff456d421";
    private static final JiraAccount ACCOUNT = new JiraAccount("https://acme.atlassian.net", CLOUD_ID, "secret-token");
    private static final String USER_URL =
            "https://api.atlassian.com/ex/jira/" + CLOUD_ID + "/rest/api/3/user?accountId=acc-reporter";

    private MockRestServiceServer jira;
    private JiraClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        jira = MockRestServiceServer.bindTo(builder).build();
        client = new JiraClient(builder);
    }

    @Test
    void readsTheEmailAddressOfTheUser_AC_011_12() {
        jira.expect(requestTo(USER_URL))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("Authorization", "Bearer secret-token"))
                .andRespond(withSuccess("""
                        {"accountId": "acc-reporter", "emailAddress": "an@example.test"}
                        """, MediaType.APPLICATION_JSON));

        assertThat(client.userEmail(ACCOUNT, "acc-reporter")).contains("an@example.test");
        jira.verify();
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"accountId\": \"acc-reporter\"}", "{\"emailAddress\": \"\"}", "{\"emailAddress\": null}"})
    void givesNoEmailWhenJiraHidesIt_AC_011_12(String body) {
        jira.expect(requestTo(USER_URL)).andRespond(withSuccess(body, MediaType.APPLICATION_JSON));

        assertThat(client.userEmail(ACCOUNT, "acc-reporter")).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(ints = {403, 404})
    void givesNoEmailWhenJiraRefusesOrDoesNotKnowTheUser_AC_011_12(int status) {
        jira.expect(requestTo(USER_URL)).andRespond(withStatus(HttpStatus.valueOf(status)));

        assertThat(client.userEmail(ACCOUNT, "acc-reporter")).isEmpty();
    }

    @Test
    void throwsUnavailableWhenJiraDoesNotAnswer_AC_011_12() {
        jira.expect(requestTo(USER_URL)).andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));

        assertThatThrownBy(() -> client.userEmail(ACCOUNT, "acc-reporter"))
                .isInstanceOf(JiraUnavailableException.class);
    }

    @Test
    void asksNothingForABlankAccountId_AC_011_12() {
        assertThat(client.userEmail(ACCOUNT, " ")).isEmpty();
        assertThat(client.userEmail(ACCOUNT, null)).isEmpty();
        jira.verify();
    }
}
