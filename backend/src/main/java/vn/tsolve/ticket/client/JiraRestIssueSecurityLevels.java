package vn.tsolve.ticket.client;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Duration;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import vn.tsolve.ticket.service.IssueSecurityLevels;
import vn.tsolve.tracker.dto.JiraAccount;
import vn.tsolve.tracker.service.JiraServiceAccount;

/**
 * {@code GET /rest/api/3/issue/{key}?fields=security} through the Atlassian gateway. A user waits for it at Finish, so
 * it gives up after 5 seconds in all and is not retried (jira-app AC-004.17). The socket timeouts (2 s to connect, 3 s
 * per read) bound neither a body sent in slow chunks nor a DNS lookup, so the call runs on its own thread and the
 * caller waits for it at most 5 seconds (BUG-529).
 */
@Component
public class JiraRestIssueSecurityLevels implements IssueSecurityLevels {

    private static final Logger log = LoggerFactory.getLogger(JiraRestIssueSecurityLevels.class);
    private static final String GATEWAY = "https://api.atlassian.com/ex/jira/";
    // Both become part of the path: only their canonical forms may.
    private static final Pattern CLOUD_ID =
            Pattern.compile("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");
    private static final Pattern ISSUE_KEY = Pattern.compile("[A-Z][A-Z0-9_]*-[1-9][0-9]*");
    // ponytail: a call past the deadline is abandoned, not stopped; its virtual thread ends when the socket times out
    private static final ExecutorService CALLS = Executors.newVirtualThreadPerTaskExecutor();

    private final JiraServiceAccount accounts;
    private final RestClient.Builder builder;
    private final Duration deadline;

    @Autowired
    public JiraRestIssueSecurityLevels(JiraServiceAccount accounts) {
        this(accounts, JiraRestIssueSource.clientBuilder(Duration.ofSeconds(2), Duration.ofSeconds(3)));
    }

    JiraRestIssueSecurityLevels(JiraServiceAccount accounts, RestClient.Builder builder) {
        this(accounts, builder, Duration.ofSeconds(5));
    }

    JiraRestIssueSecurityLevels(JiraServiceAccount accounts, RestClient.Builder builder, Duration deadline) {
        this.accounts = accounts;
        this.builder = builder;
        this.deadline = deadline;
    }

    @Override
    public Optional<Boolean> hasSecurityLevel(String issueKey) {
        if (issueKey == null || !ISSUE_KEY.matcher(issueKey).matches()) {
            return Optional.empty();
        }
        JiraAccount account = accounts.current().orElse(null);
        String cloudId = account == null || account.cloudId() == null
                ? ""
                : account.cloudId().strip().toLowerCase(Locale.ROOT);
        if (!CLOUD_ID.matcher(cloudId).matches()
                || account.apiToken() == null
                || account.apiToken().isBlank()) {
            log.warn("Security level of {} not read: no usable Jira service account", issueKey);
            return Optional.empty();
        }
        String token = account.apiToken();
        Future<JsonNode> call = CALLS.submit(() -> builder.clone()
                .build()
                .get()
                .uri(GATEWAY + "{cloudId}/rest/api/3/issue/{key}?fields=security", cloudId, issueKey)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .accept(MediaType.APPLICATION_JSON)
                .retrieve()
                .body(JsonNode.class));
        try {
            JsonNode issue = call.get(deadline.toMillis(), TimeUnit.MILLISECONDS);
            JsonNode fields = issue == null ? null : issue.get("fields");
            if (fields == null || !fields.isObject()) {
                log.warn("Security level of {} not read: the answer has no fields", issueKey);
                return Optional.empty();
            }
            return Optional.of(fields.hasNonNull("security"));
        } catch (TimeoutException late) {
            call.cancel(true);
            log.warn("Security level of {} not read: no answer within {} ms", issueKey, deadline.toMillis());
            return Optional.empty();
        } catch (InterruptedException interrupted) {
            call.cancel(true);
            Thread.currentThread().interrupt();
            return Optional.empty();
        } catch (ExecutionException failed) {
            if (failed.getCause() instanceof RestClientResponseException refusal) {
                log.warn(
                        "Security level of {} not read: status={}",
                        issueKey,
                        refusal.getStatusCode().value());
            } else {
                // The provider message may hold the token or the URL: log the type only.
                log.warn(
                        "Security level of {} not read ({})",
                        issueKey,
                        failed.getCause().getClass().getSimpleName());
            }
            return Optional.empty();
        }
    }
}
