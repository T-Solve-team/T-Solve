package vn.tsolve.ticket.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.SocketTimeoutException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.client.ResponseActions;
import org.springframework.test.web.client.ResponseCreator;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.util.DefaultUriBuilderFactory;
import org.springframework.web.util.UriComponentsBuilder;
import vn.tsolve.ticket.entity.IssueComment;
import vn.tsolve.ticket.exception.JiraUnavailableException;
import vn.tsolve.ticket.service.JiraIssue;
import vn.tsolve.ticket.service.JiraIssuePage;
import vn.tsolve.ticket.service.JiraIssueSource;
import vn.tsolve.tracker.dto.JiraAccount;

@ExtendWith(OutputCaptureExtension.class)
class JiraRestIssueSourceTest {

    private static final String SITE_URL = "https://example.atlassian.net";
    private static final String CLOUD_ID = "1324a887-45db-1bf4-1e99-ef0ff456d421";
    private static final String GATEWAY = "https://api.atlassian.com/ex/jira/" + CLOUD_ID;
    private static final String SEARCH = GATEWAY + "/rest/api/3/search/jql";
    private static final String COMMENTS = GATEWAY + "/rest/api/3/issue/KAN-7/comment";
    private static final String TOKEN = "test-token-value";
    private static final LocalDate FROM = LocalDate.parse("2026-10-01");
    private static final LocalDate TO = LocalDate.parse("2026-10-31");

    private static final Instant NOW = Instant.parse("2026-11-07T03:00:00Z");
    private static final Instant DEADLINE = NOW.plusSeconds(60);
    private static final String EMPTY_PAGE = "{\"issues\":[],\"isLast\":true}";
    private static final String NO_COMMENTS = "{\"comments\":[],\"total\":0,\"startAt\":0,\"maxResults\":5000}";

    private final List<Duration> sleeps = new ArrayList<>();
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private RestClient.Builder builder;
    private MockRestServiceServer jira;

    @BeforeEach
    void start() {
        builder = RestClient.builder();
        jira = MockRestServiceServer.bindTo(builder).build();
    }

    @AfterEach
    void stop() {
        jira.verify();
    }

    private JiraRestIssueSource source() {
        return source(new JiraAccount(SITE_URL + "/", CLOUD_ID, TOKEN));
    }

    private JiraRestIssueSource source(JiraAccount account) {
        return new JiraRestIssueSource(() -> Optional.ofNullable(account), builder, sleeps::add, clock);
    }

    private JiraIssuePage firstPage() {
        return source().pull("KAN", FROM, TO, DEADLINE).page(null);
    }

    private static String issue(String key, String resolved, String assignee, String comments) {
        return "{\"key\":\"" + key + "\",\"fields\":{\"summary\":\"Summary of " + key + "\","
                + "\"description\":{\"type\":\"doc\",\"version\":1,\"content\":[{\"type\":\"paragraph\","
                + "\"content\":[{\"type\":\"text\",\"text\":\"Description of " + key + "\"}]}]},"
                + "\"assignee\":" + (assignee == null ? "null" : "{\"displayName\":\"" + assignee + "\"}") + ","
                + "\"resolutiondate\":\"" + resolved + "\","
                + "\"comment\":" + comments + "}}";
    }

    private static String comment(String author, String created, String text) {
        return "{\"author\":{\"displayName\":\"" + author + "\"},\"created\":\"" + created + "\","
                + "\"body\":{\"type\":\"doc\",\"version\":1,\"content\":[{\"type\":\"paragraph\","
                + "\"content\":[{\"type\":\"text\",\"text\":\"" + text + "\"}]}]}}";
    }

    private static ResponseCreator json(String body) {
        return withSuccess(body, MediaType.APPLICATION_JSON);
    }

    private void searchReturns(String body) {
        searchRequest().andRespond(json(body));
    }

    private ResponseActions searchRequest() {
        return jira.expect(request -> assertThat(request.getURI().toString()).startsWith(SEARCH + "?"))
                .andExpect(header("Authorization", "Bearer " + TOKEN));
    }

    @Test
    void searchesTheProjectsIssuesResolvedInTheRangeOldestFirst_AC_001_1() {
        searchRequest()
                .andExpect(request -> {
                    String jql = UriComponentsBuilder.fromUri(request.getURI())
                            .build()
                            .getQueryParams()
                            .getFirst("jql");
                    assertThat(jql).isNotNull();
                    assertThat(URLDecoder.decode(jql, StandardCharsets.UTF_8))
                            .isEqualTo("project = \"KAN\" AND resolved >= \"2026-09-30\" AND resolved < \"2026-11-02\""
                                    + " ORDER BY resolved ASC, key ASC");
                })
                .andExpect(queryParam("fields", "summary,description,assignee,resolutiondate,comment,security"))
                .andExpect(queryParam("maxResults", "100"))
                .andRespond(json("{\"issues\":[" + issue("KAN-7", "2026-10-02T10:15:30.000+0700", "Hà", NO_COMMENTS)
                        + "],\"nextPageToken\":\"page-2\",\"isLast\":false}"));

        JiraIssuePage page = firstPage();

        assertThat(page.issues()).extracting(JiraIssue::key).containsExactly("KAN-7");
        assertThat(page.nextPageToken()).isEqualTo("page-2");
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"issues\":[],\"isLast\":true}", "{\"issues\":[],\"isLast\":false}"})
    void reportsTheLastPageWhenJiraSaysSoOrSendsNoToken_AC_001_1(String body) {
        searchReturns(body);

        assertThat(firstPage().nextPageToken()).isNull();
    }

    @Test
    void keepsOnlyIssuesResolvedWithinTheRangeInVietnamTime_AC_001_1() {
        searchReturns("{\"issues\":["
                + issue("KAN-1", "2026-09-30T23:59:00.000+0700", null, NO_COMMENTS) + ","
                + issue("KAN-2", "2026-10-01T00:10:00.000+0700", null, NO_COMMENTS) + ","
                + issue("KAN-3", "2026-10-31T16:30:00.000+0000", null, NO_COMMENTS) + "," // 23:30 in Vietnam
                + issue("KAN-4", "2026-10-31T17:30:00.000+0000", null, NO_COMMENTS) // 00:30 on 1 Nov in Vietnam
                + "],\"isLast\":true}");

        assertThat(firstPage().issues()).extracting(JiraIssue::key).containsExactly("KAN-2", "KAN-3");
    }

    @Test
    void stopsWithMsg50WithoutCallingJiraOnceThePullTookMoreThan60Seconds_AC_001_13_BUG_189() {
        assertThatThrownBy(
                        () -> source().pull("KAN", FROM, TO, NOW.minusMillis(1)).page(null))
                .isInstanceOf(JiraUnavailableException.class)
                .hasFieldOrPropertyWithValue("reason", "The pull took more than 60 seconds");
    }

    @Test
    void doesNotWaitForARetryThatWouldEndAfterTheDeadline_AC_001_13_BUG_189() {
        searchRequest().andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS).header("Retry-After", "5"));

        assertThatThrownBy(
                        () -> source().pull("KAN", FROM, TO, NOW.plusSeconds(3)).page(null))
                .isInstanceOf(JiraUnavailableException.class)
                .hasFieldOrPropertyWithValue("reason", "The pull took more than 60 seconds");
        assertThat(sleeps).isEmpty();
    }

    @Test
    void answersMsg50ForADateItCannotRead_AC_001_7_BUG_191() {
        searchReturns("{\"issues\":[" + issue("KAN-1", "02/10/2026 10:15", null, NO_COMMENTS) + "],\"isLast\":true}");

        assertThatThrownBy(this::firstPage).isInstanceOf(JiraUnavailableException.class);
    }

    /**
     * Jira reads JQL dates in the account's time zone. With a UTC account, an issue resolved at 02:00 +0700 on the
     * first day is 19:00 UTC the day before, so a JQL of exactly the range would never return it.
     */
    @Test
    void asksJiraForADayMoreOnEachSideSoNoBoundaryIssueIsMissed_AC_001_1_BUG_188() {
        searchRequest()
                .andExpect(request -> assertThat(URLDecoder.decode(
                                UriComponentsBuilder.fromUri(request.getURI())
                                        .build()
                                        .getQueryParams()
                                        .getFirst("jql"),
                                StandardCharsets.UTF_8))
                        .contains("resolved >= \"2026-09-30\"", "resolved < \"2026-11-02\""))
                .andRespond(json("{\"issues\":["
                        + issue("KAN-1", "2026-09-30T19:00:00.000+0000", null, NO_COMMENTS) + ","
                        + issue("KAN-2", "2026-10-31T18:00:00.000+0000", null, NO_COMMENTS)
                        + "],\"isLast\":true}"));

        assertThat(firstPage().issues()).extracting(JiraIssue::key).containsExactly("KAN-1");
    }

    @Test
    void takesTheSnapshotOfEachIssue_AC_001_2() {
        searchReturns("{\"issues\":["
                + issue(
                        "KAN-7",
                        "2026-10-02T10:15:30.000+0700",
                        "Hà",
                        "{\"comments\":["
                                + comment("Lan", "2026-10-02T09:00:00.000+0700", "Restarted the gateway.")
                                + ",{\"author\":null,\"created\":\"2026-10-02T09:05:00Z\",\"body\":null}"
                                + "],\"total\":2,\"startAt\":0,\"maxResults\":5000}")
                + "," + issue("KAN-8", "2026-10-03T10:00:00.000+0700", null, NO_COMMENTS) + "],\"isLast\":true}");

        List<JiraIssue> issues = firstPage().issues();

        JiraIssue first = issues.get(0);
        assertThat(first.summary()).isEqualTo("Summary of KAN-7");
        assertThat(first.description()).isEqualTo("Description of KAN-7");
        assertThat(first.assignee()).isEqualTo("Hà");
        assertThat(first.resolvedAt()).isEqualTo(Instant.parse("2026-10-02T03:15:30Z"));
        assertThat(first.url()).isEqualTo(SITE_URL + "/browse/KAN-7");
        assertThat(first.comments())
                .containsExactly(
                        new IssueComment("Lan", Instant.parse("2026-10-02T02:00:00Z"), "Restarted the gateway."),
                        new IssueComment(null, Instant.parse("2026-10-02T09:05:00Z"), ""));
        assertThat(issues.get(1).assignee()).isNull();
        assertThat(issues.get(1).comments()).isEmpty();
    }

    @Test
    void readsTheCommentsTheSearchLeftOut_AC_001_2() {
        searchReturns("{\"issues\":["
                + issue(
                        "KAN-7",
                        "2026-10-02T10:15:30.000+0700",
                        "Hà",
                        "{\"comments\":[" + comment("Lan", "2026-10-02T09:00:00.000+0700", "one")
                                + "],\"total\":3,\"startAt\":0,\"maxResults\":1}")
                + "],\"isLast\":true}");
        jira.expect(requestTo(COMMENTS + "?startAt=0&maxResults=100"))
                .andExpect(header("Authorization", "Bearer " + TOKEN))
                .andRespond(json("{\"comments\":[" + comment("Lan", "2026-10-02T09:00:00.000+0700", "one") + ","
                        + comment("Minh", "2026-10-02T09:30:00.000+0700", "two")
                        + "],\"total\":3,\"startAt\":0,\"maxResults\":2}"));
        jira.expect(requestTo(COMMENTS + "?startAt=2&maxResults=100"))
                .andExpect(header("Authorization", "Bearer " + TOKEN))
                .andRespond(json("{\"comments\":[" + comment("Hà", "2026-10-02T10:00:00.000+0700", "three")
                        + "],\"total\":3,\"startAt\":2,\"maxResults\":2}"));

        List<IssueComment> comments = firstPage().issues().get(0).comments();

        assertThat(comments).extracting(IssueComment::body).containsExactly("one", "two", "three");
    }

    @Test
    void marksTheCommentsOfTheServiceAccountAndReadsItsIdOnce_AC_001_2_BUG_676() {
        String ours = comment("T-Solve", "2026-10-02T09:00:00.000+0700", "T-Solve suggestion: restart")
                .replace("{\"displayName\"", "{\"accountId\":\"self-1\",\"displayName\"");
        String theirs = comment("T-Solve", "2026-10-02T09:30:00.000+0700", "Replaced the cable")
                .replace("{\"displayName\"", "{\"accountId\":\"user-2\",\"displayName\"");
        searchReturns("{\"issues\":["
                + issue(
                        "KAN-7",
                        "2026-10-02T10:15:30.000+0700",
                        null,
                        "{\"comments\":[" + ours + "," + theirs + "],\"total\":2}")
                + "],\"isLast\":true}");
        jira.expect(requestTo(GATEWAY + "/rest/api/3/myself"))
                .andExpect(header("Authorization", "Bearer " + TOKEN))
                .andRespond(json("{\"accountId\":\"self-1\"}"));

        assertThat(firstPage().issues().get(0).comments())
                .extracting(IssueComment::body, IssueComment::automatic)
                .containsExactly(tuple("T-Solve suggestion: restart", true), tuple("Replaced the cable", false));
    }

    @Test
    void readsTheCommentsWhenTheTokenMayNotReadItsOwnAccount_AC_001_2_BUG_676() {
        String comment = comment("Lan", "2026-10-02T09:00:00.000+0700", "Replaced the cable")
                .replace("{\"displayName\"", "{\"accountId\":\"user-2\",\"displayName\"");
        searchReturns("{\"issues\":["
                + issue(
                        "KAN-7",
                        "2026-10-02T10:15:30.000+0700",
                        null,
                        "{\"comments\":[" + comment + "," + comment + "],\"total\":2}")
                + "],\"isLast\":true}");
        jira.expect(requestTo(GATEWAY + "/rest/api/3/myself")).andRespond(withStatus(HttpStatus.UNAUTHORIZED));

        assertThat(firstPage().issues().get(0).comments())
                .extracting(IssueComment::automatic)
                .containsExactly(false, false);
    }

    @Test
    void stopsAskingForCommentsAtAnEmptyPage_AC_001_2() {
        searchReturns("{\"issues\":["
                + issue("KAN-7", "2026-10-02T10:15:30.000+0700", null, "{\"comments\":[],\"total\":3}")
                + "],\"isLast\":true}");
        jira.expect(requestTo(COMMENTS + "?startAt=0&maxResults=100"))
                .andRespond(json("{\"comments\":[],\"total\":3}"));

        assertThat(firstPage().issues().get(0).comments()).isEmpty();
    }

    @Test
    void AC_001_7_reportsAJiraErrorWithItsStatusOnlyAndNeverTheToken(CapturedOutput output) {
        searchRequest()
                .andRespond(withStatus(HttpStatus.UNAUTHORIZED).body("{\"errorMessages\":[\"bad " + TOKEN + "\"]}"));

        assertThatThrownBy(this::firstPage)
                .isInstanceOf(JiraUnavailableException.class)
                .hasFieldOrPropertyWithValue("reason", "Jira answered HTTP 401")
                .hasMessageNotContaining(TOKEN)
                .hasNoCause();
        assertThat(output.getAll()).doesNotContain(TOKEN);
    }

    static Stream<Arguments> unusableAnswers() {
        String noDate = "{\"issues\":[{\"key\":\"KAN-1\",\"fields\":{\"summary\":\"No date\","
                + "\"resolutiondate\":null,\"comment\":" + NO_COMMENTS + "}}],\"isLast\":true}";
        return Stream.of(
                Arguments.of(json("{not json"), "Jira did not answer (JsonParseException)"),
                Arguments.of(json(""), "Jira answered without a usable body"),
                Arguments.of(json("[]"), "Jira answered without a usable body"),
                Arguments.of(json(noDate), "Jira answered without a date"),
                Arguments.of(withException(new IOException("Connection reset")), "Jira did not answer (IOException)"),
                Arguments.of(
                        withException(new SocketTimeoutException("Read timed out")),
                        "Jira did not answer (SocketTimeoutException)"));
    }

    @ParameterizedTest
    @MethodSource("unusableAnswers")
    void reportsABrokenAnswerASlowOrAClosedConnection_AC_001_7(ResponseCreator answer, String reason) {
        searchRequest().andRespond(answer);

        assertThatThrownBy(this::firstPage)
                .isInstanceOf(JiraUnavailableException.class)
                .hasFieldOrPropertyWithValue("reason", reason);
    }

    @Test
    void AC_001_7_enforcesTheReadTimeoutAgainstASlowServer() throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/rest/api/3/search/jql", exchange -> {
            try (exchange) {
                try {
                    Thread.sleep(1500);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
                byte[] body = EMPTY_PAGE.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body);
            }
        });
        try {
            server.start();
            String localUrl = "http://127.0.0.1:" + server.getAddress().getPort();
            RestClient.Builder realClient = JiraRestIssueSource.clientBuilder(
                            Duration.ofSeconds(1), Duration.ofMillis(300))
                    .uriBuilderFactory(new DefaultUriBuilderFactory(localUrl));
            JiraRestIssueSource slow = new JiraRestIssueSource(
                    () -> Optional.of(new JiraAccount(SITE_URL, CLOUD_ID, TOKEN)), realClient, Thread::sleep, clock);

            assertThatThrownBy(() -> slow.pull("KAN", FROM, TO, DEADLINE).page(null))
                    .isInstanceOf(JiraUnavailableException.class)
                    .hasFieldOrPropertyWithValue("reason", "Jira did not answer (SocketTimeoutException)");
        } finally {
            server.stop(0);
        }
    }

    @Test
    void reportsAWorkspaceWithoutAServiceAccountWithoutCallingJira_AC_001_7_AC_001_14_BUG_308() {
        JiraRestIssueSource unset = source(null);

        assertThatThrownBy(() -> unset.pull("KAN", FROM, TO, DEADLINE).page(null))
                .isInstanceOf(JiraUnavailableException.class)
                .hasFieldOrPropertyWithValue("reason", "The Jira connection is not configured");
        assertThatThrownBy(() -> new JiraRestIssueSource(() -> Optional.empty(), clock).pull("KAN", FROM, TO, DEADLINE))
                .isInstanceOf(JiraUnavailableException.class)
                .hasFieldOrPropertyWithValue("reason", "The Jira connection is not configured");
        assertThat(sleeps).isEmpty();
    }

    @Test
    void readsTheWorkspaceAccountAgainForEveryPull_AC_001_12_BUG_308() {
        String otherCloud = "2324a887-45db-1bf4-1e99-ef0ff456d421";
        var accounts = new java.util.ArrayDeque<>(List.of(
                new JiraAccount(SITE_URL, CLOUD_ID, TOKEN),
                new JiraAccount("https://other.atlassian.net", otherCloud, "replaced-token")));
        JiraRestIssueSource source =
                new JiraRestIssueSource(() -> Optional.of(accounts.poll()), builder, sleeps::add, clock);
        jira.expect(requestTo(startsWith(SEARCH)))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN))
                .andRespond(json("{\"issues\":["
                        + issue("KAN-7", "2026-10-10T10:00:00.000+0700", null, "{\"comments\":[]}")
                        + "],\"isLast\":true}"));
        jira.expect(requestTo(startsWith("https://api.atlassian.com/ex/jira/" + otherCloud + "/rest/api/3/search/jql")))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer replaced-token"))
                .andRespond(json(EMPTY_PAGE));

        assertThat(source.pull("KAN", FROM, TO, DEADLINE).page(null).issues())
                .extracting(JiraIssue::url)
                .containsExactly(SITE_URL + "/browse/KAN-7");
        assertThat(source.pull("KAN", FROM, TO, DEADLINE).page(null).issues()).isEmpty();
    }

    @Test
    void readsTheWorkspaceAccountOnceForAllPagesOfOnePull_AC_001_12_BUG_311() {
        int[] reads = {0};
        JiraRestIssueSource source = new JiraRestIssueSource(
                () -> {
                    reads[0]++;
                    return Optional.of(new JiraAccount(SITE_URL, CLOUD_ID, TOKEN));
                },
                builder,
                sleeps::add,
                clock);
        searchReturns("{\"issues\":[],\"nextPageToken\":\"page-2\",\"isLast\":false}");
        searchRequest().andExpect(queryParam("nextPageToken", "page-2")).andRespond(json(EMPTY_PAGE));

        JiraIssueSource.Pull pull = source.pull("KAN", FROM, TO, DEADLINE);
        assertThat(pull.page(null).nextPageToken()).isEqualTo("page-2");
        assertThat(pull.page("page-2").nextPageToken()).isNull();

        assertThat(reads[0]).isEqualTo(1);
    }

    @Test
    void refusesAProjectKeyThatCouldChangeTheQuery_AC_001_7() {
        assertThatThrownBy(() -> source().pull(null, FROM, TO, DEADLINE).page(null))
                .isInstanceOf(JiraUnavailableException.class);
        assertThatThrownBy(() -> source().pull("KAN\" OR project = \"OPS", FROM, TO, DEADLINE)
                        .page(null))
                .isInstanceOf(JiraUnavailableException.class);
    }

    static Stream<Arguments> retriedAnswers() {
        ResponseCreator withoutHeaders = request -> {
            throw new RestClientResponseException("Too Many Requests", 429, "Too Many Requests", null, null, null);
        };
        return Stream.of(
                Arguments.of(withStatus(HttpStatus.TOO_MANY_REQUESTS), Duration.ofSeconds(1)),
                Arguments.of(withoutHeaders, Duration.ofSeconds(1)),
                Arguments.of(
                        withStatus(HttpStatus.SERVICE_UNAVAILABLE).header("Retry-After", "5"), Duration.ofSeconds(5)));
    }

    @ParameterizedTest
    @MethodSource("retriedAnswers")
    void AC_001_11_retriesOnceAfterTheWaitJiraAsksFor(ResponseCreator answer, Duration wait) {
        searchRequest().andRespond(answer);
        searchReturns(EMPTY_PAGE);

        assertThat(firstPage().issues()).isEmpty();
        assertThat(sleeps).containsExactly(wait);
    }

    static Stream<Arguments> answersNotRetried() {
        return Stream.of(
                Arguments.of(withStatus(HttpStatus.SERVICE_UNAVAILABLE), 503),
                Arguments.of(withStatus(HttpStatus.TOO_MANY_REQUESTS).header("Retry-After", "6"), 429),
                Arguments.of(
                        withStatus(HttpStatus.TOO_MANY_REQUESTS).header("Retry-After", "Wed, 21 Oct 2026 07:28:00 GMT"),
                        429));
    }

    @ParameterizedTest
    @MethodSource("answersNotRetried")
    void AC_001_11_failsAtOnceWithoutAUsableShortRetryAfter(ResponseCreator answer, int status) {
        searchRequest().andRespond(answer);

        assertThatThrownBy(this::firstPage)
                .isInstanceOf(JiraUnavailableException.class)
                .hasFieldOrPropertyWithValue("reason", "Jira answered HTTP " + status);
        assertThat(sleeps).isEmpty();
    }

    @Test
    void AC_001_11_stopsWaitingWhenTheThreadIsInterrupted() {
        searchRequest().andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS).header("Retry-After", "1"));
        JiraRestIssueSource interrupting = new JiraRestIssueSource(
                () -> Optional.of(new JiraAccount(SITE_URL, CLOUD_ID, TOKEN)),
                builder,
                delay -> {
                    throw new InterruptedException("stop");
                },
                clock);
        try {
            assertThatThrownBy(
                            () -> interrupting.pull("KAN", FROM, TO, DEADLINE).page(null))
                    .isInstanceOf(JiraUnavailableException.class)
                    .hasFieldOrPropertyWithValue("reason", "Jira did not answer (InterruptedException)");
            assertThat(Thread.currentThread().isInterrupted()).isTrue();
        } finally {
            Thread.interrupted();
        }
    }

    @Test
    void AC_001_11_failsAfterExactlyThree429Requests(CapturedOutput output) {
        for (int attempt = 0; attempt < 3; attempt++) {
            searchRequest()
                    .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS)
                            .header("Retry-After", "2")
                            .body(TOKEN));
        }

        assertThatThrownBy(this::firstPage)
                .isInstanceOf(JiraUnavailableException.class)
                .hasFieldOrPropertyWithValue("reason", "Jira answered HTTP 429")
                .hasMessageNotContaining(TOKEN)
                .hasNoCause();
        assertThat(sleeps).containsExactly(Duration.ofSeconds(2), Duration.ofSeconds(2));
        assertThat(output.getAll()).doesNotContain(TOKEN);
    }

    @Test
    void AC_001_11_retriesEachCommentPageIndependentlyOfSearch() {
        searchRequest().andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));
        searchRequest().andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));
        searchReturns("{\"issues\":["
                + issue("KAN-7", "2026-10-02T10:15:30.000+0700", null, "{\"comments\":[],\"total\":2}")
                + "],\"isLast\":true}");
        for (int offset = 0; offset < 2; offset++) {
            String url = COMMENTS + "?startAt=" + offset + "&maxResults=100";
            for (int attempt = 0; attempt < 2; attempt++) {
                jira.expect(requestTo(url))
                        .andExpect(header("Authorization", "Bearer " + TOKEN))
                        .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE).header("Retry-After", "0"));
            }
            jira.expect(requestTo(url))
                    .andExpect(header("Authorization", "Bearer " + TOKEN))
                    .andRespond(json("{\"comments\":["
                            + comment("Lan", "2026-10-02T09:00:00.000+0700", "comment " + offset) + "],\"total\":2}"));
        }

        assertThat(firstPage().issues().get(0).comments())
                .extracting(IssueComment::body)
                .containsExactly("comment 0", "comment 1");
        assertThat(sleeps)
                .containsExactly(
                        Duration.ofSeconds(1),
                        Duration.ofSeconds(1),
                        Duration.ZERO,
                        Duration.ZERO,
                        Duration.ZERO,
                        Duration.ZERO);
    }

    @Test
    void readsWhetherEachIssueHasAJiraSecurityLevel_AC_011_2() {
        String restricted = "{\"key\":\"KAN-1\",\"fields\":{\"summary\":\"Restricted\","
                + "\"resolutiondate\":\"2026-10-02T10:15:30.000+0700\","
                + "\"comment\":" + NO_COMMENTS + ","
                + "\"security\":{\"id\":\"10000\",\"name\":\"Confidential\"}}}";
        String nullSecurity = "{\"key\":\"KAN-2\",\"fields\":{\"summary\":\"Open\","
                + "\"resolutiondate\":\"2026-10-03T10:15:30.000+0700\","
                + "\"comment\":" + NO_COMMENTS + ","
                + "\"security\":null}}";
        String missingSecurity = issue("KAN-3", "2026-10-04T10:15:30.000+0700", null, NO_COMMENTS);
        searchReturns("{\"issues\":[" + restricted + "," + nullSecurity + "," + missingSecurity + "],\"isLast\":true}");

        assertThat(firstPage().issues())
                .extracting(JiraIssue::key, JiraIssue::hasSecurityLevel)
                .containsExactly(tuple("KAN-1", true), tuple("KAN-2", false), tuple("KAN-3", false));
    }

    static Stream<JiraAccount> incompleteAccounts() {
        return Stream.of(
                new JiraAccount(null, CLOUD_ID, TOKEN),
                new JiraAccount(" ", CLOUD_ID, TOKEN),
                new JiraAccount("http://example.atlassian.net", CLOUD_ID, TOKEN),
                new JiraAccount(SITE_URL, null, TOKEN),
                new JiraAccount(SITE_URL, " ", TOKEN),
                new JiraAccount(SITE_URL, "test-cloud-id", TOKEN),
                new JiraAccount(SITE_URL, CLOUD_ID + "/../x", TOKEN),
                new JiraAccount(SITE_URL, CLOUD_ID, null),
                new JiraAccount(SITE_URL, CLOUD_ID, " "));
    }

    @ParameterizedTest
    @MethodSource("incompleteAccounts")
    void AC_001_14_requiresEveryPartOfTheAccount_BUG_308(JiraAccount account) {
        JiraRestIssueSource unset = source(account);

        assertThatThrownBy(() -> unset.pull("KAN", FROM, TO, DEADLINE).page(null))
                .isInstanceOf(JiraUnavailableException.class)
                .hasFieldOrPropertyWithValue("reason", "The Jira connection is not configured");
        assertThat(sleeps).isEmpty();
    }
}
