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
import vn.tsolve.tracker.dto.JiraAccount;

/** Reading a status category as the app (jira-app AC-005.7, KAN-371). */
class RestJiraStatusClientTest {

    private static final String CLOUD = "11111111-2222-3333-4444-555555555555";
    private static final JiraAccount ACCOUNT = new JiraAccount("https://acme.atlassian.net", CLOUD, "token");
    private static final String URL = "https://api.atlassian.com/ex/jira/" + CLOUD + "/rest/api/3/status/10001";

    private final RestClient.Builder builder = RestClient.builder();
    private final MockRestServiceServer server =
            MockRestServiceServer.bindTo(builder).build();
    private final RestJiraStatusClient client = new RestJiraStatusClient(builder);

    static Stream<Arguments> failures() {
        ResponseCreator unreachable = request -> {
            throw new IOException("connection refused");
        };
        return Stream.concat(
                        Stream.of("", "{}", "{\"statusCategory\":{\"key\":7}}", "{\"statusCategory\":{\"key\":\" \"}}")
                                .map(body -> withSuccess(body, MediaType.APPLICATION_JSON)),
                        Stream.of(withResourceNotFound(), unreachable))
                .map(Arguments::of);
    }

    @Test
    void readsTheStatusCategoryKeyWithTheAppToken_AC_005_7() {
        server.expect(requestTo(URL))
                .andExpect(header("Authorization", "Bearer token"))
                .andRespond(withSuccess("{\"statusCategory\":{\"key\":\" done \"}}", MediaType.APPLICATION_JSON));

        assertThat(client.categoryOf(ACCOUNT, "10001")).contains("done");
        server.verify();
    }

    @ParameterizedTest
    @CsvSource(
            nullValues = "NULL",
            value = {"NULL, 10001", "not-a-cloud, 10001", CLOUD + ", NULL", CLOUD + ", 10a"})
    void callsNothingForABadCloudIdOrStatusId_AC_005_7(String cloudId, String statusId) {
        assertThat(client.categoryOf(new JiraAccount(null, cloudId, "token"), statusId))
                .isEmpty();
        server.verify();
    }

    @ParameterizedTest
    @MethodSource("failures")
    void givesNothingWhenJiraLeavesOutTheStatusCategoryKeyRefusesOrCannotBeReached_AC_005_7(ResponseCreator failure) {
        server.expect(requestTo(URL)).andRespond(failure);

        assertThat(client.categoryOf(ACCOUNT, "10001")).isEmpty();
        server.verify();
    }

    @Test
    void buildsItsOwnHttpClientWhenCreatedByTheContainer_AC_005_7() {
        assertThat(new RestJiraStatusClient().categoryOf(new JiraAccount(null, "not-a-cloud", "token"), "10001"))
                .isEmpty();
    }
}
