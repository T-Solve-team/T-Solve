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
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import vn.tsolve.tracker.dto.JiraAccount;

/** {@code GET /rest/api/3/issue/{id}?fields=project,reporter} through the Atlassian gateway (scope read:jira-work). */
@Component
public class RestJiraIssueRefClient implements JiraIssueRefClient {

    private static final Logger log = LoggerFactory.getLogger(RestJiraIssueRefClient.class);
    private static final String GATEWAY = "https://api.atlassian.com/ex/jira/";
    private static final Pattern CLOUD_ID =
            Pattern.compile("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");
    private static final Pattern ISSUE_ID = Pattern.compile("[0-9]{1,18}");

    private final RestClient.Builder builder;

    public RestJiraIssueRefClient() {
        this(clientBuilder());
    }

    RestJiraIssueRefClient(RestClient.Builder builder) {
        this.builder = builder;
    }

    private static RestClient.Builder clientBuilder() {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(10));
        factory.setReadTimeout(Duration.ofSeconds(10));
        return RestClient.builder().requestFactory(factory);
    }

    @Override
    public Optional<IssueRef> find(JiraAccount account, String issueId) {
        String cloudId =
                account.cloudId() == null ? "" : account.cloudId().strip().toLowerCase(Locale.ROOT);
        if (!CLOUD_ID.matcher(cloudId).matches()
                || issueId == null
                || !ISSUE_ID.matcher(issueId).matches()) {
            return Optional.empty();
        }
        try {
            JsonNode issue = builder.clone()
                    .build()
                    .get()
                    .uri(GATEWAY + "{cloudId}/rest/api/3/issue/{id}?fields=project,reporter", cloudId, issueId)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + account.apiToken())
                    .accept(MediaType.APPLICATION_JSON)
                    .retrieve()
                    .body(JsonNode.class);
            String key = text(issue, "key");
            String project = issue == null ? null : text(issue.path("fields").path("project"), "key");
            String reporter = issue == null ? null : text(issue.path("fields").path("reporter"), "accountId");
            return key == null || project == null || reporter == null
                    ? Optional.empty()
                    : Optional.of(new IssueRef(key, project, reporter));
        } catch (RestClientResponseException refusal) {
            log.warn(
                    "Jira issue read refused status={}", refusal.getStatusCode().value());
            return Optional.empty();
        } catch (RestClientException unavailable) {
            // The provider message may hold the token or the URL: log the type only.
            log.warn("Jira issue read failed ({})", unavailable.getClass().getSimpleName());
            return Optional.empty();
        }
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node == null ? null : node.get(field);
        return value != null && value.isTextual() && !value.textValue().isBlank() ? value.textValue() : null;
    }
}
