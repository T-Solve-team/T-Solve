package vn.tsolve.tracker.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withResourceNotFound;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.NullNode;
import java.lang.reflect.RecordComponent;
import java.net.SocketTimeoutException;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import vn.tsolve.tracker.dto.JiraAccount;
import vn.tsolve.tracker.dto.TrackerAssigneeChange;
import vn.tsolve.tracker.dto.TrackerCommentMeta;
import vn.tsolve.tracker.exception.JiraRejectedException;
import vn.tsolve.tracker.exception.JiraUnavailableException;

/** STORY-018: countdown Jira reads and writes through the Atlassian gateway. */
@ExtendWith(OutputCaptureExtension.class)
class JiraClientCountdownTest {

    private static final String CLOUD_ID = "1324a887-45db-1bf4-1e99-ef0ff456d421";
    private static final JiraAccount ACCOUNT = new JiraAccount("https://acme.atlassian.net", CLOUD_ID, "secret-token");
    private static final String BEARER = "Bearer secret-token";
    private static final String GATEWAY = "https://api.atlassian.com/ex/jira/" + CLOUD_ID;
    private static final String COMMENT_URL = GATEWAY + "/rest/api/3/issue/ITSUP-1/comment";
    private static final String PROPERTY_URL = GATEWAY + "/rest/api/3/issue/ITSUP-1/properties/tsolve.assist";
    private static final String TRANSITIONS_URL = GATEWAY + "/rest/api/3/issue/ITSUP-1/transitions";
    private static final Instant SINCE = Instant.parse("2026-12-09T10:00:00Z");
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private MockRestServiceServer jira;
    private JiraClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        jira = MockRestServiceServer.bindTo(builder).build();
        client = new JiraClient(builder);
    }

    private static String commentsUrl(int startAt) {
        return GATEWAY + "/rest/api/3/issue/ITSUP-1/comment?orderBy=-created&startAt=" + startAt + "&maxResults=100";
    }

    private static String changelogUrl(int startAt) {
        return GATEWAY + "/rest/api/3/issue/ITSUP-1/changelog?startAt=" + startAt + "&maxResults=100";
    }

    @Test
    void readsCommentAuthorsAfterSinceAndStopsAtCutoff_AC_018_4_AC_018_5() {
        jira.expect(requestTo(commentsUrl(0)))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("Authorization", BEARER))
                .andExpect(request -> assertThat(request.getHeaders().get("Authorization"))
                        .containsExactly(BEARER)
                        .noneMatch(value -> value.startsWith("Basic")))
                .andExpect(header("Accept", MediaType.APPLICATION_JSON_VALUE))
                .andRespond(withSuccess("""
                        {
                          "startAt": 0,
                          "maxResults": 100,
                          "total": 250,
                          "comments": [
                            {"id": "4", "author": {"accountId": "acc-reporter"}, "created": "2026-12-09T17:30:00.000+0700"},
                            {"id": "3", "author": {"accountId": "acc-resolver"}, "created": "2026-12-09T10:05:00.500+0000"},
                            {"id": "2", "author": null, "created": "2026-12-09T10:00:01Z"},
                            {"id": "1", "author": {"accountId": "acc-bot"}, "created": "2026-12-09T10:00:00.000+0000"},
                            {"id": "0", "author": {"accountId": "acc-old"}, "created": "2026-12-09T09:59:59Z"}
                          ]
                        }
                        """, MediaType.APPLICATION_JSON));

        List<TrackerCommentMeta> comments = client.commentAuthorsSince(ACCOUNT, "ITSUP-1", SINCE);

        assertThat(comments)
                .containsExactly(
                        new TrackerCommentMeta("acc-reporter", Instant.parse("2026-12-09T10:30:00Z")),
                        new TrackerCommentMeta("acc-resolver", Instant.parse("2026-12-09T10:05:00.500Z")),
                        new TrackerCommentMeta(null, Instant.parse("2026-12-09T10:00:01Z")));
        jira.verify();
    }

    @Test
    void pagesCommentAuthorsNewestFirstUntilOlderThanSince_E102_AC_018_4_AC_018_5() {
        String firstPageItems = IntStream.range(0, 100)
                .mapToObj(i -> "{\"id\":\"" + (300 - i) + "\",\"author\":{\"accountId\":\"acc-" + i
                        + "\"},\"created\":\"2026-12-09T12:00:00.000+0000\"}")
                .collect(Collectors.joining(","));
        jira.expect(requestTo(commentsUrl(0)))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(
                        "{\"startAt\":0,\"maxResults\":100,\"total\":300,\"comments\":[" + firstPageItems + "]}",
                        MediaType.APPLICATION_JSON));
        jira.expect(requestTo(commentsUrl(100)))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("""
                        {
                          "startAt": 100,
                          "maxResults": 100,
                          "total": 300,
                          "comments": [
                            {"id": "199", "author": {"accountId": "acc-page2"}, "created": "2026-12-09T10:10:00+00:00"},
                            {"id": "198", "author": {"accountId": "acc-old"}, "created": "2026-12-09T09:50:00Z"}
                          ]
                        }
                        """, MediaType.APPLICATION_JSON));

        List<TrackerCommentMeta> comments = client.commentAuthorsSince(ACCOUNT, "ITSUP-1", SINCE);

        assertThat(comments).hasSize(101);
        assertThat(comments.get(100))
                .isEqualTo(new TrackerCommentMeta("acc-page2", Instant.parse("2026-12-09T10:10:00Z")));
        jira.verify();
    }

    @Test
    void capsCommentAuthorReadsAtTenPages_E102_AC_018_4_AC_018_5() {
        for (int page = 0; page < 10; page++) {
            int startAt = page * 100;
            String item = "{\"id\":\"" + page + "\",\"author\":{\"accountId\":\"acc-" + page
                    + "\"},\"created\":\"2026-12-09T11:00:00Z\"}";
            String pageItems = IntStream.range(0, 100).mapToObj(i -> item).collect(Collectors.joining(","));
            jira.expect(requestTo(commentsUrl(startAt)))
                    .andExpect(method(HttpMethod.GET))
                    .andRespond(withSuccess(
                            "{\"startAt\":" + startAt + ",\"maxResults\":100,\"total\":1200,\"comments\":[" + pageItems
                                    + "]}",
                            MediaType.APPLICATION_JSON));
        }

        List<TrackerCommentMeta> comments = client.commentAuthorsSince(ACCOUNT, "ITSUP-1", SINCE);

        assertThat(comments).hasSize(1000);
        jira.verify();
    }

    @Test
    void keepsCommentBodySecretsOutOfDtosLogsAndExceptions_E101_AC_021_7(CapturedOutput output) {
        assertThat(Arrays.stream(TrackerCommentMeta.class.getRecordComponents()).map(RecordComponent::getName))
                .containsExactly("authorAccountId", "created");

        String secretMarker = "SECRET-COMMENT-BODY-MARKER";
        jira.expect(requestTo(commentsUrl(0)))
                .andRespond(withSuccess("""
                        {
                          "startAt": 0,
                          "maxResults": 100,
                          "total": 1,
                          "comments": [
                            {
                              "id": "10",
                              "author": {"accountId": "acc-reporter", "emailAddress": "reporter@acme.test"},
                              "created": "2026-12-09T11:00:00.000+0000",
                              "body": {
                                "type": "doc",
                                "version": 1,
                                "content": [
                                  {"type": "paragraph", "content": [{"type": "text", "text": "%s"}]}
                                ]
                              }
                            }
                          ]
                        }
                        """.formatted(secretMarker), MediaType.APPLICATION_JSON));

        List<TrackerCommentMeta> comments = client.commentAuthorsSince(ACCOUNT, "ITSUP-1", SINCE);

        assertThat(comments)
                .containsExactly(new TrackerCommentMeta("acc-reporter", Instant.parse("2026-12-09T11:00:00Z")));
        assertThat(comments.toString()).doesNotContain(secretMarker, "reporter@acme.test", "secret-token");
        assertThat(output.getAll()).doesNotContain(secretMarker, "reporter@acme.test", "secret-token");
        jira.verify();

        jira.reset();
        jira.expect(requestTo(commentsUrl(0)))
                .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR)
                        .body("secret-token reporter@acme.test " + secretMarker));

        assertThatThrownBy(() -> client.commentAuthorsSince(ACCOUNT, "ITSUP-1", SINCE))
                .isInstanceOfSatisfying(JiraUnavailableException.class, failure -> assertThat(failure.getStatus())
                        .isEqualTo(500))
                .hasMessageNotContaining(secretMarker)
                .hasMessageNotContaining("reporter@acme.test")
                .hasMessageNotContaining("secret-token")
                .hasNoCause();
        assertThat(output.getAll()).doesNotContain(secretMarker, "reporter@acme.test", "secret-token");
        jira.verify();
    }

    @Test
    void readsAssigneeChangesAfterSinceSkippingOtherFieldsAndEarlierEntries_AC_018_5(CapturedOutput output) {
        jira.expect(requestTo(changelogUrl(0)))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("Authorization", BEARER))
                .andExpect(request -> assertThat(request.getHeaders().get("Authorization"))
                        .containsExactly(BEARER)
                        .noneMatch(value -> value.startsWith("Basic")))
                .andExpect(header("Accept", MediaType.APPLICATION_JSON_VALUE))
                .andRespond(withSuccess("""
                        {
                          "startAt": 0,
                          "maxResults": 100,
                          "total": 5,
                          "isLast": true,
                          "values": [
                            {
                              "id": "1",
                              "author": {"accountId": "acc-default"},
                              "created": "2026-12-09T09:00:00.000+0000",
                              "items": [{"field": "assignee", "fromString": null, "toString": "Default"}]
                            },
                            {
                              "id": "2",
                              "author": {"accountId": "acc-equal"},
                              "created": "2026-12-09T10:00:00Z",
                              "items": [{"field": "assignee", "fromString": "Default", "toString": "Equal"}]
                            },
                            {
                              "id": "3",
                              "author": {"accountId": "acc-status"},
                              "created": "2026-12-09T10:15:00Z",
                              "items": [{"field": "description", "toString": "CHANGELOG-SECRET-MARKER"}]
                            },
                            {
                              "id": "4",
                              "author": {"accountId": "acc-person"},
                              "created": "2026-12-09T10:30:00.000+0000",
                              "items": [
                                {"field": "status", "fromString": "Open", "toString": "In Progress"},
                                {"field": "assignee", "fromString": null, "toString": "CHANGELOG-SECRET-MARKER"}
                              ]
                            },
                            {
                              "id": "5",
                              "author": {"accountId": "acc-pm"},
                              "created": "2026-12-09T18:00:00.000+0700",
                              "items": [{"field": "assignee", "fromString": "Alice", "toString": "Bob"}]
                            }
                          ]
                        }
                        """, MediaType.APPLICATION_JSON));

        List<TrackerAssigneeChange> changes = client.assigneeChangesSince(ACCOUNT, "ITSUP-1", SINCE);

        assertThat(changes)
                .containsExactly(
                        new TrackerAssigneeChange("acc-person", Instant.parse("2026-12-09T10:30:00Z")),
                        new TrackerAssigneeChange("acc-pm", Instant.parse("2026-12-09T11:00:00Z")));
        assertThat(changes.toString()).doesNotContain("CHANGELOG-SECRET-MARKER", "secret-token");
        assertThat(output.getAll()).doesNotContain("CHANGELOG-SECRET-MARKER", "secret-token");
        jira.verify();
    }

    @Test
    void pagesAssigneeChangesAndCapsAtTenPages_E102_AC_018_5() {
        String oldEntries = IntStream.range(0, 100)
                .mapToObj(i -> "{\"id\":\"" + i + "\",\"author\":{\"accountId\":\"acc-old\"},"
                        + "\"created\":\"2026-12-09T09:00:00Z\",\"items\":[{\"field\":\"assignee\"}]}")
                .collect(Collectors.joining(","));
        jira.expect(requestTo(changelogUrl(0)))
                .andRespond(withSuccess(
                        "{\"startAt\":0,\"maxResults\":100,\"total\":101,\"isLast\":false,\"values\":[" + oldEntries
                                + "]}",
                        MediaType.APPLICATION_JSON));
        jira.expect(requestTo(changelogUrl(100))).andRespond(withSuccess("""
                        {
                          "startAt": 100,
                          "maxResults": 100,
                          "total": 101,
                          "isLast": true,
                          "values": [
                            {
                              "id": "100",
                              "author": {"accountId": "acc-page2"},
                              "created": "2026-12-09T10:45:00Z",
                              "items": [{"field": "assignee"}]
                            }
                          ]
                        }
                        """, MediaType.APPLICATION_JSON));

        assertThat(client.assigneeChangesSince(ACCOUNT, "ITSUP-1", SINCE))
                .containsExactly(new TrackerAssigneeChange("acc-page2", Instant.parse("2026-12-09T10:45:00Z")));
        jira.verify();

        jira.reset();
        for (int page = 0; page < 10; page++) {
            int startAt = page * 100;
            String entry = "{\"id\":\"" + page + "\",\"author\":{\"accountId\":\"acc-" + page
                    + "\"},\"created\":\"2026-12-09T11:00:00Z\",\"items\":[{\"field\":\"assignee\"}]}";
            String entries = IntStream.range(0, 100).mapToObj(i -> entry).collect(Collectors.joining(","));
            jira.expect(requestTo(changelogUrl(startAt)))
                    .andRespond(withSuccess(
                            "{\"startAt\":" + startAt + ",\"maxResults\":100,\"total\":1200,\"isLast\":false,"
                                    + "\"values\":[" + entries + "]}",
                            MediaType.APPLICATION_JSON));
        }

        assertThat(client.assigneeChangesSince(ACCOUNT, "ITSUP-1", SINCE)).hasSize(1000);
        jira.verify();
    }

    @Test
    void readsIssuePropertyValueAndReturnsEmptyOn404OrNullValue_AC_018_7() {
        jira.expect(requestTo(PROPERTY_URL))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("Authorization", BEARER))
                .andExpect(header("Accept", MediaType.APPLICATION_JSON_VALUE))
                .andRespond(withSuccess("""
                        {
                          "key": "tsolve.assist",
                          "value": {"commented": "2026-12-09T09:00:00Z", "reminded": "2026-12-09T17:00:00Z"}
                        }
                        """, MediaType.APPLICATION_JSON));

        Optional<JsonNode> property = client.issueProperty(ACCOUNT, "ITSUP-1", "tsolve.assist");

        assertThat(property).hasValueSatisfying(value -> {
            assertThat(value.path("commented").asText()).isEqualTo("2026-12-09T09:00:00Z");
            assertThat(value.path("reminded").asText()).isEqualTo("2026-12-09T17:00:00Z");
        });
        jira.verify();

        jira.reset();
        jira.expect(requestTo(PROPERTY_URL)).andExpect(method(HttpMethod.GET)).andRespond(withResourceNotFound());

        assertThat(client.issueProperty(ACCOUNT, "ITSUP-1", "tsolve.assist")).isEmpty();
        jira.verify();

        jira.reset();
        jira.expect(requestTo(PROPERTY_URL))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("{\"key\":\"tsolve.assist\",\"value\":null}", MediaType.APPLICATION_JSON));

        assertThat(client.issueProperty(ACCOUNT, "ITSUP-1", "tsolve.assist")).isEmpty();
        jira.verify();
    }

    @Test
    void putsIssuePropertyValueThroughTheGateway_AC_018_7() {
        JsonNode value = MAPPER.createObjectNode()
                .put("commented", "2026-12-09T09:00:00Z")
                .put("reminded", "2026-12-09T17:00:00Z");
        jira.expect(requestTo(PROPERTY_URL))
                .andExpect(method(HttpMethod.PUT))
                .andExpect(header("Authorization", BEARER))
                .andExpect(request -> assertThat(request.getHeaders().get("Authorization"))
                        .containsExactly(BEARER)
                        .noneMatch(headerValue -> headerValue.startsWith("Basic")))
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(content()
                        .json("{\"commented\":\"2026-12-09T09:00:00Z\",\"reminded\":\"2026-12-09T17:00:00Z\"}", true))
                .andRespond(withStatus(HttpStatus.OK));

        client.setIssueProperty(ACCOUNT, "ITSUP-1", "tsolve.assist", value);
        jira.verify();

        jira.reset();
        jira.expect(requestTo(PROPERTY_URL))
                .andExpect(method(HttpMethod.PUT))
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(content()
                        .json("{\"commented\":\"2026-12-09T09:00:00Z\",\"reminded\":\"2026-12-09T17:00:00Z\"}", true))
                .andRespond(withStatus(HttpStatus.CREATED));

        client.setIssueProperty(ACCOUNT, "ITSUP-1", "tsolve.assist", value);
        jira.verify();
    }

    @Test
    void sendsCustomerVisiblePropertyOnlyWhenVisible_TR9_AC_016_4_AC_018_1() {
        jira.expect(requestTo(COMMENT_URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", BEARER))
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(content().json("""
                        {
                          "body": {
                            "type": "doc",
                            "version": 1,
                            "content": [
                              {"type": "paragraph", "content": [{"type": "text", "text": "T-Solve reminder:"}]}
                            ]
                          },
                          "properties": [
                            {"key": "sd.public.comment", "value": {"internal": false}}
                          ]
                        }
                        """, true))
                .andRespond(withSuccess("{\"id\":\"10099\"}", MediaType.APPLICATION_JSON));

        assertThat(client.addComment(ACCOUNT, "ITSUP-1", List.of("T-Solve reminder:"), true))
                .isEqualTo("10099");
        jira.verify();

        jira.reset();
        jira.expect(requestTo(COMMENT_URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", BEARER))
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(content().json("""
                        {
                          "body": {
                            "type": "doc",
                            "version": 1,
                            "content": [
                              {"type": "paragraph", "content": [{"type": "text", "text": "T-Solve reminder:"}]}
                            ]
                          }
                        }
                        """, true))
                .andRespond(withSuccess("{\"id\":\"10100\"}", MediaType.APPLICATION_JSON));

        assertThat(client.addComment(ACCOUNT, "ITSUP-1", List.of("T-Solve reminder:"), false))
                .isEqualTo("10100");
        jira.verify();
    }

    @Test
    void picksFirstDoneTransitionAndReturnsEmptyWhenNoneExists_AC_018_2() {
        jira.expect(requestTo(TRANSITIONS_URL))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("Authorization", BEARER))
                .andExpect(header("Accept", MediaType.APPLICATION_JSON_VALUE))
                .andRespond(withSuccess("""
                        {
                          "transitions": [
                            {"id": "11", "name": "In Progress", "to": {"statusCategory": {"key": "indeterminate"}}},
                            {"id": "21", "name": "Case Mismatch", "to": {"statusCategory": {"key": "Done"}}},
                            {"id": "31", "name": "Done", "to": {"statusCategory": {"key": "done"}}},
                            {"id": "41", "name": "Closed", "to": {"statusCategory": {"key": "done"}}}
                          ]
                        }
                        """, MediaType.APPLICATION_JSON));

        assertThat(client.doneTransition(ACCOUNT, "ITSUP-1")).contains("31");
        jira.verify();

        jira.reset();
        jira.expect(requestTo(TRANSITIONS_URL)).andRespond(withSuccess("""
                        {
                          "transitions": [
                            {"id": "11", "name": "To Do", "to": {"statusCategory": {"key": "new"}}},
                            {"id": "21", "name": "In Progress", "to": {"statusCategory": {"key": "indeterminate"}}}
                          ]
                        }
                        """, MediaType.APPLICATION_JSON));

        assertThat(client.doneTransition(ACCOUNT, "ITSUP-1")).isEmpty();
        jira.verify();

        jira.reset();
        jira.expect(requestTo(TRANSITIONS_URL))
                .andRespond(withSuccess("{\"transitions\": []}", MediaType.APPLICATION_JSON));

        assertThat(client.doneTransition(ACCOUNT, "ITSUP-1")).isEmpty();
        jira.verify();
    }

    @Test
    void postsTransitionIdThroughTheGateway_AC_018_2() {
        jira.expect(requestTo(TRANSITIONS_URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", BEARER))
                .andExpect(request -> assertThat(request.getHeaders().get("Authorization"))
                        .containsExactly(BEARER)
                        .noneMatch(value -> value.startsWith("Basic")))
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(content().json("{\"transition\":{\"id\":\"31\"}}", true))
                .andRespond(withStatus(HttpStatus.NO_CONTENT));

        client.transition(ACCOUNT, "ITSUP-1", "31");

        jira.verify();
    }

    @ParameterizedTest
    @ValueSource(ints = {400, 401, 403, 404})
    void reportsClientErrorsAsRejectedWithoutBody_AC_013_7_AC_021_7(int status) {
        String body = "secret-token bot@acme.test JIRA-BODY-SECRET";
        JsonNode propertyValue = MAPPER.createObjectNode().put("reminded", "2026-12-09T17:00:00Z");

        assertRejected(commentsUrl(0), status, body, () -> client.commentAuthorsSince(ACCOUNT, "ITSUP-1", SINCE));
        assertRejected(changelogUrl(0), status, body, () -> client.assigneeChangesSince(ACCOUNT, "ITSUP-1", SINCE));
        if (status != 404) {
            assertRejected(PROPERTY_URL, status, body, () -> client.issueProperty(ACCOUNT, "ITSUP-1", "tsolve.assist"));
        }
        assertRejected(
                PROPERTY_URL,
                status,
                body,
                () -> client.setIssueProperty(ACCOUNT, "ITSUP-1", "tsolve.assist", propertyValue));
        assertRejected(
                COMMENT_URL, status, body, () -> client.addComment(ACCOUNT, "ITSUP-1", List.of("Reminder"), true));
        assertRejected(TRANSITIONS_URL, status, body, () -> client.doneTransition(ACCOUNT, "ITSUP-1"));
        assertRejected(TRANSITIONS_URL, status, body, () -> client.transition(ACCOUNT, "ITSUP-1", "31"));
    }

    @ParameterizedTest
    @ValueSource(ints = {500, 503, 429})
    void reportsServerErrorsAndRateLimitsAsUnavailableWithoutBody_AC_013_7_AC_021_7(int status) {
        String body = "secret-token bot@acme.test JIRA-BODY-SECRET";
        JsonNode propertyValue = MAPPER.createObjectNode().put("reminded", "2026-12-09T17:00:00Z");

        assertUnavailable(commentsUrl(0), status, body, () -> client.commentAuthorsSince(ACCOUNT, "ITSUP-1", SINCE));
        assertUnavailable(changelogUrl(0), status, body, () -> client.assigneeChangesSince(ACCOUNT, "ITSUP-1", SINCE));
        assertUnavailable(PROPERTY_URL, status, body, () -> client.issueProperty(ACCOUNT, "ITSUP-1", "tsolve.assist"));
        assertUnavailable(
                PROPERTY_URL,
                status,
                body,
                () -> client.setIssueProperty(ACCOUNT, "ITSUP-1", "tsolve.assist", propertyValue));
        assertUnavailable(
                COMMENT_URL, status, body, () -> client.addComment(ACCOUNT, "ITSUP-1", List.of("Reminder"), true));
        assertUnavailable(TRANSITIONS_URL, status, body, () -> client.doneTransition(ACCOUNT, "ITSUP-1"));
        assertUnavailable(TRANSITIONS_URL, status, body, () -> client.transition(ACCOUNT, "ITSUP-1", "31"));
    }

    @Test
    void reportsTimeoutAsUnavailableWithoutCauseOrBody_AC_013_7_AC_021_7() {
        JsonNode propertyValue = MAPPER.createObjectNode().put("reminded", "2026-12-09T17:00:00Z");

        assertTimeout(commentsUrl(0), () -> client.commentAuthorsSince(ACCOUNT, "ITSUP-1", SINCE));
        assertTimeout(changelogUrl(0), () -> client.assigneeChangesSince(ACCOUNT, "ITSUP-1", SINCE));
        assertTimeout(PROPERTY_URL, () -> client.issueProperty(ACCOUNT, "ITSUP-1", "tsolve.assist"));
        assertTimeout(PROPERTY_URL, () -> client.setIssueProperty(ACCOUNT, "ITSUP-1", "tsolve.assist", propertyValue));
        assertTimeout(COMMENT_URL, () -> client.addComment(ACCOUNT, "ITSUP-1", List.of("Reminder"), true));
        assertTimeout(TRANSITIONS_URL, () -> client.doneTransition(ACCOUNT, "ITSUP-1"));
        assertTimeout(TRANSITIONS_URL, () -> client.transition(ACCOUNT, "ITSUP-1", "31"));
    }

    @Test
    void reportsMalformedResponsesAsUnavailable_AC_013_7() {
        for (String badComments : List.of(
                "{}",
                "{\"comments\":null}",
                "{\"comments\":[{\"author\":{\"accountId\":\"a\"}}]}",
                "{\"comments\":[{\"author\":{\"accountId\":\"a\"},\"created\":\"not-a-time\"}]}",
                "{not json")) {
            assertMalformed(commentsUrl(0), badComments, () -> client.commentAuthorsSince(ACCOUNT, "ITSUP-1", SINCE));
        }
        for (String badChangelog : List.of(
                "{}",
                "{\"values\":null}",
                "{\"values\":[{\"created\":\"not-a-time\",\"items\":[]}]}",
                "{\"values\":[{\"created\":\"2026-12-09T11:00:00Z\",\"items\":\"bad\"}]}",
                "{not json")) {
            assertMalformed(
                    changelogUrl(0), badChangelog, () -> client.assigneeChangesSince(ACCOUNT, "ITSUP-1", SINCE));
        }
        for (String badProperty : List.of("{}", "[]", "null", "", "{not json")) {
            assertMalformed(PROPERTY_URL, badProperty, () -> client.issueProperty(ACCOUNT, "ITSUP-1", "tsolve.assist"));
        }
        for (String badTransitions : List.of(
                "{}",
                "{\"transitions\":null}",
                "{\"transitions\":[{\"id\":\"\",\"to\":{\"statusCategory\":{\"key\":\"done\"}}}]}",
                "{\"transitions\":[{\"id\":31,\"to\":{\"statusCategory\":{\"key\":\"done\"}}}]}",
                "{not json")) {
            assertMalformed(TRANSITIONS_URL, badTransitions, () -> client.doneTransition(ACCOUNT, "ITSUP-1"));
        }
        assertMalformed(
                COMMENT_URL, "{}", () -> client.addComment(ACCOUNT, "ITSUP-1", List.of("T-Solve reminder:"), true));
    }

    @Test
    void rejectsMalformedCloudIdWithoutCallingJira_AC_012_9() {
        JiraAccount badAccount = new JiraAccount(ACCOUNT.siteUrl(), "not-a-uuid", ACCOUNT.apiToken());
        JsonNode propertyValue = MAPPER.createObjectNode().put("reminded", "2026-12-09T17:00:00Z");

        for (Runnable call : List.<Runnable>of(
                () -> client.commentAuthorsSince(badAccount, "ITSUP-1", SINCE),
                () -> client.assigneeChangesSince(badAccount, "ITSUP-1", SINCE),
                () -> client.issueProperty(badAccount, "ITSUP-1", "tsolve.assist"),
                () -> client.setIssueProperty(badAccount, "ITSUP-1", "tsolve.assist", propertyValue),
                () -> client.addComment(badAccount, "ITSUP-1", List.of("Reminder"), true),
                () -> client.doneTransition(badAccount, "ITSUP-1"),
                () -> client.transition(badAccount, "ITSUP-1", "31"))) {
            assertThatThrownBy(call::run)
                    .isInstanceOfSatisfying(JiraUnavailableException.class, failure -> assertThat(failure.getStatus())
                            .isZero())
                    .hasMessageNotContaining(badAccount.apiToken())
                    .hasNoCause();
        }
        jira.verify();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   "})
    void rejectsNullOrBlankArgumentsWithoutCallingJira_AC_018_2(String blank) {
        JsonNode propertyValue = MAPPER.createObjectNode().put("reminded", "2026-12-09T17:00:00Z");

        assertThatThrownBy(() -> client.commentAuthorsSince(ACCOUNT, blank, SINCE))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> client.commentAuthorsSince(ACCOUNT, "ITSUP-1", null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> client.assigneeChangesSince(ACCOUNT, blank, SINCE))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> client.assigneeChangesSince(ACCOUNT, "ITSUP-1", null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> client.issueProperty(ACCOUNT, blank, "tsolve.assist"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> client.issueProperty(ACCOUNT, "ITSUP-1", blank))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> client.setIssueProperty(ACCOUNT, blank, "tsolve.assist", propertyValue))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> client.setIssueProperty(ACCOUNT, "ITSUP-1", blank, propertyValue))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> client.setIssueProperty(ACCOUNT, "ITSUP-1", "tsolve.assist", null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> client.setIssueProperty(ACCOUNT, "ITSUP-1", "tsolve.assist", NullNode.getInstance()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> client.addComment(ACCOUNT, blank, List.of("Reminder"), true))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> client.addComment(ACCOUNT, "ITSUP-1", null, true))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> client.doneTransition(ACCOUNT, blank)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> client.transition(ACCOUNT, blank, "31")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> client.transition(ACCOUNT, "ITSUP-1", blank))
                .isInstanceOf(IllegalArgumentException.class);
        jira.verify();
    }

    private void assertRejected(String url, int status, String body, Runnable call) {
        jira.reset();
        jira.expect(requestTo(url))
                .andRespond(withStatus(HttpStatus.valueOf(status)).body(body));

        assertThatThrownBy(call::run)
                .isInstanceOfSatisfying(JiraRejectedException.class, failure -> assertThat(failure.getStatus())
                        .isEqualTo(status))
                .hasMessageNotContaining("secret-token")
                .hasMessageNotContaining("bot@acme.test")
                .hasMessageNotContaining("JIRA-BODY-SECRET")
                .hasNoCause();
        jira.verify();
    }

    private void assertUnavailable(String url, int status, String body, Runnable call) {
        jira.reset();
        jira.expect(requestTo(url))
                .andRespond(withStatus(HttpStatus.valueOf(status)).body(body));

        assertThatThrownBy(call::run)
                .isInstanceOfSatisfying(JiraUnavailableException.class, failure -> assertThat(failure.getStatus())
                        .isEqualTo(status))
                .hasMessageNotContaining("secret-token")
                .hasMessageNotContaining("bot@acme.test")
                .hasMessageNotContaining("JIRA-BODY-SECRET")
                .hasNoCause();
        jira.verify();
    }

    private void assertTimeout(String url, Runnable call) {
        jira.reset();
        jira.expect(requestTo(url)).andRespond(request -> {
            throw new SocketTimeoutException("Read timed out: JIRA-BODY-SECRET");
        });

        assertThatThrownBy(call::run)
                .isInstanceOfSatisfying(JiraUnavailableException.class, failure -> assertThat(failure.getStatus())
                        .isZero())
                .hasMessageNotContaining("JIRA-BODY-SECRET")
                .hasNoCause();
        jira.verify();
    }

    private void assertMalformed(String url, String body, Runnable call) {
        jira.reset();
        jira.expect(requestTo(url)).andRespond(withSuccess(body, MediaType.APPLICATION_JSON));

        assertThatThrownBy(call::run)
                .isInstanceOfSatisfying(JiraUnavailableException.class, failure -> assertThat(failure.getStatus())
                        .isZero())
                .hasNoCause();
        jira.verify();
    }
}
