package vn.tsolve.jiraapp.client;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Duration;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import vn.tsolve.tracker.dto.JiraAccount;

/** Reads status categories and issue descriptions through the Atlassian gateway with the app token (read:jira-work). */
@Component
public class RestJiraStatusClient implements JiraStatusClient {

    private static final Logger log = LoggerFactory.getLogger(RestJiraStatusClient.class);
    private static final String GATEWAY = "https://api.atlassian.com/ex/jira/";
    private static final Pattern CLOUD_ID =
            Pattern.compile("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");
    private static final Pattern STATUS_ID = Pattern.compile("[0-9]{1,18}");
    private static final Pattern ISSUE_KEY = Pattern.compile("^[A-Z][A-Z0-9_]*-[1-9][0-9]*$");

    private final RestClient.Builder builder;

    public RestJiraStatusClient() {
        this(clientBuilder());
    }

    RestJiraStatusClient(RestClient.Builder builder) {
        this.builder = builder;
    }

    private static RestClient.Builder clientBuilder() {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(10));
        factory.setReadTimeout(Duration.ofSeconds(10));
        return RestClient.builder().requestFactory(factory);
    }

    @Override
    public Optional<String> categoryOf(JiraAccount account, String statusId) {
        if (statusId == null || !STATUS_ID.matcher(statusId).matches()) {
            return Optional.empty();
        }
        return read(account, "status", "status/{id}", statusId)
                .map(status -> status.path("statusCategory").path("key"))
                .filter(JsonNode::isTextual)
                .map(key -> key.textValue().strip())
                .filter(key -> !key.isEmpty());
    }

    @Override
    public Optional<JsonNode> descriptionOf(JiraAccount account, String issueKey) {
        if (issueKey == null || !ISSUE_KEY.matcher(issueKey).matches()) {
            return Optional.empty();
        }
        return read(account, "issue", "issue/{key}?fields=description", issueKey)
                .map(issue -> issue.path("fields").path("description"))
                .filter(JsonNode::isObject);
    }

    private Optional<JsonNode> read(JiraAccount account, String resource, String path, String id) {
        if (account == null || account.cloudId() == null) {
            return Optional.empty();
        }
        String cloudId = account.cloudId().strip().toLowerCase(Locale.ROOT);
        if (!CLOUD_ID.matcher(cloudId).matches()) {
            return Optional.empty();
        }
        try {
            JsonNode body = builder.clone()
                    .build()
                    .get()
                    .uri(GATEWAY + "{cloudId}/rest/api/3/" + path, cloudId, id)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + account.apiToken())
                    .accept(MediaType.APPLICATION_JSON)
                    .retrieve()
                    .body(JsonNode.class);
            return Optional.ofNullable(body);
        } catch (RestClientResponseException refusal) {
            log.warn(
                    "Jira {} read refused status={}",
                    resource,
                    refusal.getStatusCode().value());
            return Optional.empty();
        } catch (RuntimeException unavailable) {
            // The provider message may hold the token or the URL: log the type only.
            log.warn(
                    "Jira {} read failed ({})", resource, unavailable.getClass().getSimpleName());
            return Optional.empty();
        }
    }
}
