package vn.tsolve.identity.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;
import vn.tsolve.identity.dto.ActiveJiraProject;
import vn.tsolve.identity.dto.DepartmentRefResponse;
import vn.tsolve.identity.dto.JiraDirectoryCredential;
import vn.tsolve.identity.dto.JiraMappingOptionsResponse.Option;
import vn.tsolve.identity.dto.JiraMappingResponse;
import vn.tsolve.identity.dto.JiraMappingResponse.GroupMapping;
import vn.tsolve.identity.dto.JiraMappingResponse.ProjectRole;
import vn.tsolve.identity.dto.JiraMappingResponse.ProjectRoleMapping;
import vn.tsolve.identity.exception.JiraDirectoryUnavailableException;
import vn.tsolve.identity.service.JiraDirectoryCredentials;

class JiraDirectoryReaderImplTest {
    private static final String CLOUD_ID = "0a2a11bc-5171-4641-9701-33035b4e3115";
    private static final String BASE = "https://api.atlassian.com/ex/jira/" + CLOUD_ID + "/rest/api/3";
    private static final String PROJECTS = "/project/search?action=browse&orderBy=key&startAt=";
    private static final String GROUPS = "/group/bulk?startAt=";
    private static final String PAGE_SIZE = "&maxResults=50";
    private static final String EMPTY_PAGE = """
            {"isLast":true,"values":[]}
            """;

    private final JiraDirectoryCredentials credentials = mock(JiraDirectoryCredentials.class);
    private final HttpClient http = mock(HttpClient.class);
    private final AtomicLong nanoTime = new AtomicLong();
    private final JiraDirectoryReaderImpl reader =
            new JiraDirectoryReaderImpl(credentials, new ObjectMapper(), http, nanoTime::get);
    private final List<String> paths = new ArrayList<>();

    @Test
    void paginatesAndFiltersBoundSiteOptions_AC_012_2() {
        bindCredential();
        stub(Map.of(
                PROJECTS + "0" + PAGE_SIZE,
                """
                        {"isLast":false,"values":[{"id":"10000"}]}
                        """,
                PROJECTS + "1" + PAGE_SIZE,
                """
                        {"isLast":true,"values":[{"id":"10001"}]}
                        """,
                "/project/10000/role",
                """
                        {"Zulu":"https://site.example.test/rest/api/3/project/10000/role/10002",
                         "alpha":"https://site.example.test/rest/api/3/project/10000/role/10004",
                         "atlassian-addons-project-access":"https://site.example.test/rest/api/3/project/10000/role/10001"}
                        """,
                "/project/10001/role",
                """
                        {"alpha":"https://site.example.test/rest/api/3/project/10001/role/10003",
                         "Zulu":"https://site.example.test/rest/api/3/project/10001/role/10002"}
                        """,
                GROUPS + "0" + PAGE_SIZE,
                """
                        {"isLast":false,"values":[{"groupId":"g2","name":"Zulu"}]}
                        """,
                GROUPS + "1" + PAGE_SIZE,
                """
                        {"isLast":true,"values":[{"groupId":"g1","name":"alpha"}]}
                        """,
                "/projectCategory",
                """
                        [{"id":"32","name":"Zulu"},{"id":"31","name":"alpha"}]
                        """));

        var options = reader.readOptions();
        assertThat(options.projectRoles())
                .containsExactlyInAnyOrder(
                        new Option("10004", "alpha"), new Option("10003", "alpha"), new Option("10002", "Zulu"));
        assertThat(options.projectRoles()).extracting(Option::name).containsExactly("alpha", "alpha", "Zulu");
        assertThat(options.groups()).containsExactly(new Option("g1", "alpha"), new Option("g2", "Zulu"));
        assertThat(options.categories()).containsExactly(new Option("31", "alpha"), new Option("32", "Zulu"));
        assertThat(paths)
                .containsExactlyInAnyOrder(
                        PROJECTS + "0" + PAGE_SIZE,
                        PROJECTS + "1" + PAGE_SIZE,
                        "/project/10000/role",
                        "/project/10001/role",
                        GROUPS + "0" + PAGE_SIZE,
                        GROUPS + "1" + PAGE_SIZE,
                        "/projectCategory");
    }

    @Test
    void ordersRolesAndOnlyKeysUniqueTeamManagedRoles_AC_012_2_AC_012_11_BUG_665() throws Exception {
        bindCredential();
        stub(Map.of(
                PROJECTS + "0" + PAGE_SIZE,
                """
                        {"isLast":true,"values":[
                          {"id":"1","key":"IT","simplified":true},
                          {"id":"2","key":"HR","simplified":true},
                          {"id":"3","key":"OPS","simplified":false},
                          {"id":"4","simplified":true},
                          {"id":"5","key":"DEV"}]}
                        """,
                "/project/1/role",
                """
                        {"Administrator":"/project/1/role/10","Viewer":"/project/1/role/20"}
                        """,
                "/project/2/role",
                """
                        {"Administrator":"/project/2/role/11","Viewer":"/project/2/role/20"}
                        """,
                "/project/3/role",
                """
                        {"Administrator":"/project/3/role/12"}
                        """,
                "/project/4/role",
                """
                        {"member":"/project/4/role/13"}
                        """,
                "/project/5/role",
                """
                        {"Developer":"/project/5/role/14"}
                        """,
                GROUPS + "0" + PAGE_SIZE,
                EMPTY_PAGE,
                "/projectCategory",
                "[]"));

        var mapper = new ObjectMapper();
        var roles = mapper.valueToTree(reader.readOptions().projectRoles());
        assertThat(roles).isEqualTo(mapper.readTree("""
                        [{"id":"12","name":"Administrator"},
                         {"id":"11","name":"Administrator","projectKey":"HR"},
                         {"id":"10","name":"Administrator","projectKey":"IT"},
                         {"id":"14","name":"Developer"},
                         {"id":"13","name":"member"},
                         {"id":"20","name":"Viewer"}]
                        """));
    }

    @Test
    void returnsEmptyRoleListWithoutBrowsableProjects_AC_012_2() {
        bindCredential();
        stub(Map.of(
                PROJECTS + "0" + PAGE_SIZE,
                EMPTY_PAGE,
                GROUPS + "0" + PAGE_SIZE,
                EMPTY_PAGE,
                "/projectCategory",
                "[]"));

        assertThat(reader.readOptions().projectRoles()).isEmpty();
        assertThat(paths)
                .containsExactlyInAnyOrder(PROJECTS + "0" + PAGE_SIZE, GROUPS + "0" + PAGE_SIZE, "/projectCategory");
    }

    @Test
    void returnsUnavailableForMissingTokenErrorOrDeadline_AC_012_3() {
        when(credentials.current()).thenReturn(Optional.empty());
        assertUnavailable();
        verifyNoInteractions(http);

        bindCredential();
        var denied = response(403, "private response body");
        when(http.sendAsync(any(HttpRequest.class), anyStringBodyHandler())).thenReturn(denied);
        assertUnavailable();

        when(http.sendAsync(any(HttpRequest.class), anyStringBodyHandler())).thenAnswer(invocation -> {
            HttpRequest request = invocation.getArgument(0);
            assertThat(request.timeout()).contains(Duration.ofSeconds(paths.isEmpty() ? 10 : 4));
            paths.add(request.uri().toString());
            nanoTime.addAndGet(Duration.ofSeconds(6).toNanos());
            return response(200, EMPTY_PAGE);
        });
        assertUnavailable();
        assertThat(paths).hasSize(2);
    }

    @Test
    void credentialToStringRedactsSecrets() {
        var credential = new JiraDirectoryCredential(CLOUD_ID, "secret-token");
        assertThat(credential.toString()).isEqualTo("JiraDirectoryCredential");
    }

    static Stream<Arguments> invalidCredentials() {
        return Stream.of(
                Arguments.of(null, "token"),
                Arguments.of("not-a-cloud-id", "token"),
                Arguments.of(CLOUD_ID, null),
                Arguments.of(CLOUD_ID, "   "));
    }

    @ParameterizedTest
    @MethodSource("invalidCredentials")
    void rejectsMalformedBoundCredentialsWithoutHttp(String cloudId, String token) {
        when(credentials.current()).thenReturn(Optional.of(new JiraDirectoryCredential(cloudId, token)));

        assertUnavailable();
        verifyNoInteractions(http);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "nonObjectRoleLinks",
                "nonBooleanIsLast",
                "emptyNonLastPage",
                "nonArrayCategories",
                "blankRequiredField",
                "nonNumericProjectId",
                "informationalStatus",
                "emptyBody",
                "nullJsonBody",
                "malformedJson"
            })
    void rejectsMalformedDirectoryResponses(String scenario) {
        bindCredential();
        switch (scenario) {
            case "nonObjectRoleLinks" ->
                stub(Map.of(
                        PROJECTS + "0" + PAGE_SIZE,
                        "{\"isLast\":true,\"values\":[{\"id\":\"10000\"}]}",
                        "/project/10000/role",
                        "[]"));
            case "nonBooleanIsLast" -> stub(Map.of(PROJECTS + "0" + PAGE_SIZE, "{\"isLast\":\"no\",\"values\":[]}"));
            case "emptyNonLastPage" -> stub(Map.of(PROJECTS + "0" + PAGE_SIZE, "{\"isLast\":false,\"values\":[]}"));
            case "nonArrayCategories" ->
                stub(Map.of(
                        PROJECTS + "0" + PAGE_SIZE,
                        EMPTY_PAGE,
                        GROUPS + "0" + PAGE_SIZE,
                        EMPTY_PAGE,
                        "/projectCategory",
                        "{}"));
            case "blankRequiredField" ->
                stub(Map.of(
                        PROJECTS + "0" + PAGE_SIZE,
                        EMPTY_PAGE,
                        GROUPS + "0" + PAGE_SIZE,
                        EMPTY_PAGE,
                        "/projectCategory",
                        "[{\"id\":\"\",\"name\":\"Alpha\"}]"));
            case "nonNumericProjectId" ->
                stub(Map.of(PROJECTS + "0" + PAGE_SIZE, "{\"isLast\":true,\"values\":[{\"id\":\"abc\"}]}"));
            case "informationalStatus" -> answer(199, "{}");
            case "emptyBody" -> answer(200, "");
            case "nullJsonBody" -> answer(200, "null");
            case "malformedJson" -> answer(200, "{bad");
            default -> throw new AssertionError(scenario);
        }

        assertUnavailable();
    }

    @Test
    @SuppressWarnings("unchecked")
    void cancelsInFlightExchangeOnTimeout() throws Exception {
        bindCredential();
        CompletableFuture<HttpResponse<String>> timedOut = mock(CompletableFuture.class);
        when(timedOut.get(anyLong(), eq(TimeUnit.NANOSECONDS))).thenThrow(new TimeoutException("slow"));
        when(timedOut.isDone()).thenReturn(false);
        when(http.sendAsync(any(HttpRequest.class), anyStringBodyHandler())).thenReturn(timedOut);

        assertUnavailable();
        verify(timedOut).cancel(true);
    }

    @Test
    @SuppressWarnings("unchecked")
    void preservesInterruptFlagAndStopsRetryingWhenInterrupted() throws Exception {
        bindCredential();
        CompletableFuture<HttpResponse<String>> interrupted = mock(CompletableFuture.class);
        when(interrupted.get(anyLong(), eq(TimeUnit.NANOSECONDS))).thenThrow(new InterruptedException("stop"));
        when(interrupted.isDone()).thenReturn(true);
        when(http.sendAsync(any(HttpRequest.class), anyStringBodyHandler())).thenReturn(interrupted);

        try {
            assertThatThrownBy(() -> reader.openSnapshotRead()
                            .read(new JiraMappingResponse(List.of(), List.of(), List.of()), List.of()))
                    .isInstanceOf(JiraDirectoryUnavailableException.class);
            assertThat(Thread.currentThread().isInterrupted()).isTrue();
            verify(http, times(1)).sendAsync(any(HttpRequest.class), anyStringBodyHandler());
        } finally {
            Thread.interrupted();
        }
    }

    @Test
    void stopsRetryingWhenBudgetExpiresOnFirstFailure() {
        bindCredential();
        when(http.sendAsync(any(HttpRequest.class), anyStringBodyHandler())).thenAnswer(invocation -> {
            nanoTime.addAndGet(Duration.ofSeconds(11).toNanos());
            return response(503, "");
        });

        assertThatThrownBy(() -> reader.openSnapshotRead()
                        .read(new JiraMappingResponse(List.of(), List.of(), List.of()), List.of()))
                .isInstanceOf(JiraDirectoryUnavailableException.class);
        verify(http, times(1)).sendAsync(any(HttpRequest.class), anyStringBodyHandler());
    }

    @Test
    void expandsGroupNameActorsAndHandlesNullOrMissingEmailFields() {
        bindCredential();
        var project = new ActiveJiraProject(UUID.randomUUID(), "100", "SUP", "Support");
        var mapping = new JiraMappingResponse(
                List.of(new ProjectRoleMapping("200", "Managers", ProjectRole.PROJECT_MANAGER)), List.of(), List.of());
        stub(Map.of(
                "/users/search?startAt=0&maxResults=50",
                "[{\"accountId\":\"u1\",\"accountType\":\"atlassian\",\"active\":true,\"displayName\":\"Ada\"},"
                        + "{\"accountId\":\"u2\",\"accountType\":\"atlassian\",\"active\":true,\"displayName\":\"Ben\"}]",
                "/users/search?startAt=2&maxResults=50",
                "[]",
                "/user/email/bulk?accountId=u1&accountId=u2",
                "[{\"accountId\":\"u1\",\"email\":null},{\"accountId\":\"u2\"}]",
                "/project/100/role",
                "{\"Managers\":\"https://site.example.test/rest/api/3/project/100/role/200\"}",
                "/project/100/role/200",
                "{\"actors\":[{\"type\":\"atlassian-group-role-actor\",\"actorGroup\":{\"groupId\":\"\",\"name\":\"team name\"}}]}",
                "/user/groups?accountId=u1",
                "[{\"groupId\":\"g-team\",\"name\":\"team name\"}]",
                "/user/groups?accountId=u2",
                "[]"));

        var snapshot = reader.openSnapshotRead().read(mapping, List.of(project));

        assertThat(snapshot.users())
                .extracting(JiraDirectoryReaderImpl.DirectoryUser::email)
                .containsExactly("", "");
        assertThat(snapshot.projectRoleMembers().get(project.projectId()).get("200"))
                .containsExactly("u1");
    }

    @ParameterizedTest
    @ValueSource(strings = {"nonBooleanActive", "nonTextualDisplayName", "nonTextualEmail", "unknownActorType"})
    void rejectsInvalidSnapshotUserEmailAndActorShapes(String scenario) {
        bindCredential();
        var project = new ActiveJiraProject(UUID.randomUUID(), "100", "SUP", "Support");
        var mapping = new JiraMappingResponse(
                List.of(new ProjectRoleMapping("200", "Managers", ProjectRole.PROJECT_MANAGER)), List.of(), List.of());
        switch (scenario) {
            case "nonBooleanActive" ->
                stub(
                        Map.of(
                                "/users/search?startAt=0&maxResults=50",
                                "[{\"accountId\":\"u1\",\"accountType\":\"atlassian\",\"active\":\"yes\",\"displayName\":\"Ada\"}]"));
            case "nonTextualDisplayName" ->
                stub(Map.of(
                        "/users/search?startAt=0&maxResults=50",
                        "[{\"accountId\":\"u1\",\"accountType\":\"atlassian\",\"active\":true,\"displayName\":123}]"));
            case "nonTextualEmail" ->
                stub(Map.of(
                        "/users/search?startAt=0&maxResults=50",
                        "[{\"accountId\":\"u1\",\"accountType\":\"atlassian\",\"active\":true,\"displayName\":\"Ada\"}]",
                        "/users/search?startAt=1&maxResults=50",
                        "[]",
                        "/user/email/bulk?accountId=u1",
                        "[{\"accountId\":\"u1\",\"email\":42}]"));
            case "unknownActorType" ->
                stub(Map.of(
                        "/users/search?startAt=0&maxResults=50",
                        "[]",
                        "/project/100/role",
                        "{\"Managers\":\"https://site.example.test/rest/api/3/project/100/role/200\"}",
                        "/project/100/role/200",
                        "{\"actors\":[{\"type\":\"atlassian-unknown-actor\"}]}"));
            default -> throw new AssertionError(scenario);
        }

        assertThatThrownBy(() -> reader.openSnapshotRead().read(mapping, List.of(project)))
                .isInstanceOf(JiraDirectoryUnavailableException.class);
    }

    @Test
    void readsOnlyRolesPresentInEachProjectAndSkipsForeignRoleIds_BUG_663() {
        bindCredential();
        var projectOne = new ActiveJiraProject(UUID.randomUUID(), "100", "ONE", "Project One");
        var projectTwo = new ActiveJiraProject(UUID.randomUUID(), "200", "TWO", "Project Two");
        var mapping = new JiraMappingResponse(
                List.of(
                        new ProjectRoleMapping("10010", "Administrator", ProjectRole.PROJECT_MANAGER),
                        new ProjectRoleMapping("10020", "Administrator", ProjectRole.PROJECT_MANAGER)),
                List.of(),
                List.of());
        stub(Map.of(
                "/users/search?startAt=0&maxResults=50",
                "[]",
                "/project/100/role",
                "{\"Administrator\":\"https://site.example.test/rest/api/3/project/100/role/10010\"}",
                "/project/100/role/10010",
                "{\"actors\":[{\"type\":\"atlassian-user-role-actor\",\"actorUser\":{\"accountId\":\"u1\"}}]}",
                "/project/200/role",
                "{\"Administrator\":\"https://site.example.test/rest/api/3/project/200/role/10020\"}",
                "/project/200/role/10020",
                "{\"actors\":[{\"type\":\"atlassian-user-role-actor\",\"actorUser\":{\"accountId\":\"u2\"}}]}"));

        var snapshot = reader.openSnapshotRead().read(mapping, List.of(projectOne, projectTwo));

        assertThat(snapshot.projectRoleMembers()).hasSize(2);
        assertThat(snapshot.projectRoleMembers().get(projectOne.projectId()))
                .isEqualTo(Map.of("10010", Set.of("u1"), "10020", Set.of()));
        assertThat(snapshot.projectRoleMembers().get(projectTwo.projectId()))
                .isEqualTo(Map.of("10010", Set.of(), "10020", Set.of("u2")));
        assertThat(paths)
                .doesNotContain("/project/100/role/10020", "/project/200/role/10010")
                .containsExactlyInAnyOrder(
                        "/users/search?startAt=0&maxResults=50",
                        "/project/100/role",
                        "/project/100/role/10010",
                        "/project/200/role",
                        "/project/200/role/10020");
    }

    @Test
    void failsWithStatus404WhenProjectRoleListReturnsNotFound_BUG_663() {
        bindCredential();
        var projectOne = new ActiveJiraProject(UUID.randomUUID(), "100", "ONE", "Project One");
        var projectTwo = new ActiveJiraProject(UUID.randomUUID(), "200", "TWO", "Project Two");
        var mapping = new JiraMappingResponse(
                List.of(new ProjectRoleMapping("10010", "Administrator", ProjectRole.PROJECT_MANAGER)),
                List.of(),
                List.of());
        when(http.sendAsync(any(HttpRequest.class), anyStringBodyHandler())).thenAnswer(invocation -> {
            HttpRequest request = invocation.getArgument(0);
            String path = request.uri().toString().substring(BASE.length());
            paths.add(path);
            return switch (path) {
                case "/users/search?startAt=0&maxResults=50" -> response(200, "[]");
                case "/project/100/role" ->
                    response(200, "{\"Administrator\":\"https://site.test/rest/api/3/project/100/role/10010\"}");
                case "/project/100/role/10010" -> response(200, "{\"actors\":[]}");
                case "/project/200/role" -> response(404, "");
                default -> throw new AssertionError(path);
            };
        });

        assertThatThrownBy(() -> reader.openSnapshotRead().read(mapping, List.of(projectOne, projectTwo)))
                .isInstanceOfSatisfying(
                        JiraDirectoryUnavailableException.class,
                        failure -> assertThat(failure.jiraStatusCode()).isEqualTo(404));
    }

    @Test
    void makesNoProjectRoleCallsWhenNoProjectRoleIsMapped_BUG_663() {
        bindCredential();
        var project = new ActiveJiraProject(UUID.randomUUID(), "100", "SUP", "Support");
        var mapping = new JiraMappingResponse(List.of(), List.of(), List.of());
        stub(Map.of("/users/search?startAt=0&maxResults=50", "[]"));

        var snapshot = reader.openSnapshotRead().read(mapping, List.of(project));

        assertThat(snapshot.projectRoleMembers()).isEqualTo(Map.of(project.projectId(), Map.of()));
        assertThat(paths).containsExactly("/users/search?startAt=0&maxResults=50");
    }

    @Test
    void readsMappedGroupMembersViaUserGroupsAndSkipsInactiveAndAppUsers_BUG_664() {
        bindCredential();
        var support = new DepartmentRefResponse(UUID.randomUUID(), "Support");
        var missing = new DepartmentRefResponse(UUID.randomUUID(), "Missing");
        var mapping = new JiraMappingResponse(
                List.of(),
                List.of(
                        new GroupMapping("g-support", "Support", support),
                        new GroupMapping("g-missing", "Missing", missing)),
                List.of());
        stub(Map.of(
                "/users/search?startAt=0&maxResults=50",
                """
                        [{"accountId":"a:1","accountType":"atlassian","active":true,"displayName":"Ada"},
                         {"accountId":"u2","accountType":"atlassian","active":true,"displayName":"Ben"},
                         {"accountId":"inactive","accountType":"atlassian","active":false,"displayName":"Retired"},
                         {"accountId":"bot","accountType":"app","active":true,"displayName":"Bot"}]
                        """,
                "/users/search?startAt=4&maxResults=50",
                "[]",
                "/user/email/bulk?accountId=a%3A1&accountId=u2&accountId=inactive&accountId=bot",
                "[]",
                "/user/groups?accountId=a%3A1",
                """
                        [{"groupId":"g-support","name":"Support","self":"https://site.test/rest/api/3/group"}]
                        """,
                "/user/groups?accountId=u2",
                "[]"));

        var snapshot = reader.openSnapshotRead().read(mapping, List.of());

        assertThat(snapshot.groupMembers()).isEqualTo(Map.of("g-support", Set.of("a:1"), "g-missing", Set.of()));
        assertThat(paths)
                .doesNotHaveDuplicates()
                .contains("/user/groups?accountId=a%3A1", "/user/groups?accountId=u2")
                .noneMatch(path -> path.contains("/group/member"))
                .noneMatch(path -> path.equals("/user/groups?accountId=inactive"))
                .noneMatch(path -> path.equals("/user/groups?accountId=bot"));
    }

    @Test
    void makesNoUserGroupsCallWhenNoGroupIsMappedOrRoleActor_BUG_664() {
        bindCredential();
        var project = new ActiveJiraProject(UUID.randomUUID(), "100", "SUP", "Support");
        var mapping = new JiraMappingResponse(
                List.of(new ProjectRoleMapping("200", "Managers", ProjectRole.PROJECT_MANAGER)), List.of(), List.of());
        stub(Map.of(
                "/users/search?startAt=0&maxResults=50",
                "[{\"accountId\":\"u1\",\"accountType\":\"atlassian\",\"active\":true,\"displayName\":\"Ada\"}]",
                "/users/search?startAt=1&maxResults=50",
                "[]",
                "/user/email/bulk?accountId=u1",
                "[]",
                "/project/100/role",
                "{\"Managers\":\"https://site.example.test/rest/api/3/project/100/role/200\"}",
                "/project/100/role/200",
                "{\"actors\":[{\"type\":\"atlassian-user-role-actor\",\"actorUser\":{\"accountId\":\"u1\"}}]}"));

        var snapshot = reader.openSnapshotRead().read(mapping, List.of(project));

        assertThat(snapshot.groupMembers()).isEmpty();
        assertThat(snapshot.projectRoleMembers().get(project.projectId())).isEqualTo(Map.of("200", Set.of("u1")));
        assertThat(paths).noneMatch(path -> path.startsWith("/user/groups"));
    }

    @Test
    void failsWithStatus401WhenUserGroupsReturnsUnauthorized_BUG_664() {
        bindCredential();
        var support = new DepartmentRefResponse(UUID.randomUUID(), "Support");
        var mapping = new JiraMappingResponse(
                List.of(), List.of(new GroupMapping("g-support", "Support", support)), List.of());
        String userJson =
                "[{\"accountId\":\"u1\",\"accountType\":\"atlassian\",\"active\":true,\"displayName\":\"Ada\"}]";
        when(http.sendAsync(any(HttpRequest.class), anyStringBodyHandler())).thenAnswer(invocation -> {
            HttpRequest request = invocation.getArgument(0);
            String path = request.uri().toString().substring(BASE.length());
            paths.add(path);
            return switch (path) {
                case "/users/search?startAt=0&maxResults=50" -> response(200, userJson);
                case "/users/search?startAt=1&maxResults=50", "/user/email/bulk?accountId=u1" -> response(200, "[]");
                case "/user/groups?accountId=u1" -> response(401, "");
                default -> throw new AssertionError(path);
            };
        });

        assertThatThrownBy(() -> reader.openSnapshotRead().read(mapping, List.of()))
                .isInstanceOfSatisfying(
                        JiraDirectoryUnavailableException.class,
                        failure -> assertThat(failure.jiraStatusCode()).isEqualTo(401));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "{}",
                "[null]",
                "[{}]",
                "[{\"name\":\"Support\"}]",
                "[{\"groupId\":null,\"name\":\"Support\"}]",
                "[{\"groupId\":\"g1\"}]",
                "[{\"groupId\":\"\",\"name\":\"  \"}]"
            })
    void rejectsMalformedUserGroupsResponses_BUG_664(String body) {
        bindCredential();
        var support = new DepartmentRefResponse(UUID.randomUUID(), "Support");
        var mapping = new JiraMappingResponse(
                List.of(), List.of(new GroupMapping("g-support", "Support", support)), List.of());
        stub(Map.of(
                "/users/search?startAt=0&maxResults=50",
                "[{\"accountId\":\"u1\",\"accountType\":\"atlassian\",\"active\":true,\"displayName\":\"Ada\"}]",
                "/users/search?startAt=1&maxResults=50",
                "[]",
                "/user/email/bulk?accountId=u1",
                "[]",
                "/user/groups?accountId=u1",
                body));

        assertThatThrownBy(() -> reader.openSnapshotRead().read(mapping, List.of()))
                .isInstanceOf(JiraDirectoryUnavailableException.class);
    }

    private void bindCredential() {
        when(credentials.current()).thenReturn(Optional.of(new JiraDirectoryCredential(CLOUD_ID, "bound-app-token")));
    }

    private void stub(Map<String, String> bodies) {
        when(http.sendAsync(any(HttpRequest.class), anyStringBodyHandler())).thenAnswer(invocation -> {
            HttpRequest request = invocation.getArgument(0);
            assertThat(request.uri().toString()).startsWith(BASE);
            assertThat(request.method()).isEqualTo("GET");
            assertThat(request.headers().firstValue("Authorization")).contains("Bearer bound-app-token");
            String path = request.uri().toString().substring(BASE.length());
            paths.add(path);
            assertThat(bodies).containsKey(path);
            return response(200, bodies.get(path));
        });
    }

    private void assertUnavailable() {
        assertThatThrownBy(reader::readOptions)
                .isInstanceOfSatisfying(JiraDirectoryUnavailableException.class, failure -> {
                    assertThat(failure.getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
                    assertThat(failure.getCode()).isEqualTo("MSG06");
                });
    }

    private static HttpResponse.BodyHandler<String> anyStringBodyHandler() {
        return any();
    }

    private void answer(int status, String body) {
        CompletableFuture<HttpResponse<String>> reply = response(status, body);
        when(http.sendAsync(any(HttpRequest.class), anyStringBodyHandler())).thenReturn(reply);
    }

    @SuppressWarnings("unchecked")
    private static CompletableFuture<HttpResponse<String>> response(int status, String body) {
        HttpResponse<String> response = mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(status);
        when(response.body()).thenReturn(body);
        return CompletableFuture.completedFuture(response);
    }
}
