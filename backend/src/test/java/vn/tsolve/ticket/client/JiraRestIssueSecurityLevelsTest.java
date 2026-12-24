package vn.tsolve.ticket.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.net.SocketTimeoutException;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.client.ResponseActions;
import org.springframework.web.client.RestClient;
import vn.tsolve.tracker.dto.JiraAccount;

/** One issue's security level, the source of a Solution Form ticket's scope (jira-app AC-004.16, AC-004.17; D56). */
@ExtendWith(OutputCaptureExtension.class)
class JiraRestIssueSecurityLevelsTest {

    private static final String CLOUD_ID = "1324a887-45db-1bf4-1e99-ef0ff456d421";
    private static final String TOKEN = "test-token-value";
    private static final String ISSUE =
            "https://api.atlassian.com/ex/jira/" + CLOUD_ID + "/rest/api/3/issue/KAN-7?fields=security";

    private RestClient.Builder builder;
    private MockRestServiceServer jira;

    @BeforeEach
    void start() {
        builder = RestClient.builder();
        jira = MockRestServiceServer.bindTo(builder).build();
    }

    private Optional<Boolean> read(JiraAccount account, String issueKey) {
        return new JiraRestIssueSecurityLevels(() -> Optional.ofNullable(account), builder).hasSecurityLevel(issueKey);
    }

    private Optional<Boolean> read() {
        return read(new JiraAccount("https://example.atlassian.net", CLOUD_ID, TOKEN), "KAN-7");
    }

    private ResponseActions issueRequest() {
        return jira.expect(requestTo(ISSUE)).andExpect(header("Authorization", "Bearer " + TOKEN));
    }

    private void issueReturns(String body) {
        issueRequest().andRespond(withSuccess(body, MediaType.APPLICATION_JSON));
    }

    @Test
    void readsThatTheIssueHasASecurityLevel_AC_004_16() {
        issueReturns("{\"key\":\"KAN-7\",\"fields\":{\"security\":{\"id\":\"10021\",\"name\":\"Staff only\"}}}");

        assertThat(read()).contains(true);
        jira.verify();
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"fields\":{\"security\":null}}", "{\"fields\":{}}"})
    void readsThatTheIssueHasNoSecurityLevel_AC_004_16(String body) {
        issueReturns(body);

        assertThat(read()).contains(false);
    }

    @Test
    void countsTheLevelOfAnIssueMovedToAnotherProject_W1() {
        issueReturns("{\"key\":\"NEW-3\",\"fields\":{\"security\":{\"id\":\"10021\"}}}");

        assertThat(read()).contains(true);
    }

    @ParameterizedTest
    @ValueSource(ints = {401, 403, 404, 429, 500, 503})
    void cannotTellWhenJiraRefusesOrFails_AC_004_17(int status, CapturedOutput output) {
        issueRequest().andRespond(withStatus(HttpStatus.valueOf(status)).body("secret body"));

        assertThat(read()).isEmpty();
        assertThat(output.getAll())
                .contains("KAN-7", String.valueOf(status))
                .doesNotContain(TOKEN)
                .doesNotContain("secret body");
    }

    @Test
    void cannotTellWhenJiraTimesOut_AC_004_17(CapturedOutput output) {
        issueRequest().andRespond(withException(new SocketTimeoutException("Read timed out for " + TOKEN)));

        assertThat(read()).isEmpty();
        assertThat(output.getAll()).contains("KAN-7").doesNotContain(TOKEN);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "{}", "{\"fields\":null}", "[]", "not json"})
    void cannotTellFromABodyWithoutFields_AC_004_17(String body) {
        issueReturns(body);

        assertThat(read()).isEmpty();
    }

    @Test
    void cannotTellWithoutAUsableAccountAndCallsNothing_AC_004_17() {
        assertThat(new JiraRestIssueSecurityLevels(() -> Optional.empty()).hasSecurityLevel("KAN-7"))
                .isEmpty();
        assertThat(read(null, "KAN-7")).isEmpty();
        assertThat(read(new JiraAccount("https://example.atlassian.net", null, TOKEN), "KAN-7"))
                .isEmpty();
        assertThat(read(new JiraAccount("https://example.atlassian.net", "../evil", TOKEN), "KAN-7"))
                .isEmpty();
        assertThat(read(new JiraAccount("https://example.atlassian.net", CLOUD_ID, null), "KAN-7"))
                .isEmpty();
        assertThat(read(new JiraAccount("https://example.atlassian.net", CLOUD_ID, " "), "KAN-7"))
                .isEmpty();
        jira.verify();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "KAN", "KAN-0", "KAN-7/comment", "../KAN-7", "KAN-7?fields=*all"})
    void neverSendsAKeyThatIsNotAnIssueKey_AC_004_17(String key) {
        assertThat(read(new JiraAccount("https://example.atlassian.net", CLOUD_ID, TOKEN), key))
                .isEmpty();
        jira.verify();
    }

    @Test
    void givesUpAtTheDeadlineWhenJiraAnswersTooSlowly_AC_004_17_BUG_529(CapturedOutput output) {
        // A body sent in slow chunks never trips a per-read socket timeout; only the total deadline stops the wait.
        issueRequest().andRespond(request -> {
            try {
                Thread.sleep(5_000);
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
            }
            return withSuccess("{\"fields\":{\"security\":null}}", MediaType.APPLICATION_JSON)
                    .createResponse(request);
        });
        JiraAccount account = new JiraAccount("https://example.atlassian.net", CLOUD_ID, TOKEN);
        long start = System.nanoTime();

        Optional<Boolean> level = new JiraRestIssueSecurityLevels(
                        () -> Optional.of(account), builder, Duration.ofMillis(200))
                .hasSecurityLevel("KAN-7");

        assertThat(level).isEmpty();
        assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(2));
        assertThat(output.getAll()).contains("KAN-7").doesNotContain(TOKEN);
    }

    @Test
    @Timeout(5)
    void returnsEmptyAndRestoresInterruptFlagWhenInterrupted_AC_004_17() {
        CountDownLatch release = new CountDownLatch(1);
        issueRequest().andRespond(request -> {
            try {
                release.await();
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
            }
            return withSuccess("{\"fields\":{\"security\":null}}", MediaType.APPLICATION_JSON)
                    .createResponse(request);
        });
        try {
            Thread.currentThread().interrupt();
            Optional<Boolean> level = read();
            assertThat(level).isEmpty();
            assertThat(Thread.interrupted()).isTrue();
        } finally {
            Thread.interrupted();
            release.countDown();
        }
    }
}
