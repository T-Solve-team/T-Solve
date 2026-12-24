package vn.tsolve.jiraapp.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withResourceNotFound;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.io.IOException;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.client.ResponseCreator;
import org.springframework.web.client.RestClient;
import vn.tsolve.jiraapp.client.JiraIssueRefClient.IssueRef;
import vn.tsolve.tracker.dto.JiraAccount;

/** Reading an issue's key, project and reporter as the app (jira-app AC-010.21). */
class RestJiraIssueRefClientTest {

    private static final String CLOUD = "11111111-2222-3333-4444-555555555555";
    private static final JiraAccount ACCOUNT = new JiraAccount("https://acme.atlassian.net", CLOUD, "token");
    private static final String URL =
            "https://api.atlassian.com/ex/jira/" + CLOUD + "/rest/api/3/issue/12002?fields=project,reporter";

    private final RestClient.Builder builder = RestClient.builder();
    private final MockRestServiceServer server =
            MockRestServiceServer.bindTo(builder).build();
    private final RestJiraIssueRefClient client = new RestJiraIssueRefClient(builder);

    @Test
    void readsTheKeyProjectAndReporterWithTheAppToken_AC_010_21() {
        server.expect(requestTo(URL))
                .andExpect(header("Authorization", "Bearer token"))
                .andRespond(withSuccess(
                        "{\"key\":\"SAM1-240\",\"fields\":{\"project\":{\"key\":\"SAM1\"},"
                                + "\"reporter\":{\"accountId\":\"712020:abc\"}}}",
                        MediaType.APPLICATION_JSON));

        assertThat(client.find(ACCOUNT, "12002")).contains(new IssueRef("SAM1-240", "SAM1", "712020:abc"));
    }

    @ParameterizedTest
    @CsvSource(
            nullValues = "NULL",
            value = {"NULL, 12002", "not-a-cloud, 12002", CLOUD + ", NULL", CLOUD + ", 12a"})
    void callsNothingForABadCloudIdOrIssueId_AC_010_21(String cloudId, String issueId) {
        assertThat(client.find(new JiraAccount(null, cloudId, "token"), issueId))
                .isEmpty();
        server.verify();
    }

    static Stream<Arguments> failures() {
        ResponseCreator unreachable = request -> {
            throw new IOException("connection refused");
        };
        return Stream.concat(
                        Stream.of(
                                        "",
                                        "{\"key\":\" \",\"fields\":{\"project\":{\"key\":\"SAM1\"},"
                                                + "\"reporter\":{\"accountId\":\"a\"}}}",
                                        "{\"key\":\"SAM1-1\",\"fields\":{\"project\":{\"key\":7},"
                                                + "\"reporter\":{\"accountId\":\"a\"}}}",
                                        "{\"key\":\"SAM1-1\",\"fields\":{\"project\":{\"key\":\"SAM1\"}}}")
                                .map(body -> withSuccess(body, MediaType.APPLICATION_JSON)),
                        Stream.of(withResourceNotFound(), unreachable))
                .map(Arguments::of);
    }

    @ParameterizedTest
    @MethodSource("failures")
    void givesNothingWhenJiraLeavesOutAFieldRefusesOrCannotBeReached_AC_010_21_E14(ResponseCreator failure) {
        server.expect(requestTo(URL)).andRespond(failure);

        assertThat(client.find(ACCOUNT, "12002")).isEmpty();
    }

    @Test
    void buildsItsOwnHttpClientWhenCreatedByTheContainer_AC_010_21() {
        assertThat(new RestJiraIssueRefClient().find(new JiraAccount(null, "not-a-cloud", "token"), "12002"))
                .isEmpty();
    }
}
