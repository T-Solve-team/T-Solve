package vn.tsolve.identity.service.impl;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Function;
import java.util.function.LongSupplier;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.web.util.UriUtils;
import vn.tsolve.identity.dto.ActiveJiraProject;
import vn.tsolve.identity.dto.JiraDirectoryCredential;
import vn.tsolve.identity.dto.JiraMappingOptionsResponse.Option;
import vn.tsolve.identity.dto.JiraMappingResponse;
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
    private static final Duration READ_BUDGET = Duration.ofSeconds(10);
    private static final int MAX_ATTEMPTS = 3;
    private static final int PAGE_SIZE = 50;
    private static final int EMAIL_BATCH_SIZE = 50;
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
        JiraDirectoryCredential credential = boundCredential();
        long deadline = nanoTime.getAsLong() + READ_BUDGET.toNanos();
        Function<String, JsonNode> get = path -> read(credential, path, deadline, Function.identity());
        List<Option> roles = readProjectRoles(get);
        List<Option> groups = paginated(path -> page(get.apply(path), Function.identity()), "/group/bulk?").stream()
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

    @Override
    public SnapshotRead openSnapshotRead() {
        JiraDirectoryCredential credential = boundCredential();
        return (mapping, projects) -> readSnapshot(credential, mapping, projects);
    }

    private DirectorySnapshot readSnapshot(
            JiraDirectoryCredential credential, JiraMappingResponse mapping, List<ActiveJiraProject> projects) {
        List<DirectoryUser> users = readUsers(credential);
        GroupIndex groupIndex = null;
        Map<String, Set<String>> mappedGroupMembers = new HashMap<>();
        for (var group : mapping.groups()) {
            if (groupIndex == null) {
                groupIndex = readGroupIndex(credential, users);
            }
            mappedGroupMembers.put(group.jiraGroupId(), groupIndex.membersById(group.jiraGroupId()));
        }

        Map<UUID, Map<String, Set<String>>> projectRoleMembers = new HashMap<>();
        for (ActiveJiraProject project : projects) {
            Map<String, Set<String>> roles = new HashMap<>();
            if (!mapping.projectRoles().isEmpty()) {
                String projectIdOrKey = project.jiraProjectId() == null
                        ? UriUtils.encodePathSegment(project.jiraProjectKey(), StandardCharsets.UTF_8)
                        : numericId(project.jiraProjectId());
                String projectRolesPath = "/project/" + projectIdOrKey + "/role";
                Map<String, Option> projectRoles =
                        readWithRetries(credential, projectRolesPath, JiraDirectoryReaderImpl::projectRoleLinks);
                for (var role : mapping.projectRoles()) {
                    String roleId = numericId(role.jiraRoleId());
                    if (!projectRoles.containsKey(roleId)) {
                        roles.put(role.jiraRoleId(), Set.of());
                        continue;
                    }
                    String path = projectRolesPath + "/" + roleId;
                    RoleActors actors = readWithRetries(credential, path, JiraDirectoryReaderImpl::roleActors);
                    Set<String> members = new HashSet<>(actors.users());
                    for (GroupActor group : actors.groups()) {
                        if (groupIndex == null) {
                            groupIndex = readGroupIndex(credential, users);
                        }
                        members.addAll(groupIndex.membersOf(group));
                    }
                    roles.put(role.jiraRoleId(), members);
                }
            }
            projectRoleMembers.put(project.projectId(), roles);
        }
        return new DirectorySnapshot(users, mappedGroupMembers, projectRoleMembers);
    }

    private JiraDirectoryCredential boundCredential() {
        JiraDirectoryCredential credential = credentials.current().orElseThrow(JiraDirectoryUnavailableException::new);
        String cloudId =
                credential.cloudId() == null ? "" : credential.cloudId().toLowerCase(Locale.ROOT);
        if (!CLOUD_ID.matcher(cloudId).matches()
                || credential.appToken() == null
                || credential.appToken().isBlank()) {
            throw new JiraDirectoryUnavailableException();
        }

        return new JiraDirectoryCredential(cloudId, credential.appToken());
    }

    private List<DirectoryUser> readUsers(JiraDirectoryCredential credential) {
        Map<String, DirectoryUser> users = new LinkedHashMap<>();
        int startAt = 0;
        while (true) {
            List<DirectoryUser> page =
                    readWithRetries(credential, pagePath("/users/search?", startAt), json -> array(json).stream()
                            .map(JiraDirectoryReaderImpl::directoryUser)
                            .toList());
            if (page.isEmpty()) {
                break;
            }
            page.forEach(user -> users.putIfAbsent(user.accountId(), user));
            startAt += page.size();
        }

        List<String> accountIds = List.copyOf(users.keySet());
        Map<String, String> emails = new HashMap<>();
        for (int start = 0; start < accountIds.size(); start += EMAIL_BATCH_SIZE) {
            var batch = accountIds.subList(start, Math.min(start + EMAIL_BATCH_SIZE, accountIds.size()));
            String query = batch.stream().map(id -> "accountId=" + encode(id)).collect(Collectors.joining("&"));
            // RESEARCH-008: Get user email bulk requires the read:email-address:jira App scope.
            var returned = readWithRetries(credential, "/user/email/bulk?" + query, JiraDirectoryReaderImpl::emails);
            batch.forEach(id -> emails.put(id, returned.getOrDefault(id, "")));
        }
        return users.values().stream()
                .map(user -> new DirectoryUser(
                        user.accountId(),
                        user.accountType(),
                        user.active(),
                        user.displayName(),
                        emails.getOrDefault(user.accountId(), "")))
                .toList();
    }

    private static DirectoryUser directoryUser(JsonNode user) {
        JsonNode active = user.path("active");
        JsonNode displayName = user.path("displayName");
        if (!active.isBoolean() || !displayName.isTextual()) {
            throw new JiraDirectoryUnavailableException();
        }
        return new DirectoryUser(
                requiredValue(user, "accountId"),
                requiredValue(user, "accountType"),
                active.booleanValue(),
                displayName.textValue(),
                "");
    }

    private static Map<String, String> emails(JsonNode json) {
        Map<String, String> emails = new HashMap<>();
        for (JsonNode row : json.isObject() ? List.of(json) : array(json)) {
            JsonNode email = row.path("email");
            if (!email.isNull() && !email.isMissingNode() && !email.isTextual()) {
                throw new JiraDirectoryUnavailableException();
            }
            emails.put(requiredValue(row, "accountId"), email.asText(""));
        }
        return emails;
    }

    private GroupIndex readGroupIndex(JiraDirectoryCredential credential, List<DirectoryUser> users) {
        Map<String, Set<String>> byId = new HashMap<>();
        Map<String, Set<String>> byName = new HashMap<>();
        for (DirectoryUser user : users) {
            if (!user.active() || !"atlassian".equals(user.accountType())) {
                continue;
            }
            String path = "/user/groups?accountId=" + encode(user.accountId());
            List<UserGroup> groups = readWithRetries(credential, path, JiraDirectoryReaderImpl::userGroups);
            for (UserGroup group : groups) {
                if (!group.groupId().isBlank()) {
                    byId.computeIfAbsent(group.groupId(), key -> new HashSet<>()).add(user.accountId());
                }
                if (!group.name().isBlank()) {
                    byName.computeIfAbsent(group.name(), key -> new HashSet<>()).add(user.accountId());
                }
            }
        }
        return new GroupIndex(freeze(byId), freeze(byName));
    }

    private static List<UserGroup> userGroups(JsonNode json) {
        List<UserGroup> groups = new ArrayList<>();
        for (JsonNode group : array(json)) {
            if (!group.isObject()) {
                throw new JiraDirectoryUnavailableException();
            }
            String groupId = optionalText(group, "groupId");
            String name = optionalText(group, "name");
            if (groupId.isBlank() && name.isBlank()) {
                throw new JiraDirectoryUnavailableException();
            }
            groups.add(new UserGroup(groupId, name));
        }
        return groups;
    }

    private static String optionalText(JsonNode node, String field) {
        JsonNode value = node.path(field);
        if (value.isMissingNode() || value.isNull()) {
            return "";
        }
        if (!value.isTextual()) {
            throw new JiraDirectoryUnavailableException();
        }
        return value.textValue();
    }

    private static Map<String, Set<String>> freeze(Map<String, Set<String>> index) {
        Map<String, Set<String>> frozen = new HashMap<>(index.size());
        index.forEach((key, members) -> frozen.put(key, Set.copyOf(members)));
        return Map.copyOf(frozen);
    }

    private static RoleActors roleActors(JsonNode role) {
        List<String> users = new ArrayList<>();
        List<GroupActor> groups = new ArrayList<>();
        for (JsonNode actor : array(role.path("actors"))) {
            switch (requiredValue(actor, "type")) {
                case "atlassian-user-role-actor" -> users.add(requiredValue(actor.path("actorUser"), "accountId"));
                case "atlassian-group-role-actor" -> {
                    JsonNode group = actor.path("actorGroup");
                    String groupId = group.path("groupId").asText("");
                    if (groupId.isBlank()) {
                        groups.add(GroupActor.byName(requiredValue(group, "name")));
                    } else {
                        groups.add(GroupActor.byId(groupId));
                    }
                }
                default -> throw new JiraDirectoryUnavailableException();
            }
        }
        return new RoleActors(users, groups);
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private static List<Option> readProjectRoles(Function<String, JsonNode> get) {
        // RESEARCH-007 section 2: project role links give names and IDs under read:jira-work.
        // Union the roles across browsable projects to avoid the site-wide administration endpoint.
        Map<String, Option> roles = new LinkedHashMap<>();
        for (JsonNode project : paginated(
                path -> page(get.apply(path), Function.identity()), "/project/search?action=browse&orderBy=key&")) {
            String projectId = numericId(requiredValue(project, "id"));
            projectRoleLinks(get.apply("/project/" + projectId + "/role")).forEach(roles::putIfAbsent);
        }
        return roles.values().stream().sorted(BY_NAME).toList();
    }

    private static Map<String, Option> projectRoleLinks(JsonNode roleLinks) {
        if (!roleLinks.isObject()) {
            throw new JiraDirectoryUnavailableException();
        }
        Map<String, Option> roles = new LinkedHashMap<>();
        roleLinks.fields().forEachRemaining(role -> {
            if (!ADD_ON_ROLE.equals(role.getKey())) {
                String link = role.getValue().asText("");
                String id = numericId(link.substring(link.lastIndexOf('/') + 1));
                roles.putIfAbsent(id, new Option(id, role.getKey()));
            }
        });
        return roles;
    }

    private static <T> List<T> paginated(Function<String, Page<T>> get, String path) {
        List<T> items = new ArrayList<>();
        int startAt = 0;
        while (true) {
            Page<T> page = get.apply(pagePath(path, startAt));
            items.addAll(page.values());
            if (page.last()) {
                return items;
            }
            startAt += page.values().size();
        }
    }

    private static String pagePath(String path, int startAt) {
        return path + "startAt=" + startAt + "&maxResults=" + PAGE_SIZE;
    }

    private static <T> Page<T> page(JsonNode json, Function<JsonNode, T> parse) {
        List<JsonNode> values = array(json.path("values"));
        JsonNode isLast = json.path("isLast");
        if (!isLast.isBoolean() || (!isLast.booleanValue() && values.isEmpty())) {
            throw new JiraDirectoryUnavailableException();
        }
        return new Page<>(values.stream().map(parse).toList(), isLast.booleanValue());
    }

    private <T> T readWithRetries(JiraDirectoryCredential credential, String path, Function<JsonNode, T> parse) {
        long deadline = nanoTime.getAsLong() + READ_BUDGET.toNanos();
        for (int attemptsLeft = MAX_ATTEMPTS; ; attemptsLeft--) {
            long remaining = remainingNanos(deadline);
            long attemptDeadline = deadline - remaining + Math.max(1, remaining / attemptsLeft);
            try {
                return read(credential, path, attemptDeadline, parse);
            } catch (JiraDirectoryUnavailableException failure) {
                if (attemptsLeft == 1
                        || deadline - nanoTime.getAsLong() <= 0
                        || Thread.currentThread().isInterrupted()) {
                    throw failure;
                }
            }
        }
    }

    private <T> T read(JiraDirectoryCredential credential, String path, long deadline, Function<JsonNode, T> parse) {
        try {
            var request = HttpRequest.newBuilder(URI.create(GATEWAY + credential.cloudId() + API + path))
                    .timeout(Duration.ofNanos(remainingNanos(deadline)))
                    .header("Authorization", "Bearer " + credential.appToken())
                    .header("Accept", "application/json")
                    .GET()
                    .build();
            var exchange = http.sendAsync(request, HttpResponse.BodyHandlers.ofString());
            try {
                // The shared budget also covers reading the response body.
                var response = exchange.get(remainingNanos(deadline), TimeUnit.NANOSECONDS);
                int status = response.statusCode();
                if (status < 200 || status >= 300) {
                    log.warn("Jira directory returned HTTP {}", status);
                    throw new JiraDirectoryUnavailableException(status);
                }
                remainingNanos(deadline);
                T result;
                try {
                    JsonNode json = mapper.readTree(response.body());
                    if (json == null || json.isMissingNode() || json.isNull()) {
                        throw new JiraDirectoryUnavailableException();
                    }
                    result = parse.apply(json);
                } catch (IOException | IllegalArgumentException | JiraDirectoryUnavailableException failure) {
                    throw new JiraDirectoryUnavailableException(status);
                }
                remainingNanos(deadline);
                return result;
            } finally {
                if (!exchange.isDone()) {
                    exchange.cancel(true);
                }
            }
        } catch (InterruptedException failure) {
            Thread.currentThread().interrupt();
            throw new JiraDirectoryUnavailableException();
        } catch (ExecutionException | TimeoutException | IllegalArgumentException failure) {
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

    private record Page<T>(List<T> values, boolean last) {}

    private record RoleActors(List<String> users, List<GroupActor> groups) {}

    private record GroupActor(boolean byId, String key) {
        static GroupActor byId(String groupId) {
            return new GroupActor(true, groupId);
        }

        static GroupActor byName(String name) {
            return new GroupActor(false, name);
        }
    }

    private record UserGroup(String groupId, String name) {}

    private record GroupIndex(Map<String, Set<String>> byId, Map<String, Set<String>> byName) {
        Set<String> membersById(String groupId) {
            return byId.getOrDefault(groupId, Set.of());
        }

        Set<String> membersOf(GroupActor group) {
            return (group.byId() ? byId : byName).getOrDefault(group.key(), Set.of());
        }
    }
}
