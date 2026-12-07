package vn.tsolve.identity.service.impl;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Function;
import java.util.function.LongSupplier;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import vn.tsolve.identity.dto.JiraDirectoryCredential;
import vn.tsolve.identity.dto.JiraMappingOptionsResponse.Option;
import vn.tsolve.identity.exception.JiraDirectoryUnavailableException;
import vn.tsolve.identity.service.JiraDirectoryCredentials;
import vn.tsolve.identity.service.JiraDirectoryReader;

@Service
public class JiraDirectoryReaderImpl implements JiraDirectoryReader {
    private static final Logger log = LoggerFactory.getLogger(JiraDirectoryReaderImpl.class);
    private static final String GATEWAY = "https://api.atlassian.com/ex/jira/";
    private static final String API = "/rest/api/3";
    private static final Pattern CLOUD_ID =
            Pattern.compile("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");
    private static final Pattern NUMERIC_ID = Pattern.compile("[0-9]+");
    private static final String ADD_ON_ROLE = "atlassian-addons-project-access";
    private static final Duration OPTIONS_DEADLINE = Duration.ofSeconds(10);
    private static final int PAGE_SIZE = 50;
    private static final Comparator<Option> BY_NAME = Comparator.comparing(Option::name, String.CASE_INSENSITIVE_ORDER);

    private final JiraDirectoryCredentials credentials;
    private final ObjectMapper mapper;
    private final HttpClient http;
    private final LongSupplier nanoTime;

    @Autowired
    public JiraDirectoryReaderImpl(JiraDirectoryCredentials credentials, ObjectMapper mapper) {
        this(credentials, mapper, HttpClient.newHttpClient(), System::nanoTime);
    }

    JiraDirectoryReaderImpl(
            JiraDirectoryCredentials credentials, ObjectMapper mapper, HttpClient http, LongSupplier nanoTime) {
        this.credentials = credentials;
        this.mapper = mapper;
        this.http = http;
        this.nanoTime = nanoTime;
    }

    @Override
    public Options readOptions() {
        JiraDirectoryCredential credential = credentials.current().orElseThrow(JiraDirectoryUnavailableException::new);
        String cloudId =
                credential.cloudId() == null ? "" : credential.cloudId().toLowerCase(Locale.ROOT);
        if (!CLOUD_ID.matcher(cloudId).matches()
                || credential.appToken() == null
                || credential.appToken().isBlank()) {
            throw new JiraDirectoryUnavailableException();
        }

        long deadline = nanoTime.getAsLong() + OPTIONS_DEADLINE.toNanos();
        Function<String, JsonNode> get = path -> read(GATEWAY + cloudId + API + path, credential.appToken(), deadline);
        List<Option> roles = readProjectRoles(get);
        List<Option> groups = paginated(get, "/group/bulk?").stream()
                .map(group -> option(group, "groupId"))
                .sorted(BY_NAME)
                .toList();
        List<Option> categories = array(get.apply("/projectCategory")).stream()
                .map(category -> option(category, "id"))
                .sorted(BY_NAME)
                .toList();
        remainingNanos(deadline);
        return new Options(roles, groups, categories);
    }

    private static List<Option> readProjectRoles(Function<String, JsonNode> get) {
        // RESEARCH-007 section 2: project role links give names and IDs under read:jira-work.
        // Union the roles across browsable projects to avoid the site-wide administration endpoint.
        Map<String, Option> roles = new LinkedHashMap<>();
        for (JsonNode project : paginated(get, "/project/search?action=browse&orderBy=key&")) {
            String projectId = numericId(requiredValue(project, "id"));
            JsonNode roleLinks = get.apply("/project/" + projectId + "/role");
            if (!roleLinks.isObject()) {
                throw new JiraDirectoryUnavailableException();
            }
            roleLinks.fields().forEachRemaining(role -> {
                if (!ADD_ON_ROLE.equals(role.getKey())) {
                    String link = role.getValue().asText("");
                    String id = numericId(link.substring(link.lastIndexOf('/') + 1));
                    roles.putIfAbsent(id, new Option(id, role.getKey()));
                }
            });
        }
        return roles.values().stream().sorted(BY_NAME).toList();
    }

    private static List<JsonNode> paginated(Function<String, JsonNode> get, String path) {
        List<JsonNode> items = new ArrayList<>();
        int startAt = 0;
        while (true) {
            JsonNode page = get.apply(path + "startAt=" + startAt + "&maxResults=" + PAGE_SIZE);
            List<JsonNode> values = array(page.path("values"));
            JsonNode isLast = page.path("isLast");
            if (!isLast.isBoolean() || (!isLast.asBoolean() && values.isEmpty())) {
                throw new JiraDirectoryUnavailableException();
            }
            items.addAll(values);
            if (isLast.asBoolean()) {
                return items;
            }
            startAt += values.size();
        }
    }

    private JsonNode read(String url, String token, long deadline) {
        try {
            var request = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofNanos(remainingNanos(deadline)))
                    .header("Authorization", "Bearer " + token)
                    .header("Accept", "application/json")
                    .GET()
                    .build();
            var exchange = http.sendAsync(request, HttpResponse.BodyHandlers.ofString());
            try {
                // The shared budget also covers reading the response body.
                var response = exchange.get(remainingNanos(deadline), TimeUnit.NANOSECONDS);
                if (response.statusCode() != 200) {
                    log.warn("Jira directory returned HTTP {}", response.statusCode());
                    throw new JiraDirectoryUnavailableException();
                }
                return mapper.readTree(response.body());
            } finally {
                if (!exchange.isDone()) {
                    exchange.cancel(true);
                }
            }
        } catch (InterruptedException failure) {
            Thread.currentThread().interrupt();
            throw new JiraDirectoryUnavailableException();
        } catch (ExecutionException | TimeoutException | IOException | IllegalArgumentException failure) {
            throw new JiraDirectoryUnavailableException();
        }
    }

    private long remainingNanos(long deadline) {
        long remaining = deadline - nanoTime.getAsLong();
        if (remaining <= 0) {
            throw new JiraDirectoryUnavailableException();
        }
        return remaining;
    }

    private static List<JsonNode> array(JsonNode node) {
        if (!node.isArray()) {
            throw new JiraDirectoryUnavailableException();
        }
        List<JsonNode> items = new ArrayList<>(node.size());
        node.forEach(items::add);
        return items;
    }

    private static Option option(JsonNode node, String idField) {
        return new Option(requiredValue(node, idField), requiredValue(node, "name"));
    }

    private static String requiredValue(JsonNode node, String field) {
        String value = node.path(field).asText("");
        if (value.isBlank()) {
            throw new JiraDirectoryUnavailableException();
        }
        return value;
    }

    private static String numericId(String value) {
        if (!NUMERIC_ID.matcher(value).matches()) {
            throw new JiraDirectoryUnavailableException();
        }
        return value;
    }
}
