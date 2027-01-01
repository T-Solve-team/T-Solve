package vn.tsolve.tracker.client;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import vn.tsolve.tracker.dto.CommentRun;
import vn.tsolve.tracker.dto.DoneTransition;
import vn.tsolve.tracker.dto.JiraAccount;
import vn.tsolve.tracker.dto.TrackerAssignedIssues;
import vn.tsolve.tracker.dto.TrackerAssigneeChange;
import vn.tsolve.tracker.dto.TrackerComment;
import vn.tsolve.tracker.dto.TrackerCommentMeta;
import vn.tsolve.tracker.dto.TrackerCreateField;
import vn.tsolve.tracker.dto.TrackerIssueRecord;
import vn.tsolve.tracker.dto.TrackerIssueRecordPage;
import vn.tsolve.tracker.dto.TrackerIssueState;
import vn.tsolve.tracker.dto.TrackerIssueStatus;
import vn.tsolve.tracker.dto.TrackerIssueType;
import vn.tsolve.tracker.dto.TrackerProjectPage;
import vn.tsolve.tracker.dto.TrackerProjectRef;
import vn.tsolve.tracker.dto.TrackerRole;
import vn.tsolve.tracker.dto.TrackerRoleActors;
import vn.tsolve.tracker.dto.TrackerStatus;
import vn.tsolve.tracker.dto.TrackerTransition;
import vn.tsolve.tracker.dto.TrackerUrgencyFields;
import vn.tsolve.tracker.exception.JiraRejectedException;
import vn.tsolve.tracker.exception.JiraUnavailableException;

/**
 * Jira Cloud REST API v3 as the Workspace's service account: its scoped API token as Bearer through the Atlassian
 * gateway {@code https://api.atlassian.com/ex/jira/{cloudId}} (AC-012.9, KAN-344). Errors keep only the HTTP status:
 * Jira's body may quote the issue, and the token never leaves this class (Non-Functional 4, 9).
 */
@Component
public class JiraClient implements TicketTrackerClient {

    // Jira lists comments oldest first by default; the newest page is enough to find the one T-Solve posted.
    private static final String COMMENTS = "/rest/api/3/issue/{issueKey}/comment?orderBy=-created&maxResults=100";
    private static final String ISSUE_STATE =
            "/rest/api/3/issue/{issueKey}?fields=status,priority,assignee,reporter,project";

    private static final String ISSUE_STATUS = "/rest/api/3/issue/{issueKey}?fields=summary,status,assignee,project";

    private static final int PAGE_SIZE = 200;
    private static final int COUNTDOWN_PAGE_SIZE = 100;
    private static final int MAX_COUNTDOWN_PAGES = 10;
    private static final String COMMENTS_PAGED = "/rest/api/3/issue/{issueKey}/comment"
            + "?orderBy=-created&startAt={startAt}&maxResults=" + COUNTDOWN_PAGE_SIZE;
    private static final String CHANGELOG_PAGED =
            "/rest/api/3/issue/{issueKey}/changelog?startAt={startAt}&maxResults=" + COUNTDOWN_PAGE_SIZE;
    private static final String ISSUE_PROPERTY = "/rest/api/3/issue/{issueKey}/properties/{propertyKey}";
    private static final String ISSUE_TRANSITIONS = "/rest/api/3/issue/{issueKey}/transitions";
    private static final String TRANSITIONS_WITH_FIELDS = ISSUE_TRANSITIONS + "?expand=transitions.fields";
    private static final String ISSUE_BULK_FETCH = "/rest/api/3/issue/bulkfetch";
    private static final String SEARCH_JQL = "/rest/api/3/search/jql";
    private static final int MAX_ASSIGNEE_KEYS = 20;
    private static final int OPEN_ISSUE_PAGE_SIZE = 100;
    private static final int MAX_OPEN_ISSUE_PAGES = 5;
    // The SLA of Jira Service Management that says when an issue must be solved (AC-023.13).
    private static final String SLA_FIELD_TYPE = "com.atlassian.servicedesk:sd-sla-field";
    private static final String RESOLUTION_SLA = "Time to resolution";
    private static final Pattern CUSTOM_FIELD = Pattern.compile("customfield_[0-9]+");
    private static final int HISTORY_PAGE_SIZE = 100;
    private static final int MAX_ASSIGNED_ISSUES = 100;
    private static final List<String> ASSIGNED_FIELDS =
            List.of("summary", "project", "priority", "status", "updated", "assignee");
    private static final Pattern STATUS_ID = Pattern.compile("[0-9]{1,19}");
    private static final List<String> HISTORY_FIELDS =
            List.of("created", "resolutiondate", "status", "statuscategorychangedate", "reporter");
    // JQL has no zone in a time literal: it is read in the user's zone, at most 14 hours from UTC.
    private static final Duration MAX_ZONE_OFFSET = Duration.ofHours(14);
    private static final DateTimeFormatter JQL_TIME =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneOffset.UTC);
    // Validate issue keys and allow only safe shapes in JQL string literals (AC-023.2).
    private static final Pattern ISSUE_KEY = Pattern.compile("[A-Z][A-Z0-9_]*-[0-9]+");
    private static final Pattern PROJECT_KEY = Pattern.compile("[A-Z][A-Z0-9_]*");
    private static final Pattern ACCOUNT_ID = Pattern.compile("[A-Za-z0-9:_-]+");
    // Jira Cloud timestamps use +0000/+0700 without a colon as well as ISO offsets (+07:00, Z).
    private static final DateTimeFormatter JIRA_TIMESTAMP = new DateTimeFormatterBuilder()
            .append(DateTimeFormatter.ISO_LOCAL_DATE_TIME)
            .appendPattern("[XXX][XX][X]")
            .toFormatter();
    private static final String ISSUE_TYPES =
            "/rest/api/3/issue/createmeta/{projectKey}/issuetypes?startAt={startAt}&maxResults=" + PAGE_SIZE;
    private static final String CREATE_FIELDS = "/rest/api/3/issue/createmeta/{projectKey}/issuetypes/{issueTypeId}"
            + "?startAt={startAt}&maxResults=" + PAGE_SIZE;

    private static final String GATEWAY = "https://api.atlassian.com/ex/jira/";
    // Only a canonical UUID may become part of the gateway path (workspace AC-011.8).
    private static final Pattern CLOUD_ID =
            Pattern.compile("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");

    private final RestClient.Builder builder;
    private final String gateway;

    @Autowired
    public JiraClient(
            @Value("${tsolve.tracker.jira.connect-timeout:5s}") Duration connectTimeout,
            @Value("${tsolve.tracker.jira.read-timeout:10s}") Duration readTimeout) {
        this(connectTimeout, readTimeout, GATEWAY);
    }

    /** For tests: real timeouts with the gateway replaced by a local stub server ({@code <base>/ex/jira/}). */
    public JiraClient(Duration connectTimeout, Duration readTimeout, String gateway) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(connectTimeout);
        factory.setReadTimeout(readTimeout);
        this.builder = RestClient.builder().requestFactory(factory);
        this.gateway = gateway;
    }

    /** For tests: a builder bound to a mock server. */
    public JiraClient(RestClient.Builder builder) {
        this.builder = builder;
        this.gateway = GATEWAY;
    }

    @Override
    public String addComment(JiraAccount account, String issueKey, List<String> paragraphs) {
        return addComment(account, issueKey, paragraphs, false);
    }

    @Override
    public String addComment(JiraAccount account, String issueKey, List<String> paragraphs, boolean customerVisible) {
        if (paragraphs == null) {
            throw new IllegalArgumentException("Comment paragraphs are required");
        }
        return postComment(account, issueKey, adf(paragraphs), customerVisible);
    }

    @Override
    public String addLinkedComment(
            JiraAccount account, String issueKey, List<List<CommentRun>> paragraphs, boolean customerVisible) {
        if (paragraphs == null) {
            throw new IllegalArgumentException("Comment paragraphs are required");
        }
        return postComment(account, issueKey, linkedAdf(paragraphs), customerVisible);
    }

    private String postComment(
            JiraAccount account, String issueKey, Map<String, Object> document, boolean customerVisible) {
        if (issueKey == null || issueKey.isBlank()) {
            throw new IllegalArgumentException("Issue key is required");
        }
        Map<String, Object> body;
        if (customerVisible) {
            body = Map.of(
                    "body",
                    document,
                    "properties",
                    List.of(Map.of("key", "sd.public.comment", "value", Map.of("internal", false))));
        } else {
            body = Map.of("body", document);
        }
        JsonNode created = call(() -> http(account)
                .post()
                .uri("/rest/api/3/issue/{issueKey}/comment", issueKey)
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve()
                .body(JsonNode.class));
        // A success without an id would mark the result as commented with nothing to point at (BUG-167).
        return requiredText(created, "id");
    }

    @Override
    public Optional<String> findComment(JiraAccount account, String issueKey, String textPrefix) {
        RestClient http = http(account);
        String accountId = selfAccountId(http);
        JsonNode page = call(() -> http.get().uri(COMMENTS, issueKey).retrieve().body(JsonNode.class));
        if (page == null) {
            throw new JiraUnavailableException(0);
        }
        for (JsonNode comment : page.path("comments")) {
            boolean ours =
                    accountId.equals(comment.path("author").path("accountId").asText());
            if (ours && AdfTextExtractor.toText(comment.path("body")).startsWith(textPrefix)) {
                return Optional.of(comment.path("id").asText());
            }
        }
        return Optional.empty();
    }

    @Override
    public List<TrackerComment> comments(JiraAccount account, String issueKey) {
        RestClient http = http(account);
        String accountId = selfAccountId(http);
        JsonNode page = call(() -> http.get().uri(COMMENTS, issueKey).retrieve().body(JsonNode.class));
        List<TrackerComment> comments = new ArrayList<>();
        for (JsonNode comment : items(page, "comments")) {
            String author = comment.path("author").path("accountId").asText("");
            if (!accountId.equals(author)) {
                comments.add(new TrackerComment(author, AdfTextExtractor.toText(comment.path("body"))));
            }
        }
        // COMMENTS lists the newest first
        return comments.reversed();
    }

    @Override
    public Optional<String> findProject(JiraAccount account, String projectKey) {
        try {
            JsonNode project = call(() -> http(account)
                    .get()
                    .uri("/rest/api/3/project/{projectKey}", projectKey)
                    .retrieve()
                    .body(JsonNode.class));
            return Optional.of(requiredString(project, "key"));
        } catch (JiraRejectedException e) {
            if (e.getStatus() == 404) {
                return Optional.empty();
            }
            throw e;
        }
    }

    @Override
    public TrackerProjectPage searchProjects(JiraAccount account, int startAt) {
        JsonNode page = call(() -> http(account)
                .get()
                .uri("/rest/api/3/project/search?orderBy=key&startAt={startAt}&maxResults=50", startAt)
                .retrieve()
                .body(JsonNode.class));
        List<TrackerProjectRef> projects = new ArrayList<>();
        for (JsonNode project : items(page, "values")) {
            JsonNode category = project.path("projectCategory");
            projects.add(new TrackerProjectRef(
                    requiredString(project, "key"),
                    requiredString(project, "name"),
                    optionalText(category.path("id")),
                    optionalText(category.path("name"))));
        }
        return new TrackerProjectPage(projects, page.path("isLast").asBoolean(true));
    }

    @Override
    public List<TrackerStatus> projectStatuses(JiraAccount account, String projectKey) {
        JsonNode issueTypes = call(() -> http(account)
                .get()
                .uri("/rest/api/3/project/{projectKey}/statuses", projectKey)
                .retrieve()
                .body(JsonNode.class));
        if (issueTypes == null || !issueTypes.isArray()) {
            throw new JiraUnavailableException(0);
        }
        List<TrackerStatus> statuses = new ArrayList<>();
        for (JsonNode issueType : issueTypes) {
            JsonNode issueStatuses = issueType.path("statuses");
            if (!issueStatuses.isArray()) {
                throw new JiraUnavailableException(0);
            }
            for (JsonNode status : issueStatuses) {
                String id = requiredString(status, "id");
                String name = requiredString(status, "name");
                boolean done =
                        "done".equals(status.path("statusCategory").path("key").asText());
                statuses.add(new TrackerStatus(id, name, done));
            }
        }
        return List.copyOf(statuses);
    }

    @Override
    public List<TrackerIssueType> projectIssueTypes(JiraAccount account, String projectKey) {
        JsonNode project = call(() -> http(account)
                .get()
                .uri("/rest/api/3/project/{projectKey}", projectKey)
                .retrieve()
                .body(JsonNode.class));
        List<TrackerIssueType> types = new ArrayList<>();
        for (JsonNode type : items(project, "issueTypes")) {
            JsonNode level = type.path("hierarchyLevel");
            types.add(new TrackerIssueType(
                    requiredString(type, "id"),
                    requiredString(type, "name"),
                    type.path("subtask").asBoolean(false),
                    level.isInt() ? level.intValue() : null));
        }
        return List.copyOf(types);
    }

    @Override
    public boolean hasProjectPermissions(JiraAccount account, String projectKey, List<String> permissions) {
        // The permission names are T-Solve's constants; only the project key comes from data, so it is a variable.
        JsonNode answer = call(() -> http(account)
                .get()
                .uri(
                        "/rest/api/3/mypermissions?projectKey={projectKey}&permissions="
                                + String.join(",", permissions),
                        projectKey)
                .retrieve()
                .body(JsonNode.class));
        if (answer == null || !answer.path("permissions").isObject()) {
            throw new JiraUnavailableException(0);
        }
        return permissions.stream().allMatch(permission -> answer.path("permissions")
                .path(permission)
                .path("havePermission")
                .booleanValue());
    }

    @Override
    public List<TrackerRole> projectRoles(JiraAccount account, String projectKey) {
        // {"Member": "https://…/rest/api/3/project/10001/role/10015", …}: the id is the last part of each link.
        JsonNode roles = call(() -> http(account)
                .get()
                .uri("/rest/api/3/project/{projectKey}/role", projectKey)
                .retrieve()
                .body(JsonNode.class));
        if (roles == null || !roles.isObject()) {
            throw new JiraUnavailableException(0);
        }
        List<TrackerRole> read = new ArrayList<>();
        roles.fields().forEachRemaining(role -> {
            String link = role.getValue().asText("");
            String id = link.substring(link.lastIndexOf('/') + 1);
            if (id.chars().allMatch(Character::isDigit) && !id.isEmpty()) {
                read.add(new TrackerRole(Long.parseLong(id), role.getKey()));
            }
        });
        return List.copyOf(read);
    }

    @Override
    public TrackerRoleActors roleActors(JiraAccount account, String projectKey, long roleId) {
        JsonNode role = call(() -> http(account)
                .get()
                .uri("/rest/api/3/project/{projectKey}/role/{roleId}", projectKey, roleId)
                .retrieve()
                .body(JsonNode.class));
        if (role == null || !role.path("actors").isArray()) {
            throw new JiraUnavailableException(0);
        }
        List<TrackerRoleActors.Person> people = new ArrayList<>();
        List<String> groups = new ArrayList<>();
        for (JsonNode actor : role.path("actors")) {
            String type = actor.path("type").asText("");
            if ("atlassian-user-role-actor".equals(type)) {
                String accountId = actor.path("actorUser").path("accountId").asText("");
                if (!accountId.isBlank()) {
                    String name = actor.path("displayName").asText("");
                    people.add(new TrackerRoleActors.Person(accountId, name.isBlank() ? accountId : name));
                }
            } else if ("atlassian-group-role-actor".equals(type)) {
                String name = actor.path("actorGroup")
                        .path("name")
                        .asText(actor.path("displayName").asText(""));
                if (!name.isBlank()) {
                    groups.add(name);
                }
            }
        }
        return new TrackerRoleActors(people, groups);
    }

    @Override
    public Optional<List<TrackerCreateField>> createFields(
            JiraAccount account, String projectKey, String issueTypeName) {
        RestClient http = http(account);
        Optional<String> issueTypeId = Optional.empty();
        for (JsonNode type : pages(http, ISSUE_TYPES, "issueTypes", projectKey)) {
            if (issueTypeName.equalsIgnoreCase(type.path("name").asText())
                    && !type.path("subtask").booleanValue()) {
                issueTypeId = Optional.of(requiredText(type, "id"));
                break;
            }
        }
        if (issueTypeId.isEmpty()) {
            return Optional.empty();
        }
        List<TrackerCreateField> fields = new ArrayList<>();
        for (JsonNode field : pages(http, CREATE_FIELDS, "fields", projectKey, issueTypeId.get())) {
            fields.add(new TrackerCreateField(
                    requiredText(field, "fieldId"),
                    field.path("required").booleanValue(),
                    field.path("hasDefaultValue").booleanValue()));
        }
        return Optional.of(List.copyOf(fields));
    }

    @Override
    public TrackerIssueState issueState(JiraAccount account, String issueKey) {
        JsonNode issue = call(
                () -> http(account).get().uri(ISSUE_STATE, issueKey).retrieve().body(JsonNode.class));
        if (issue == null || !issue.path("fields").isObject()) {
            throw new JiraUnavailableException(0);
        }
        JsonNode fields = issue.path("fields");
        return new TrackerIssueState(
                optionalText(fields.path("status").path("statusCategory").path("key")),
                optionalText(fields.path("priority").path("name")),
                optionalText(fields.path("assignee").path("accountId")),
                optionalText(fields.path("reporter").path("accountId")),
                optionalText(fields.path("project").path("key")),
                optionalText(fields.path("project").path("projectTypeKey")));
    }

    @Override
    public Optional<String> userEmail(JiraAccount account, String accountId) {
        if (accountId == null || accountId.isBlank()) {
            return Optional.empty();
        }
        JsonNode user;
        try {
            user = call(() -> http(account)
                    .get()
                    .uri("/rest/api/3/user?accountId={accountId}", accountId)
                    .retrieve()
                    .body(JsonNode.class));
        } catch (JiraRejectedException e) {
            // 403 or 404: the email is optional, the caller goes on without it (AC-011.12).
            return Optional.empty();
        }
        return Optional.ofNullable(user == null ? null : optionalText(user.path("emailAddress")));
    }

    @Override
    public void assign(JiraAccount account, String issueKey, String jiraAccountId) {
        if (jiraAccountId == null || jiraAccountId.isBlank()) {
            throw new IllegalArgumentException("Jira account id is required");
        }
        Map<String, String> body = Map.of("accountId", jiraAccountId);
        call(() -> http(account)
                .put()
                .uri("/rest/api/3/issue/{issueKey}/assignee", issueKey)
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve()
                .toBodilessEntity());
    }

    @Override
    public Map<String, String> assignees(JiraAccount account, Collection<String> issueKeys) {
        List<String> keys =
                matching(issueKeys, ISSUE_KEY).stream().limit(MAX_ASSIGNEE_KEYS).toList();
        if (keys.isEmpty()) {
            return Map.of();
        }
        RestClient http = http(account);
        Map<String, Object> body = Map.of("issueIdsOrKeys", keys, "fields", List.of("assignee"));
        JsonNode response = call(() -> http.post()
                .uri(ISSUE_BULK_FETCH)
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve()
                .body(JsonNode.class));
        if (response == null) {
            throw new JiraUnavailableException(0);
        }
        Map<String, String> assignees = new LinkedHashMap<>();
        for (JsonNode issue : items(response, "issues")) {
            String key = optionalText(issue.path("key"));
            String accountId =
                    optionalText(issue.path("fields").path("assignee").path("accountId"));
            if (key != null && accountId != null) {
                assignees.put(key, accountId);
            }
        }
        return assignees;
    }

    @Override
    public Optional<String> resolutionSlaField(JiraAccount account) {
        JsonNode fields = call(
                () -> http(account).get().uri("/rest/api/3/field").retrieve().body(JsonNode.class));
        if (fields == null || !fields.isArray()) {
            throw new JiraUnavailableException(0);
        }
        for (JsonNode field : fields) {
            String id = optionalText(field.path("id"));
            // Jira translates the name into the reader's language and keeps the original beside it.
            String name = optionalText(field.path("untranslatedName"));
            if (id != null
                    && CUSTOM_FIELD.matcher(id).matches()
                    && SLA_FIELD_TYPE.equals(optionalText(field.path("schema").path("custom")))
                    && RESOLUTION_SLA.equalsIgnoreCase(name != null ? name : optionalText(field.path("name")))) {
                return Optional.of(id);
            }
        }
        return Optional.empty();
    }

    @Override
    public TrackerUrgencyFields urgencyFields(JiraAccount account, String issueKey, String slaFieldId) {
        String fields = String.join(",", urgencyFieldNames(slaFieldId));
        JsonNode issue = call(() -> http(account)
                .get()
                .uri("/rest/api/3/issue/{issueKey}?fields={fields}", issueKey, fields)
                .retrieve()
                .body(JsonNode.class));
        if (issue == null || !issue.path("fields").isObject()) {
            throw new JiraUnavailableException(0);
        }
        return urgencyFields(issue.path("fields"), slaFieldId);
    }

    @Override
    public List<TrackerUrgencyFields> openIssues(
            JiraAccount account, String projectKey, Collection<String> accountIds, String slaFieldId) {
        List<String> ids = matching(accountIds, ACCOUNT_ID);
        if (ids.isEmpty()
                || projectKey == null
                || !PROJECT_KEY.matcher(projectKey).matches()) {
            return List.of();
        }
        String jql =
                "project = \"" + projectKey + "\" AND assignee in (" + quotedList(ids) + ") AND statusCategory != Done";
        RestClient http = http(account);
        List<TrackerUrgencyFields> open = new ArrayList<>();
        String pageToken = null;
        // ponytail: stops at 5 pages (500 issues); enough to rank Resolvers by load.
        for (int pageIndex = 0; pageIndex < MAX_OPEN_ISSUE_PAGES; pageIndex++) {
            JsonNode page = searchPage(http, jql, urgencyFieldNames(slaFieldId), OPEN_ISSUE_PAGE_SIZE, pageToken);
            for (JsonNode issue : items(page, "issues")) {
                TrackerUrgencyFields fields = urgencyFields(issue.path("fields"), slaFieldId);
                if (fields.assigneeAccountId() != null) {
                    open.add(fields);
                }
            }
            pageToken = optionalText(page.path("nextPageToken"));
            if (page.path("isLast").asBoolean(true) || pageToken == null) {
                break;
            }
        }
        return List.copyOf(open);
    }

    private static List<String> urgencyFieldNames(String slaFieldId) {
        return slaFieldId == null
                ? List.of("assignee", "priority", "duedate")
                : List.of("assignee", "priority", "duedate", slaFieldId);
    }

    private static TrackerUrgencyFields urgencyFields(JsonNode fields, String slaFieldId) {
        return new TrackerUrgencyFields(
                optionalText(fields.path("assignee").path("accountId")),
                optionalText(fields.path("priority").path("name")),
                optionalDate(fields.path("duedate")),
                slaFieldId == null ? null : slaBreachAt(fields.path(slaFieldId)));
    }

    /** When the running SLA cycle breaches; null while it is paused, completed or missing (AC-023.13). */
    private static Instant slaBreachAt(JsonNode sla) {
        JsonNode cycle = sla.path("ongoingCycle");
        JsonNode breach = cycle.path("breachTime").path("epochMillis");
        return cycle.path("paused").asBoolean(false) || !breach.canConvertToLong()
                ? null
                : Instant.ofEpochMilli(breach.longValue());
    }

    private static LocalDate optionalDate(JsonNode node) {
        String text = optionalText(node);
        if (text == null) {
            return null;
        }
        try {
            return LocalDate.parse(text);
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    @Override
    public TrackerIssueRecordPage issuesSince(JiraAccount account, String projectKey, Instant since, String pageToken) {
        if (projectKey == null || !PROJECT_KEY.matcher(projectKey).matches()) {
            throw new JiraRejectedException(400);
        }
        String from = JQL_TIME.format(since.minus(MAX_ZONE_OFFSET));
        String jql = "project = \"" + projectKey + "\" AND (created >= \"" + from + "\" OR resolved >= \"" + from
                + "\" OR statusCategoryChangedDate >= \"" + from + "\") ORDER BY created DESC, key DESC";
        JsonNode page = searchPage(http(account), jql, HISTORY_FIELDS, HISTORY_PAGE_SIZE, pageToken);
        List<TrackerIssueRecord> issues = new ArrayList<>();
        for (JsonNode issue : items(page, "issues")) {
            JsonNode fields = issue.path("fields");
            issues.add(new TrackerIssueRecord(
                    requiredString(issue, "key"),
                    requiredTimestamp(fields, "created"),
                    optionalTimestamp(fields, "resolutiondate"),
                    requiredString(fields.path("status").path("statusCategory"), "key"),
                    optionalTimestamp(fields, "statuscategorychangedate"),
                    optionalText(fields.path("reporter").path("accountId"))));
        }
        String next = optionalText(page.path("nextPageToken"));
        return new TrackerIssueRecordPage(
                List.copyOf(issues), page.path("isLast").asBoolean(false) ? null : next);
    }

    @Override
    public TrackerAssignedIssues assignedIssues(
            JiraAccount account,
            String accountId,
            Collection<String> projectKeys,
            boolean includeDone,
            Collection<String> statusIds,
            String pageToken) {
        List<String> projects = matching(projectKeys, PROJECT_KEY);
        List<String> statuses = matching(statusIds, STATUS_ID);
        if (projects.isEmpty()
                || accountId == null
                || !ACCOUNT_ID.matcher(accountId).matches()) {
            return new TrackerAssignedIssues(List.of(), null);
        }
        RestClient http = http(account);
        JsonNode page = searchAssigned(http, account, accountId, projects, includeDone, statuses, pageToken);
        if (page == null) {
            return new TrackerAssignedIssues(List.of(), null);
        }
        List<TrackerAssignedIssues.Issue> issues = new ArrayList<>();
        for (JsonNode issue : items(page, "issues")) {
            JsonNode fields = issue.path("fields");
            if (!accountId.equals(optionalText(fields.path("assignee").path("accountId")))
                    || !projects.contains(optionalText(fields.path("project").path("key")))) {
                continue;
            }
            JsonNode status = fields.path("status");
            issues.add(new TrackerAssignedIssues.Issue(
                    requiredString(issue, "key"),
                    fields.path("summary").asText(""),
                    requiredString(fields.path("project"), "key"),
                    requiredString(fields.path("project"), "name"),
                    optionalText(fields.path("priority").path("name")),
                    requiredString(status, "name"),
                    requiredString(status.path("statusCategory"), "key"),
                    requiredTimestamp(fields, "updated")));
        }
        String next = page.path("isLast").asBoolean(false) ? null : optionalText(page.path("nextPageToken"));
        return new TrackerAssignedIssues(List.copyOf(issues), next);
    }

    private JsonNode searchAssigned(
            RestClient http,
            JiraAccount account,
            String accountId,
            List<String> projects,
            boolean includeDone,
            List<String> statusIds,
            String pageToken) {
        try {
            return searchPage(
                    http,
                    assignedJql(accountId, projects, includeDone, statusIds),
                    ASSIGNED_FIELDS,
                    MAX_ASSIGNED_ISSUES,
                    pageToken);
        } catch (JiraRejectedException e) {
            if (e.getStatus() != 400) {
                throw e;
            }
            // A project Jira no longer knows makes "project in (...)" fail with 400; drop unknown keys once.
            List<String> known = projects.stream()
                    .filter(key -> findProject(account, key).filter(key::equals).isPresent())
                    .toList();
            if (known.isEmpty()) {
                return null;
            }
            if (known.size() == projects.size()) {
                throw e;
            }
            return searchPage(
                    http,
                    assignedJql(accountId, known, includeDone, statusIds),
                    ASSIGNED_FIELDS,
                    MAX_ASSIGNED_ISSUES,
                    pageToken);
        }
    }

    private static String assignedJql(
            String accountId, List<String> projects, boolean includeDone, List<String> statusIds) {
        return "assignee = \"" + accountId + "\" AND project in (" + quotedList(projects) + ")"
                + (includeDone ? "" : " AND statusCategory != Done")
                + (statusIds.isEmpty() ? "" : " AND status in (" + String.join(", ", statusIds) + ")")
                + " ORDER BY updated DESC, key DESC";
    }

    @Override
    public TrackerIssueStatus issueStatus(JiraAccount account, String issueKey) {
        JsonNode issue = call(
                () -> http(account).get().uri(ISSUE_STATUS, issueKey).retrieve().body(JsonNode.class));
        JsonNode fields = issue == null ? null : issue.get("fields");
        if (fields == null) {
            throw new JiraUnavailableException(0);
        }
        JsonNode status = fields.path("status");
        return new TrackerIssueStatus(
                requiredString(issue, "key"),
                requiredString(fields.path("project"), "key"),
                fields.path("summary").asText(""),
                requiredString(status, "id"),
                requiredString(status, "name"),
                requiredString(status.path("statusCategory"), "key"),
                optionalText(fields.path("assignee").path("accountId")));
    }

    @Override
    public List<TrackerTransition> transitions(JiraAccount account, String issueKey) {
        JsonNode response = call(() -> http(account)
                .get()
                .uri(TRANSITIONS_WITH_FIELDS, issueKey)
                .retrieve()
                .body(JsonNode.class));
        List<TrackerTransition> transitions = new ArrayList<>();
        for (JsonNode transition : items(response, "transitions")) {
            JsonNode target = transition.path("to");
            transitions.add(new TrackerTransition(
                    requiredString(transition, "id"),
                    requiredString(target, "name"),
                    requiredString(target.path("statusCategory"), "key"),
                    needsInput(transition.path("fields"))));
        }
        return List.copyOf(transitions);
    }

    private static boolean needsInput(JsonNode fields) {
        for (JsonNode field : fields) {
            if (field.path("required").asBoolean(false)
                    && !field.path("hasDefaultValue").asBoolean(false)) {
                return true;
            }
        }
        return false;
    }

    private JsonNode searchPage(
            RestClient http, String jql, List<String> fields, int maxResults, String nextPageToken) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("jql", jql);
        body.put("fields", fields);
        body.put("maxResults", maxResults);
        if (nextPageToken != null) {
            body.put("nextPageToken", nextPageToken);
        }
        JsonNode page = call(() -> http.post()
                .uri(SEARCH_JQL)
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve()
                .body(JsonNode.class));
        if (page == null) {
            throw new JiraUnavailableException(0);
        }
        return page;
    }

    private static List<String> matching(Collection<String> values, Pattern pattern) {
        if (values == null) {
            return List.of();
        }
        Set<String> kept = new LinkedHashSet<>();
        for (String value : values) {
            if (value != null && pattern.matcher(value).matches()) {
                kept.add(value);
            }
        }
        return List.copyOf(kept);
    }

    private static String quotedList(List<String> values) {
        return String.join(
                ", ", values.stream().map(value -> "\"" + value + "\"").toList());
    }

    @Override
    public String selfAccountId(JiraAccount account) {
        return selfAccountId(http(account));
    }

    @Override
    public Optional<String> issueLinkType(JiraAccount account, String name) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Issue link type name is required");
        }
        JsonNode response = call(() ->
                http(account).get().uri("/rest/api/3/issueLinkType").retrieve().body(JsonNode.class));
        if (response == null || !response.path("issueLinkTypes").isArray()) {
            throw new JiraUnavailableException(0);
        }
        for (JsonNode linkType : response.path("issueLinkTypes")) {
            String candidate = optionalText(linkType.path("name"));
            if (candidate != null && candidate.equalsIgnoreCase(name)) {
                return Optional.of(candidate);
            }
        }
        return Optional.empty();
    }

    @Override
    public void linkIssues(JiraAccount account, String typeName, String issueKey, String otherKey) {
        if (typeName == null || typeName.isBlank()) {
            throw new IllegalArgumentException("Issue link type name is required");
        }
        if (issueKey == null || issueKey.isBlank()) {
            throw new IllegalArgumentException("Issue key is required");
        }
        if (otherKey == null || otherKey.isBlank()) {
            throw new IllegalArgumentException("Other issue key is required");
        }
        // Jira's POST /issueLink directs the outward verb ("duplicates") from inwardIssue to outwardIssue,
        // so issueKey is inwardIssue and otherKey is outwardIssue for issueKey to read "duplicates <otherKey>".
        Map<String, Object> body = Map.of(
                "type", Map.of("name", typeName),
                "inwardIssue", Map.of("key", issueKey),
                "outwardIssue", Map.of("key", otherKey));
        call(() -> http(account)
                .post()
                .uri("/rest/api/3/issueLink")
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve()
                .toBodilessEntity());
    }

    @Override
    public boolean hasIssueLink(JiraAccount account, String typeName, String issueKey, String otherKey) {
        JsonNode issue = call(() -> http(account)
                .get()
                .uri("/rest/api/3/issue/{issueKey}?fields=issuelinks", issueKey)
                .retrieve()
                .body(JsonNode.class));
        if (issue == null || !issue.path("fields").path("issuelinks").isArray()) {
            throw new JiraUnavailableException(0);
        }
        for (JsonNode link : issue.path("fields").path("issuelinks")) {
            // Jira names only the other issue of a link, as inwardIssue or outwardIssue by its direction.
            if (typeName.equalsIgnoreCase(optionalText(link.path("type").path("name")))
                    && (otherKey.equals(optionalText(link.path("inwardIssue").path("key")))
                            || otherKey.equals(
                                    optionalText(link.path("outwardIssue").path("key"))))) {
                return true;
            }
        }
        return false;
    }

    @Override
    public List<TrackerCommentMeta> commentAuthorsSince(JiraAccount account, String issueKey, Instant since) {
        if (issueKey == null || issueKey.isBlank()) {
            throw new IllegalArgumentException("Issue key is required");
        }
        if (since == null) {
            throw new IllegalArgumentException("Since instant is required");
        }
        RestClient http = http(account);
        List<TrackerCommentMeta> comments = new ArrayList<>();
        int startAt = 0;
        for (int pageIndex = 0; pageIndex < MAX_COUNTDOWN_PAGES; pageIndex++) {
            int currentStart = startAt;
            JsonNode page = call(() -> http.get()
                    .uri(COMMENTS_PAGED, issueKey, currentStart)
                    .retrieve()
                    .body(JsonNode.class));
            JsonNode pageComments = items(page, "comments");
            if (pageComments.isEmpty()) {
                break;
            }
            boolean reachedCutoff = false;
            for (JsonNode comment : pageComments) {
                Instant created = requiredTimestamp(comment, "created");
                if (!created.isAfter(since)) {
                    reachedCutoff = true;
                    break;
                }
                // Only author and creation time are read; the body is never mapped (AC-021.7).
                String authorAccountId = optionalText(comment.path("author").path("accountId"));
                comments.add(new TrackerCommentMeta(authorAccountId, created));
            }
            startAt += pageComments.size();
            if (reachedCutoff || isLastPage(page, startAt)) {
                break;
            }
        }
        return List.copyOf(comments);
    }

    @Override
    public List<TrackerAssigneeChange> assigneeChangesSince(JiraAccount account, String issueKey, Instant since) {
        if (issueKey == null || issueKey.isBlank()) {
            throw new IllegalArgumentException("Issue key is required");
        }
        if (since == null) {
            throw new IllegalArgumentException("Since instant is required");
        }
        RestClient http = http(account);
        List<TrackerAssigneeChange> changes = new ArrayList<>();
        int startAt = 0;
        for (int pageIndex = 0; pageIndex < MAX_COUNTDOWN_PAGES; pageIndex++) {
            int currentStart = startAt;
            JsonNode page = call(() -> http.get()
                    .uri(CHANGELOG_PAGED, issueKey, currentStart)
                    .retrieve()
                    .body(JsonNode.class));
            JsonNode histories = items(page, "values");
            if (histories.isEmpty()) {
                break;
            }
            for (JsonNode history : histories) {
                Instant created = requiredTimestamp(history, "created");
                if (!created.isAfter(since)) {
                    continue;
                }
                JsonNode historyItems = history.path("items");
                if (!historyItems.isArray()) {
                    throw new JiraUnavailableException(0);
                }
                if (hasAssigneeChange(historyItems)) {
                    String authorAccountId = optionalText(history.path("author").path("accountId"));
                    changes.add(new TrackerAssigneeChange(authorAccountId, created));
                }
            }
            startAt += histories.size();
            if (isLastPage(page, startAt)) {
                break;
            }
        }
        return List.copyOf(changes);
    }

    @Override
    public Optional<JsonNode> issueProperty(JiraAccount account, String issueKey, String propertyKey) {
        if (issueKey == null || issueKey.isBlank()) {
            throw new IllegalArgumentException("Issue key is required");
        }
        if (propertyKey == null || propertyKey.isBlank()) {
            throw new IllegalArgumentException("Property key is required");
        }
        try {
            JsonNode response = call(() -> http(account)
                    .get()
                    .uri(ISSUE_PROPERTY, issueKey, propertyKey)
                    .retrieve()
                    .body(JsonNode.class));
            if (response == null || !response.isObject() || !response.has("value")) {
                throw new JiraUnavailableException(0);
            }
            JsonNode value = response.get("value");
            return value.isNull() ? Optional.empty() : Optional.of(value);
        } catch (JiraRejectedException e) {
            if (e.getStatus() == 404) {
                return Optional.empty();
            }
            throw e;
        }
    }

    @Override
    public void setIssueProperty(JiraAccount account, String issueKey, String propertyKey, JsonNode value) {
        if (issueKey == null || issueKey.isBlank()) {
            throw new IllegalArgumentException("Issue key is required");
        }
        if (propertyKey == null || propertyKey.isBlank()) {
            throw new IllegalArgumentException("Property key is required");
        }
        if (value == null || value.isNull()) {
            throw new IllegalArgumentException("Property value is required");
        }
        call(() -> http(account)
                .put()
                .uri(ISSUE_PROPERTY, issueKey, propertyKey)
                .contentType(MediaType.APPLICATION_JSON)
                .body(value)
                .retrieve()
                .toBodilessEntity());
    }

    @Override
    public DoneTransition doneTransition(JiraAccount account, String issueKey) {
        if (issueKey == null || issueKey.isBlank()) {
            throw new IllegalArgumentException("Issue key is required");
        }
        return DoneTransition.choose(transitions(account, issueKey));
    }

    @Override
    public void transition(JiraAccount account, String issueKey, String transitionId) {
        if (issueKey == null || issueKey.isBlank()) {
            throw new IllegalArgumentException("Issue key is required");
        }
        if (transitionId == null || transitionId.isBlank()) {
            throw new IllegalArgumentException("Transition id is required");
        }
        Map<String, Object> body = Map.of("transition", Map.of("id", transitionId));
        call(() -> http(account)
                .post()
                .uri(ISSUE_TRANSITIONS, issueKey)
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve()
                .toBodilessEntity());
    }

    private static boolean hasAssigneeChange(JsonNode historyItems) {
        for (JsonNode item : historyItems) {
            if ("assignee".equals(item.path("field").asText())) {
                return true;
            }
        }
        return false;
    }

    private static boolean isLastPage(JsonNode page, int nextStartAt) {
        if (page.has("isLast") && page.get("isLast").isBoolean()) {
            return page.get("isLast").booleanValue();
        }
        return nextStartAt >= page.path("total").asInt(0);
    }

    private static Instant requiredTimestamp(JsonNode node, String field) {
        String value = requiredString(node, field);
        try {
            return OffsetDateTime.parse(value, JIRA_TIMESTAMP).toInstant();
        } catch (DateTimeParseException e) {
            throw new JiraUnavailableException(0);
        }
    }

    private static Instant optionalTimestamp(JsonNode node, String field) {
        return optionalText(node.path(field)) == null ? null : requiredTimestamp(node, field);
    }

    private String selfAccountId(RestClient http) {
        JsonNode me = call(() -> http.get().uri("/rest/api/3/myself").retrieve().body(JsonNode.class));
        // Without the account id no comment can be recognised as ours, and "not found" would post a second one
        // (BUG-168).
        return requiredString(me, "accountId");
    }

    // Every item of a startAt/total paged list; {@code uri} ends with the startAt variable, after {@code args}.
    private List<JsonNode> pages(RestClient http, String uri, String listName, Object... args) {
        List<JsonNode> all = new ArrayList<>();
        while (true) {
            Object[] page = Arrays.copyOf(args, args.length + 1);
            page[args.length] = all.size();
            JsonNode answer = call(() -> http.get().uri(uri, page).retrieve().body(JsonNode.class));
            JsonNode items = items(answer, listName);
            items.forEach(all::add);
            if (items.isEmpty() || all.size() >= answer.path("total").asInt(0)) {
                return all;
            }
        }
    }

    // Jira Cloud names the list issueTypes / fields; older answers call it values.
    private static JsonNode items(JsonNode page, String name) {
        JsonNode items = page == null ? null : page.has(name) ? page.get(name) : page.get("values");
        if (items == null || !items.isArray()) {
            throw new JiraUnavailableException(0);
        }
        return items;
    }

    private static String optionalText(JsonNode node) {
        // Every caller passes a path(..) result, which is a MissingNode rather than null.
        if (!node.isTextual()) {
            return null;
        }
        String value = node.asText();
        return value.isBlank() ? null : value;
    }

    private static String requiredString(JsonNode node, String field) {
        if (node == null || !node.path(field).isTextual()) {
            throw new JiraUnavailableException(0);
        }
        return requiredText(node, field);
    }

    // An answer Jira should never give: treated as unavailable so the job retries rather than acting on it.
    private static String requiredText(JsonNode node, String field) {
        String value = node == null ? "" : node.path(field).asText("");
        if (value.isBlank()) {
            throw new JiraUnavailableException(0);
        }
        return value;
    }

    private RestClient http(JiraAccount account) {
        String cloudId = account.cloudId() == null ? "" : account.cloudId().toLowerCase(Locale.ROOT);
        if (!CLOUD_ID.matcher(cloudId).matches()
                || account.apiToken() == null
                || account.apiToken().isBlank()) {
            throw new JiraUnavailableException(0);
        }
        return builder.clone()
                .baseUrl(gateway + cloudId)
                .defaultHeaders(headers -> headers.setBearerAuth(account.apiToken()))
                .defaultHeader("Accept", MediaType.APPLICATION_JSON_VALUE)
                .build();
    }

    private static <T> T call(Supplier<T> request) {
        try {
            return request.get();
        } catch (RestClientResponseException e) {
            int status = e.getStatusCode().value();
            if (status == 429 || status >= 500) {
                throw new JiraUnavailableException(status);
            }
            throw new JiraRejectedException(status);
        } catch (RestClientException e) {
            // No answer: connection refused, timeout, unreadable body.
            throw new JiraUnavailableException(0);
        } catch (IllegalArgumentException e) {
            // A malformed credential or response header leaves no usable answer.
            throw new JiraUnavailableException(0);
        }
    }

    // Text runs, the links as ADF link marks (AC-016.1).
    private static Map<String, Object> linkedAdf(List<List<CommentRun>> paragraphs) {
        List<Map<String, Object>> content = paragraphs.stream()
                .map(runs -> Map.<String, Object>of(
                        "type",
                        "paragraph",
                        "content",
                        runs.stream().map(JiraClient::textNode).toList()))
                .toList();
        return Map.of("type", "doc", "version", 1, "content", content);
    }

    private static Map<String, Object> textNode(CommentRun run) {
        if (run.href() == null) {
            return Map.of("type", "text", "text", run.text());
        }
        return Map.of(
                "type",
                "text",
                "text",
                run.text(),
                "marks",
                List.of(Map.of("type", "link", "attrs", Map.of("href", run.href()))));
    }

    private static Map<String, Object> adf(List<String> paragraphs) {
        List<Map<String, Object>> content = paragraphs.stream()
                .map(text -> Map.<String, Object>of(
                        "type", "paragraph", "content", List.of(Map.of("type", "text", "text", text))))
                .toList();
        return Map.of("type", "doc", "version", 1, "content", content);
    }
}
