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
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import vn.tsolve.wiki.exception.ConfluenceException;
import vn.tsolve.wiki.service.ConfluenceClient.Account;

class ConfluenceClientTest {
    private static final String SITE = "https://acme.atlassian.net";
    private static final String API = SITE + "/wiki/rest/api";
    private static final String TOKEN = "secret-token-value";
    private static final Account ACCOUNT = new Account(SITE + "/", "bot@acme.test", TOKEN);
    private static final String FIRST_PAGE = API
            + "/content?spaceKey=SUP&type=page&status=current"
            + "&expand=body.storage,version,history,ancestors&limit=50";
    private MockRestServiceServer confluence;
    private ConfluenceClient client;

    @BeforeEach
    void setUp() {
        var builder = RestClient.builder();
        confluence = MockRestServiceServer.bindTo(builder).build();
        client = new ConfluenceClient(builder);
    }

    @Test
    void readsTheSpaceWithBasicAuthAndOnlyGet_AC_009_1() {
        String basic = Base64.getEncoder().encodeToString(("bot@acme.test:" + TOKEN).getBytes(StandardCharsets.UTF_8));
        confluence
                .expect(requestTo(API + "/space/SUP"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Basic " + basic))
                .andRespond(withSuccess("{\"key\":\"SUP\"}", MediaType.APPLICATION_JSON));

        client.readSpace(ACCOUNT, "SUP");

        confluence.verify();
    }

    @ParameterizedTest
    @CsvSource({"401, UNAUTHORIZED", "403, FORBIDDEN", "404, FORBIDDEN", "500, UNREACHABLE"})
    void mapsARefusedSpaceToMsg50_AC_009_3(int status, String code) {
        confluence.expect(requestTo(API + "/space/SUP")).andRespond(withStatus(HttpStatus.valueOf(status)));

        assertThatThrownBy(() -> client.readSpace(ACCOUNT, "SUP"))
                .isInstanceOfSatisfying(ConfluenceException.class, failure -> {
                    assertThat(failure.getCode()).isEqualTo("MSG50");
                    assertThat(failure.getErrorCode()).isEqualTo(code);
                    assertThat(failure.getHttpStatus()).isEqualTo(status);
                });
    }

    @Test
    void mapsATimeoutToUnreachableWithoutTheToken_AC_009_3() {
        confluence.expect(requestTo(API + "/space/SUP")).andRespond(withException(new SocketTimeoutException()));

        assertThatThrownBy(() -> client.readSpace(ACCOUNT, "SUP"))
                .isInstanceOfSatisfying(ConfluenceException.class, failure -> {
                    assertThat(failure.getErrorCode()).isEqualTo("UNREACHABLE");
                    assertThat(failure.getHttpStatus()).isZero();
                    assertThat(failure).hasNoCause();
                    assertThat(failure.toString()).doesNotContain(TOKEN);
                });
    }

    @Test
    void neverShowsTheTokenInTheAccount_AC_009_1() {
        assertThat(ACCOUNT.toString()).doesNotContain(TOKEN);
    }

    @Test
    void readsEveryPageFollowingNextLinksOnTheBoundSite_AC_009_7() {
        confluence.expect(requestTo(FIRST_PAGE)).andRespond(withSuccess("""
                        {"results":[{"id":"101","title":"Reset","body":{"storage":{"value":"<p>Body</p>"}},
                          "version":{"when":"2026-12-01T10:00:00.000Z","by":{"displayName":"Editor"}},
                          "history":{"createdBy":{"displayName":"Author"}},
                          "ancestors":[{"id":"1"},{"id":"2"}],"_links":{"webui":"/spaces/SUP/pages/101"}}],
                         "_links":{"base":"https://evil.example/wiki",
                           "next":"/rest/api/content?spaceKey=SUP&type=page&start=50"}}
                        """, MediaType.APPLICATION_JSON));
        confluence
                .expect(requestTo(API + "/content?spaceKey=SUP&type=page&start=50"))
                .andRespond(withSuccess("""
                        {"results":[{"id":"102","title":"Other","body":{"storage":{"value":""}},
                          "version":{"when":"2026-12-02T10:00:00.000Z","by":{"displayName":"Editor"}},
                          "ancestors":[],"_links":{"webui":"/spaces/SUP/pages/102"}}],"_links":{}}
                        """, MediaType.APPLICATION_JSON));

        var pages = client.pages(ACCOUNT, "SUP");

        confluence.verify();
        assertThat(pages).hasSize(2);
        var first = pages.get(0);
        assertThat(first.id()).isEqualTo("101");
        assertThat(first.title()).isEqualTo("Reset");
        assertThat(first.url()).isEqualTo(SITE + "/wiki/spaces/SUP/pages/101");
        assertThat(first.modifiedAt()).isEqualTo(Instant.parse("2026-12-01T10:00:00Z"));
        assertThat(first.author()).isEqualTo("Author");
        assertThat(first.storage()).isEqualTo("<p>Body</p>");
        assertThat(first.ancestorIds()).isEqualTo(List.of("1", "2"));
        assertThat(pages.get(1).author()).isEqualTo("Editor");
    }

    @Test
    void refusesANextLinkOutsideTheRestApi_AC_009_1() {
        confluence
                .expect(requestTo(FIRST_PAGE))
                .andRespond(withSuccess(
                        "{\"results\":[],\"_links\":{\"next\":\"https://evil.example/rest/api/content\"}}",
                        MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.pages(ACCOUNT, "SUP"))
                .isInstanceOfSatisfying(ConfluenceException.class, failure -> assertThat(failure.getErrorCode())
                        .isEqualTo("UNREACHABLE"));
    }

    @Test
    void readsViewRestrictionsOfAPage_AC_009_10() {
        confluence
                .expect(requestTo(API + "/content/101/restriction/byOperation/read"))
                .andRespond(withSuccess(
                        "{\"restrictions\":{\"user\":{\"results\":[],\"size\":0},"
                                + "\"group\":{\"results\":[{\"name\":\"hr\"}],\"size\":1}}}",
                        MediaType.APPLICATION_JSON));
        confluence
                .expect(requestTo(API + "/content/102/restriction/byOperation/read"))
                .andRespond(withSuccess(
                        "{\"restrictions\":{\"user\":{\"results\":[],\"size\":0},"
                                + "\"group\":{\"results\":[],\"size\":0}}}",
                        MediaType.APPLICATION_JSON));

        assertThat(client.isViewRestricted(ACCOUNT, "101")).isTrue();
        assertThat(client.isViewRestricted(ACCOUNT, "102")).isFalse();
    }

    @Test
    void mapsAnUnreadablePageToPageUnreadable_AC_009_14() {
        confluence
                .expect(requestTo(API + "/content/101/restriction/byOperation/read"))
                .andRespond(withStatus(HttpStatus.FORBIDDEN));

        assertThatThrownBy(() -> client.isViewRestricted(ACCOUNT, "101"))
                .isInstanceOfSatisfying(ConfluenceException.class, failure -> assertThat(failure.getErrorCode())
                        .isEqualTo("PAGE_UNREADABLE"));
    }

    @Test
    void failsASyncAboveTheLimitOfPages_AC_009_14() {
        String page = "{\"id\":\"1\",\"title\":\"t\",\"version\":{\"when\":\"2026-12-01T10:00:00Z\"},"
                + "\"_links\":{\"webui\":\"/p\"}}";
        String results = String.join(",", java.util.Collections.nCopies(ConfluenceClient.MAX_PAGES + 1, page));
        confluence
                .expect(requestTo(FIRST_PAGE))
                .andRespond(withSuccess("{\"results\":[" + results + "],\"_links\":{}}", MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.pages(ACCOUNT, "SUP"))
                .isInstanceOfSatisfying(ConfluenceException.class, failure -> assertThat(failure.getErrorCode())
                        .isEqualTo("TOO_MANY_PAGES"));
    }

    @Test
    void mapsAMalformedModifiedTimeToUnreachable_AC_009_14() {
        confluence
                .expect(requestTo(FIRST_PAGE))
                .andRespond(withSuccess(
                        "{\"results\":[{\"id\":\"1\",\"version\":{\"when\":\"yesterday\"}}],\"_links\":{}}",
                        MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.pages(ACCOUNT, "SUP"))
                .isInstanceOfSatisfying(ConfluenceException.class, failure -> assertThat(failure.getErrorCode())
                        .isEqualTo("UNREACHABLE"));
    }
}
