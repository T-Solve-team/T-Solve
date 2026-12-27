package vn.tsolve.wiki.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.client.ResponseCreator;
import org.springframework.web.client.RestClient;
import vn.tsolve.wiki.exception.ConfluenceException;
import vn.tsolve.wiki.service.ConfluenceClient.Account;
import vn.tsolve.wiki.service.ConfluenceClient.Content;
import vn.tsolve.wiki.service.ConfluenceClient.Page;
import vn.tsolve.wiki.service.ConfluenceClient.TreeItem;

class ConfluenceClientTest {
    private static final String SITE = "https://acme.atlassian.net";
    private static final String API = SITE + "/wiki/api/v2";
    private static final String TOKEN = "secret-token-value";
    private static final Account ACCOUNT = new Account(SITE + "/", "bot@acme.test", TOKEN);
    private static final String SPACE = API + "/spaces?keys=SUP";
    private static final String SPACE_FOUND = "{\"results\":[{\"id\":\"77\",\"key\":\"SUP\"}]}";
    private static final String FIRST_PAGE = API + "/spaces/77/pages?status=current&body-format=storage&limit=50";
    private MockRestServiceServer confluence;
    private ConfluenceClient client;

    @BeforeEach
    void setUp() {
        var builder = RestClient.builder();
        confluence = MockRestServiceServer.bindTo(builder).build();
        client = new ConfluenceClient(builder);
    }

    @ParameterizedTest
    @ValueSource(strings = {SITE + "/", SITE})
    void readsTheSpaceWithBasicAuthAndOnlyGetWithoutExposingToken_AC_009_1_BUG_687(String siteUrl) {
        var account = new Account(siteUrl, "bot@acme.test", TOKEN);
        assertThat(account.toString()).doesNotContain(TOKEN);
        assertThat(new ConfluenceClient()).isNotNull();
        String basic = Base64.getEncoder().encodeToString(("bot@acme.test:" + TOKEN).getBytes(StandardCharsets.UTF_8));
        confluence
                .expect(requestTo(SPACE))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Basic " + basic))
                .andRespond(withSuccess(SPACE_FOUND, MediaType.APPLICATION_JSON));

        client.readSpace(account, "SUP");

        confluence.verify();
    }

    @ParameterizedTest
    @CsvSource({"401, UNAUTHORIZED", "403, FORBIDDEN", "404, FORBIDDEN", "410, UNREACHABLE", "500, UNREACHABLE"})
    void mapsARefusedSpaceToMsg50_AC_009_3(int status, String code) {
        confluence.expect(requestTo(SPACE)).andRespond(withStatus(HttpStatus.valueOf(status)));

        assertThatThrownBy(() -> client.readSpace(ACCOUNT, "SUP"))
                .isInstanceOfSatisfying(ConfluenceException.class, failure -> {
                    assertThat(failure.getCode()).isEqualTo("MSG50");
                    assertThat(failure.getErrorCode()).isEqualTo(code);
                    assertThat(failure.getHttpStatus()).isEqualTo(status);
                });
    }

    @ParameterizedTest
    @MethodSource("unreachableSpaceResponses")
    void mapsATimeoutOrEmptyBodyToUnreachableWithoutTheToken_AC_009_3(ResponseCreator response) {
        confluence.expect(requestTo(SPACE)).andRespond(response);

        assertThatThrownBy(() -> client.readSpace(ACCOUNT, "SUP"))
                .isInstanceOfSatisfying(ConfluenceException.class, failure -> {
                    assertThat(failure.getErrorCode()).isEqualTo("UNREACHABLE");
                    assertThat(failure.getHttpStatus()).isZero();
                    assertThat(failure).hasNoCause();
                    assertThat(failure.toString()).doesNotContain(TOKEN);
                });
    }

    private static Stream<Arguments> unreachableSpaceResponses() {
        return Stream.of(Arguments.of(withException(new SocketTimeoutException())), Arguments.of(withSuccess()));
    }

    @Test
    void refusesASpaceKeyThatV2DoesNotFind_AC_009_3_BUG_687() {
        answer(SPACE, "{\"results\":[]}");

        assertFails(() -> client.readSpace(ACCOUNT, "SUP"), "FORBIDDEN");
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"next\":null}", "{\"next\":\"   \"}"})
    void readsEveryPageFollowingNextLinksOnTheBoundSite_AC_009_7_BUG_687(String terminalLinks) {
        answer(SPACE, SPACE_FOUND);
        answer(FIRST_PAGE, """
                {"results":[{"id":"101","title":"Reset","parentId":null,"parentType":null,"authorId":"a:1",
                  "body":{"storage":{"value":"<p>Body</p>"}},
                  "version":{"createdAt":"2026-12-01T10:00:00.000Z","authorId":"a:2"},
                  "_links":{"webui":"/spaces/SUP/pages/101"}}],
                 "_links":{"base":"https://evil.example/wiki","next":"/wiki/api/v2/spaces/77/pages?cursor=abc%3D"}}
                """);
        answer(API + "/spaces/77/pages?cursor=abc%3D", """
                {"results":[{"id":"102","title":"Other","authorId":"a:3","body":{"storage":{"value":""}},
                  "version":{"createdAt":"2026-12-02T10:00:00.000Z","authorId":"a:2"},
                  "_links":{"webui":"/spaces/SUP/pages/102"}},
                 {"id":"103","title":"Hidden","authorId":"a:3","version":{"createdAt":"2026-12-02T10:00:00.000Z",
                  "authorId":"a:3"},"_links":{"webui":"/spaces/SUP/pages/103"}}],"_links":%s}
                """.formatted(terminalLinks));
        answer(SITE + "/wiki/rest/api/user/bulk?accountId=a%3A1&accountId=a%3A2&accountId=a%3A3", """
                {"results":[{"accountId":"a:1","displayName":"Author"},{"accountId":"a:2","displayName":"Editor"},
                  {"accountId":"a:3","displayName":null}]}
                """);

        var pages = client.pages(ACCOUNT, "SUP");

        confluence.verify();
        assertThat(pages).hasSize(3);
        var first = pages.getFirst();
        assertThat(first.content()).isEqualTo(new Content("page", "101", "Reset"));
        assertThat(first.title()).isEqualTo("Reset");
        assertThat(first.url()).isEqualTo(SITE + "/wiki/spaces/SUP/pages/101");
        assertThat(first.modifiedAt()).isEqualTo(Instant.parse("2026-12-01T10:00:00Z"));
        assertThat(first.storage()).isEqualTo("<p>Body</p>");
        assertThat(first.ancestors()).isEmpty();
        assertThat(pages).extracting(Page::author).containsExactly("Author", "Editor", null);
    }

    @Test
    void looksUpAuthorsInBatches_AC_009_7_BUG_687() {
        answer(SPACE, SPACE_FOUND);
        answer(
                FIRST_PAGE,
                pages(IntStream.range(0, 51)
                        .mapToObj(i -> page(String.valueOf(i), "\"authorId\":\"u" + i + "\""))
                        .toArray(String[]::new)));
        String first = IntStream.range(0, 50).mapToObj(i -> "accountId=u" + i).collect(Collectors.joining("&"));
        answer(SITE + "/wiki/rest/api/user/bulk?" + first, "{\"results\":[]}");
        answer(
                SITE + "/wiki/rest/api/user/bulk?accountId=u50",
                "{\"results\":[{\"accountId\":\"u50\",\"displayName\":\"Last\"}]}");

        assertThat(client.pages(ACCOUNT, "SUP").getLast().author()).isEqualTo("Last");
        confluence.verify();
    }

    @Test
    void readsAllAncestorsAskingOnceForAParentOutsideThePages_AC_009_10_AC_009_23_BUG_687() {
        answer(SPACE, SPACE_FOUND);
        answer(
                FIRST_PAGE,
                pages(
                        page("1", "\"parentId\":null"),
                        page("2", parent("1", "page")),
                        page("3", parent("2", "page")),
                        page("4", parent("9", "folder")),
                        page("5", parent("4", "page")),
                        page("6", parent("8", "embed"))));
        answer(API + "/folders/9", content("9", parent("7", "whiteboard")));
        answer(API + "/whiteboards/7", content("7", "\"parentId\":null"));
        answer(API + "/embeds/8", content("8", "\"parentId\":null"));

        var pages = client.pages(ACCOUNT, "SUP");

        confluence.verify();
        var folder = new Content("folder", "9", "t");
        var board = new Content("whiteboard", "7", "t");
        assertThat(pages)
                .extracting(Page::ancestors)
                .containsExactly(
                        List.of(),
                        List.of(new Content("page", "1", "t")),
                        List.of(new Content("page", "2", "t"), new Content("page", "1", "t")),
                        List.of(folder, board),
                        List.of(new Content("page", "4", "t"), folder, board),
                        List.of(new Content("embed", "8", "t")));
    }

    @Test
    void readsTheTreeWithoutBodiesOrAuthors_AC_009_26() {
        answer(SPACE, SPACE_FOUND);
        answer(
                API + "/spaces/77/pages?status=current&limit=250",
                pages(
                        page("1", "\"parentId\":null"),
                        page("2", parent("9", "folder")),
                        page("3", parent("9", "folder"))));
        answer(API + "/folders/9", content("9", parent("1", "page")));

        var tree = client.tree(ACCOUNT, "SUP");

        confluence.verify();
        assertThat(tree)
                .containsExactly(
                        new TreeItem(new Content("page", "1", "t"), null),
                        new TreeItem(new Content("page", "2", "t"), "9"),
                        new TreeItem(new Content("folder", "9", "t"), "1"),
                        new TreeItem(new Content("page", "3", "t"), "9"));
    }

    @ParameterizedTest
    @MethodSource("unknownAncestors")
    void failsWhenTheAncestorsCannotBeKnown_AC_009_10_AC_009_25_BUG_687(String[] pages, ResponseCreator ancestors) {
        answer(SPACE, SPACE_FOUND);
        answer(FIRST_PAGE, pages(pages));
        if (ancestors != null) {
            confluence.expect(requestTo(API + "/folders/9")).andRespond(ancestors);
        }

        assertFails(() -> client.pages(ACCOUNT, "SUP"), "PAGE_UNREADABLE");
    }

    private static Stream<Arguments> unknownAncestors() {
        String[] inFolder = {page("1", parent("9", "folder"))};
        String[] loop = {page("1", parent("2", "page")), page("2", parent("1", "page"))};
        return Stream.of(
                Arguments.of(inFolder, withStatus(HttpStatus.NOT_FOUND)),
                Arguments.of(inFolder, withSuccess("{}", MediaType.APPLICATION_JSON)),
                Arguments.of(new String[] {page("1", parent("9", "unknown"))}, null),
                Arguments.of(loop, null));
    }

    @ParameterizedTest
    @MethodSource("invalidPageResponses")
    void mapsInvalidPageResponsesToErrorCode_AC_009_1_AC_009_14(String body, String expectedErrorCode) {
        answer(SPACE, SPACE_FOUND);
        answer(FIRST_PAGE, body);

        assertFails(() -> client.pages(ACCOUNT, "SUP"), expectedErrorCode);
    }

    private static Stream<Arguments> invalidPageResponses() {
        return Stream.of(
                Arguments.of(
                        "{\"results\":[],\"_links\":{\"next\":\"https://evil.example/wiki/api/v2/spaces\"}}",
                        "UNREACHABLE"),
                Arguments.of(
                        "{\"results\":[{\"id\":\"1\",\"version\":{\"createdAt\":\"yesterday\"}}],\"_links\":{}}",
                        "UNREACHABLE"),
                Arguments.of(
                        pages(Collections.nCopies(ConfluenceClient.MAX_PAGES + 1, page("1", "\"parentId\":null"))
                                .toArray(String[]::new)),
                        "TOO_MANY_PAGES"));
    }

    @ParameterizedTest
    @CsvSource({
        "page, pages, VIEW_RESTRICTED, true",
        "page, pages, EDIT_RESTRICTED, false",
        "page, pages, OPEN, false",
        "folder, folders, VIEW_RESTRICTED, true",
        "whiteboard, whiteboards, OPEN, false",
        "database, databases, OPEN, false"
    })
    void readsViewRestrictionsOfEachContentType_AC_009_10_BUG_687(
            String type, String collection, String state, boolean expected) {
        answer(API + "/" + collection + "/101/restriction-state", "{\"state\":\"" + state + "\"}");

        assertThat(client.isViewRestricted(ACCOUNT, new Content(type, "101", "t")))
                .isEqualTo(expected);
    }

    @Test
    void countsATypeWithoutReadableRestrictionsAsRestricted_AC_009_10_BUG_687() {
        assertThat(client.isViewRestricted(ACCOUNT, new Content("embed", "8", "t")))
                .isTrue();
        confluence.verify();
    }

    @ParameterizedTest
    @MethodSource("unreadableRestrictions")
    void mapsAnUnreadablePageToPageUnreadable_AC_009_10_AC_009_14(ResponseCreator response) {
        confluence.expect(requestTo(API + "/pages/101/restriction-state")).andRespond(response);

        assertFails(() -> client.isViewRestricted(ACCOUNT, new Content("page", "101", "t")), "PAGE_UNREADABLE");
    }

    private static Stream<ResponseCreator> unreadableRestrictions() {
        return Stream.of(withStatus(HttpStatus.FORBIDDEN), withSuccess("{}", MediaType.APPLICATION_JSON));
    }

    private void answer(String url, String body) {
        confluence.expect(requestTo(url)).andRespond(withSuccess(body, MediaType.APPLICATION_JSON));
    }

    private static void assertFails(ThrowingCallable call, String errorCode) {
        assertThatThrownBy(call)
                .isInstanceOfSatisfying(ConfluenceException.class, failure -> assertThat(failure.getErrorCode())
                        .isEqualTo(errorCode));
    }

    private static String pages(String... pages) {
        return "{\"results\":[" + String.join(",", pages) + "],\"_links\":{}}";
    }

    private static String page(String id, String fields) {
        return "{\"id\":\"" + id + "\",\"title\":\"t\",\"version\":{\"createdAt\":\"2026-12-01T10:00:00Z\"},"
                + "\"_links\":{\"webui\":\"/p\"}," + fields + "}";
    }

    private static String content(String id, String fields) {
        return "{\"id\":\"" + id + "\",\"title\":\"t\"," + fields + "}";
    }

    private static String parent(String id, String type) {
        return "\"parentId\":\"" + id + "\",\"parentType\":\"" + type + "\"";
    }
}
