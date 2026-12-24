package vn.tsolve.wiki.service;

import com.fasterxml.jackson.databind.JsonNode;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.util.UriComponentsBuilder;
import vn.tsolve.wiki.exception.ConfluenceException;

/**
 * Reads a Confluence Cloud space with the account stored on a link (AC-009.1): HTTP Basic on
 * {@code https://{site}/wiki/rest/api}, GET only. Never logs; failures carry only an error code and a status.
 */
@Component
public class ConfluenceClient {
    // shortcut: a sync reads at most 5,000 pages and fails above that (TOO_MANY_PAGES); raise when a Space needs more.
    static final int MAX_PAGES = 5_000;
    private static final String PAGE_EXPAND = "body.storage,version,history,ancestors";

    private final RestClient.Builder builder;

    public ConfluenceClient() {
        this(clientBuilder());
    }

    ConfluenceClient(RestClient.Builder builder) {
        this.builder = builder;
    }

    private static RestClient.Builder clientBuilder() {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(10));
        factory.setReadTimeout(Duration.ofSeconds(30));
        return RestClient.builder().requestFactory(factory);
    }

    /** Checks that the account can read the space; throws {@link ConfluenceException} otherwise (AC-009.3). */
    public void readSpace(Account account, String spaceKey) {
        var uri = UriComponentsBuilder.fromUriString(api(account) + "/space/{key}")
                .buildAndExpand(spaceKey)
                .encode()
                .toUri();
        get(account, uri, "FORBIDDEN");
    }

    /** Every current page of the space, with its storage body and ancestors (AC-009.7). */
    public List<Page> pages(Account account, String spaceKey) {
        var pages = new ArrayList<Page>();
        URI next = UriComponentsBuilder.fromUriString(api(account) + "/content")
                .queryParam("spaceKey", spaceKey)
                .queryParam("type", "page")
                .queryParam("status", "current")
                .queryParam("expand", PAGE_EXPAND)
                .queryParam("limit", 50)
                .encode()
                .build()
                .toUri();
        while (next != null) {
            JsonNode body = get(account, next, "FORBIDDEN");
            for (JsonNode result : body.path("results")) {
                pages.add(page(account, result));
                if (pages.size() > MAX_PAGES) throw new ConfluenceException("TOO_MANY_PAGES", 0);
            }
            next = nextLink(account, body.path("_links").path("next"));
        }
        return pages;
    }

    /** Whether the page itself restricts viewing to named users or groups (AC-009.10). */
    public boolean isViewRestricted(Account account, String pageId) {
        var uri = UriComponentsBuilder.fromUriString(api(account) + "/content/{id}/restriction/byOperation/read")
                .buildAndExpand(pageId)
                .encode()
                .toUri();
        JsonNode restrictions = get(account, uri, "PAGE_UNREADABLE").path("restrictions");
        return restrictions.path("user").path("size").asInt() > 0
                || restrictions.path("group").path("size").asInt() > 0;
    }

    private JsonNode get(Account account, URI uri, String refusedCode) {
        try {
            JsonNode body = builder.build()
                    .get()
                    .uri(uri)
                    .headers(headers -> headers.setBasicAuth(account.email(), account.apiToken()))
                    .retrieve()
                    .body(JsonNode.class);
            if (body == null) throw new ConfluenceException("UNREACHABLE", 0);
            return body;
        } catch (RestClientResponseException failure) {
            throw new ConfluenceException(
                    code(failure.getStatusCode(), refusedCode),
                    failure.getStatusCode().value());
        } catch (RestClientException failure) {
            throw new ConfluenceException("UNREACHABLE", 0);
        }
    }

    private static String code(HttpStatusCode status, String refusedCode) {
        if (status.value() == 401) return "UNAUTHORIZED";
        if (status.value() == 403 || status.value() == 404) return refusedCode;
        return "UNREACHABLE";
    }

    private static Page page(Account account, JsonNode result) {
        var ancestors = new ArrayList<String>();
        result.path("ancestors")
                .forEach(ancestor -> ancestors.add(ancestor.path("id").asText()));
        JsonNode version = result.path("version");
        String author =
                result.path("history").path("createdBy").path("displayName").asText("");
        if (author.isBlank()) author = version.path("by").path("displayName").asText("");
        return new Page(
                result.path("id").asText(),
                result.path("title").asText(),
                site(account) + "/wiki" + result.path("_links").path("webui").asText(),
                modifiedAt(version.path("when").asText()),
                author.isBlank() ? null : author,
                result.path("body").path("storage").path("value").asText(""),
                List.copyOf(ancestors));
    }

    private static Instant modifiedAt(String when) {
        try {
            return OffsetDateTime.parse(when).toInstant();
        } catch (DateTimeParseException failure) {
            throw new ConfluenceException("UNREACHABLE", 0);
        }
    }

    /** A next link is followed only on the bound site's REST API, never on a host the answer names. */
    private static URI nextLink(Account account, JsonNode next) {
        if (next.isMissingNode() || next.isNull() || next.asText().isBlank()) return null;
        String path = next.asText();
        if (!path.startsWith("/rest/api/")) throw new ConfluenceException("UNREACHABLE", 0);
        return URI.create(site(account) + "/wiki" + path);
    }

    private static String api(Account account) {
        return site(account) + "/wiki/rest/api";
    }

    private static String site(Account account) {
        String site = account.siteUrl().strip();
        return site.endsWith("/") ? site.substring(0, site.length() - 1) : site;
    }

    /** The Workspace's Atlassian site and the link's Confluence account. {@link #toString()} leaves the token out. */
    public record Account(String siteUrl, String email, String apiToken) {
        @Override
        public String toString() {
            return "Account[siteUrl=" + siteUrl + ", email=" + email + "]";
        }
    }

    /** One page as read: {@code author} is its creator's display name, else its last editor's; null when hidden. */
    public record Page(
            String id,
            String title,
            String url,
            Instant modifiedAt,
            String author,
            String storage,
            List<String> ancestorIds) {}
}
