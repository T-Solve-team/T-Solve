package vn.tsolve.wiki.service;

import com.fasterxml.jackson.databind.JsonNode;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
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
 * the REST API v2 of {@code https://{site}/wiki}, GET only. Never logs; failures carry only an error code and a status.
 */
@Component
public class ConfluenceClient {
    // shortcut: a sync reads at most 5,000 pages and fails above that (TOO_MANY_PAGES); raise when a Space needs more.
    static final int MAX_PAGES = 5_000;
    private static final int USERS_PER_REQUEST = 50;
    /** The content types of the page tree; the v2 path of each is its plural. */
    private static final Set<String> TYPES = Set.of("page", "folder", "whiteboard", "database", "embed");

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
        spaceId(account, spaceKey);
    }

    /** Every current page of the space, with its storage body and ancestors (AC-009.7, AC-009.10). */
    public List<Page> pages(Account account, String spaceKey) {
        List<JsonNode> results = list(account, spaceKey, "body-format=storage&limit=50");
        Map<String, String> names = displayNames(account, results);
        Map<String, JsonNode> contents = byId(results);
        return results.stream()
                .map(result -> page(account, result, names, ancestors(account, result, contents)))
                .toList();
    }

    /** Every current page and every content above one, without bodies (AC-009.26). */
    public List<TreeItem> tree(Account account, String spaceKey) {
        List<JsonNode> results = list(account, spaceKey, "limit=250");
        Map<String, JsonNode> contents = byId(results);
        var items = new LinkedHashMap<String, TreeItem>();
        for (JsonNode result : results) {
            var branch = new ArrayList<Content>();
            branch.add(new Content(
                    "page", result.path("id").asText(), result.path("title").asText("")));
            branch.addAll(ancestors(account, result, contents));
            for (int i = 0; i < branch.size(); i++) {
                String parentId = i + 1 < branch.size() ? branch.get(i + 1).id() : null;
                items.putIfAbsent(branch.get(i).id(), new TreeItem(branch.get(i), parentId));
            }
        }
        return List.copyOf(items.values());
    }

    private static Map<String, JsonNode> byId(List<JsonNode> results) {
        var contents = new HashMap<String, JsonNode>();
        for (JsonNode result : results) contents.put(result.path("id").asText(), result);
        return contents;
    }

    private List<JsonNode> list(Account account, String spaceKey, String parameters) {
        var results = new ArrayList<JsonNode>();
        URI next = uri(account, "/api/v2/spaces/{id}/pages?status=current&" + parameters, spaceId(account, spaceKey));
        while (next != null) {
            JsonNode body = get(account, next, "FORBIDDEN");
            body.path("results").forEach(results::add);
            if (results.size() > MAX_PAGES) throw new ConfluenceException("TOO_MANY_PAGES", 0);
            next = nextLink(account, body.path("_links").path("next"));
        }
        return results;
    }

    /**
     * Whether the content itself restricts viewing to named users or groups; a type whose restrictions Confluence does
     * not offer to read counts as restricted (AC-009.10).
     */
    public boolean isViewRestricted(Account account, Content content) {
        if (!TYPES.contains(content.type()) || "embed".equals(content.type())) return true;
        String state = get(
                        account,
                        uri(account, "/api/v2/" + content.type() + "s/{id}/restriction-state", content.id()),
                        "PAGE_UNREADABLE")
                .path("state")
                .asText();
        return switch (state) {
            case "VIEW_RESTRICTED" -> true;
            case "OPEN", "EDIT_RESTRICTED" -> false;
            default -> throw new ConfluenceException("PAGE_UNREADABLE", 0);
        };
    }

    /** v2 answers an unknown or hidden space key with an empty list, not with 404. */
    private String spaceId(Account account, String spaceKey) {
        String id = get(account, uri(account, "/api/v2/spaces?keys={key}", spaceKey), "FORBIDDEN")
                .path("results")
                .path(0)
                .path("id")
                .asText();
        if (id.isBlank()) throw new ConfluenceException("FORBIDDEN", 0);
        return id;
    }

    /** v2 names authors by account id only and looks names up with a POST, so v1 reads them (AC-009.1). */
    private Map<String, String> displayNames(Account account, List<JsonNode> results) {
        List<String> ids = results.stream()
                .flatMap(result -> Stream.of(
                        result.path("authorId"), result.path("version").path("authorId")))
                .map(id -> id.asText(""))
                .filter(id -> !id.isBlank())
                .distinct()
                .toList();
        var names = new HashMap<String, String>();
        for (int from = 0; from < ids.size(); from += USERS_PER_REQUEST) {
            var batch = ids.subList(from, Math.min(from + USERS_PER_REQUEST, ids.size()));
            String query = String.join("&", Collections.nCopies(batch.size(), "accountId={id}"));
            get(account, uri(account, "/rest/api/user/bulk?" + query, batch.toArray()), "FORBIDDEN")
                    .path("results")
                    .forEach(user -> names.put(
                            user.path("accountId").asText(),
                            user.path("displayName").asText("")));
        }
        return names;
    }

    /** Nearest first. Only a content outside the pages read costs a request, once per run. */
    private List<Content> ancestors(Account account, JsonNode result, Map<String, JsonNode> contents) {
        var ancestors = new LinkedHashSet<Content>();
        JsonNode content = result;
        while (content.path("parentId").asText(null) != null) {
            String id = content.path("parentId").asText();
            String type = content.path("parentType").asText("");
            JsonNode parent = contents.get(id);
            if (parent == null) {
                parent = content(account, type, id);
                contents.put(id, parent);
            }
            // A page moved while the list was read can close a loop: its real ancestors are unknown.
            if (!ancestors.add(new Content(type, id, parent.path("title").asText(""))))
                throw new ConfluenceException("PAGE_UNREADABLE", 0);
            content = parent;
        }
        return List.copyOf(ancestors);
    }

    /** A content above a page that is not one of the pages read: its title and its own parent (AC-009.25). */
    private JsonNode content(Account account, String type, String id) {
        if (!TYPES.contains(type)) throw new ConfluenceException("PAGE_UNREADABLE", 0);
        JsonNode content = get(account, uri(account, "/api/v2/" + type + "s/{id}", id), "PAGE_UNREADABLE");
        // Without this an unexpected answer would look like a content at the top of the space.
        if (!id.equals(content.path("id").asText())) throw new ConfluenceException("PAGE_UNREADABLE", 0);
        return content;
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

    private static Page page(Account account, JsonNode result, Map<String, String> names, List<Content> ancestors) {
        JsonNode version = result.path("version");
        String author = names.getOrDefault(result.path("authorId").asText(), "");
        if (author.isBlank())
            author = names.getOrDefault(version.path("authorId").asText(), "");
        return new Page(
                result.path("id").asText(),
                result.path("title").asText(),
                site(account) + "/wiki" + result.path("_links").path("webui").asText(),
                modifiedAt(version.path("createdAt").asText()),
                author.isBlank() ? null : author,
                result.path("body").path("storage").path("value").asText(""),
                ancestors);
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
        if (!path.startsWith("/wiki/api/v2/")) throw new ConfluenceException("UNREACHABLE", 0);
        return URI.create(site(account) + path);
    }

    private static URI uri(Account account, String path, Object... variables) {
        return UriComponentsBuilder.fromUriString(site(account) + "/wiki" + path)
                .encode()
                .buildAndExpand(variables)
                .toUri();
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

    /** A page or another content of the page tree, by its v2 type ({@code page}, {@code folder}, …) and id. */
    public record Content(String type, String id, String title) {}

    /** {@code parentId} is null at the top of the space. */
    public record TreeItem(Content content, String parentId) {}

    /** One page as read, its ancestors nearest first: {@code author} is its creator's display name, else its last editor's; null when hidden. */
    public record Page(
            String id,
            String title,
            String url,
            Instant modifiedAt,
            String author,
            String storage,
            List<Content> ancestors) {
        public Content content() {
            return new Content("page", id, title);
        }
    }
}
