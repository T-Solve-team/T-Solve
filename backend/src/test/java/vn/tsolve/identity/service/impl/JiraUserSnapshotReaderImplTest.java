package vn.tsolve.identity.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import vn.tsolve.identity.dto.ActiveJiraProject;
import vn.tsolve.identity.dto.DepartmentRefResponse;
import vn.tsolve.identity.dto.JiraDirectoryCredential;
import vn.tsolve.identity.dto.JiraMappingResponse;
import vn.tsolve.identity.dto.JiraMappingResponse.GroupMapping;
import vn.tsolve.identity.dto.JiraMappingResponse.ProjectRole;
import vn.tsolve.identity.dto.JiraMappingResponse.ProjectRoleMapping;
import vn.tsolve.identity.dto.JiraUserSnapshot.SkipReason;
import vn.tsolve.identity.dto.JiraUserSnapshot.SkippedUser;
import vn.tsolve.identity.dto.JiraUserSnapshot.User;
import vn.tsolve.identity.exception.JiraDirectoryUnavailableException;
import vn.tsolve.identity.service.ActiveJiraProjects;
import vn.tsolve.identity.service.CompanyDomainFallback;
import vn.tsolve.identity.service.JiraDirectoryCredentials;
import vn.tsolve.identity.service.JiraMappingService;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.identity.signin.port.WorkspaceLookup;
import vn.tsolve.identity.signin.port.WorkspaceRef;

class JiraUserSnapshotReaderImplTest {
    private static final UUID WORKSPACE = UUID.randomUUID();
    private static final String CLOUD = "0a2a11bc-5171-4641-9701-33035b4e3115";
    private static final String OTHER_CLOUD = "0a2a11bc-5171-4641-9701-33035b4e3116";
    private static final String BASE = "https://api.atlassian.com/ex/jira/";
    private static final String USERS = "/users/search?startAt=";
    private static final String SIZE = "&maxResults=50";
    private static final String EMAILS = "/user/email/bulk?accountId=";
    private static final String GROUP = "/group/member?groupId=";

    private final TenantScope scope = mock(TenantScope.class);
    private final WorkspaceLookup workspaces = mock(WorkspaceLookup.class);
    private final JiraMappingService mappings = mock(JiraMappingService.class);
    private final ActiveJiraProjects projects = mock(ActiveJiraProjects.class);
    private final JiraDirectoryCredentials auth = mock(JiraDirectoryCredentials.class);
    private final HttpClient http = mock(HttpClient.class);
    private final AtomicLong clock = new AtomicLong();
    private final JiraUserSnapshotReaderImpl reader = new JiraUserSnapshotReaderImpl(
            scope,
            workspaces,
            Optional.empty(),
            mappings,
            projects,
            new JiraDirectoryReaderImpl(auth, new ObjectMapper(), http, clock::get));

    @BeforeEach
    void bindWorkspace() {
        when(scope.currentWorkspaceId()).thenReturn(WORKSPACE);
        when(workspaces.findById(WORKSPACE)).thenReturn(Optional.of(workspace(WORKSPACE, "company.test")));
        when(mappings.getEffectiveMapping()).thenReturn(new JiraMappingResponse(List.of(), List.of(), List.of()));
        when(auth.current()).thenReturn(Optional.of(new JiraDirectoryCredential(CLOUD, "app-one")));
    }

    @Test
    void readsAllPagesAndExpandsGroupActorsForActiveProjects_AC_013_3() {
        var project = new ActiveJiraProject(UUID.randomUUID(), "70001", "ALPHA", "Support");
        var mapping = new JiraMappingResponse(
                List.of(
                        new ProjectRoleMapping("80001", "Managers", ProjectRole.PROJECT_MANAGER),
                        new ProjectRoleMapping("80002", "Resolvers", ProjectRole.RESOLVER)),
                List.of(new GroupMapping(
                        "department+group", "Support", new DepartmentRefResponse(UUID.randomUUID(), "Support"))),
                List.of());
        when(mappings.getEffectiveMapping()).thenReturn(mapping);
        when(projects.listActiveProjects()).thenReturn(List.of(project));
        var paths = stub(
                CLOUD,
                "app-one",
                Map.of(
                        USERS + "0" + SIZE,
                        """
                        [{"accountId":"a:1","displayName":"Ada","accountType":"atlassian","active":true,"emailAddress":""}]
                        """,
                        USERS + "1" + SIZE,
                        """
                        [{"accountId":"b","displayName":"Ben","accountType":"atlassian","active":true}]
                        """,
                        USERS + "2" + SIZE,
                        "[]",
                        EMAILS + "a%3A1&accountId=b",
                        """
                        [{"accountId":"a:1","email":"ada@company.test"},{"accountId":"b","email":"ben@company.test"}]
                        """,
                        GROUP + "department%2Bgroup&includeInactiveUsers=true&startAt=0" + SIZE,
                        """
                        {"isLast":false,"values":[{"accountId":"a:1"}]}
                        """,
                        GROUP + "department%2Bgroup&includeInactiveUsers=true&startAt=1" + SIZE,
                        """
                        {"isLast":true,"values":[{"accountId":"b"}]}
                        """,
                        "/project/70001/role",
                        """
                        {"Managers":"https://site.example.test/rest/api/3/project/70001/role/80001",
                         "Resolvers":"https://site.example.test/rest/api/3/project/70001/role/80002"}
                        """,
                        "/project/70001/role/80001",
                        """
                        {"actors":[{"type":"atlassian-user-role-actor","actorUser":{"accountId":"a:1"}},
                        {"type":"atlassian-group-role-actor","actorGroup":{"groupId":"department+group"}}]}
                        """,
                        "/project/70001/role/80002",
                        """
                        {"actors":[{"type":"atlassian-group-role-actor","actorGroup":{"groupId":"resolvers"}}]}
                        """,
                        GROUP + "resolvers&includeInactiveUsers=true&startAt=0" + SIZE,
                        """
                        {"isLast":true,"values":[{"accountId":"b"}]}
                        """));

        var snapshot = reader.readSnapshot();

        assertThat(snapshot.mapping()).isEqualTo(mapping);
        assertThat(snapshot.projects()).containsExactly(project);
        assertThat(snapshot.users())
                .containsExactly(new User("a:1", "Ada", "ada@company.test"), new User("b", "Ben", "ben@company.test"));
        assertThat(snapshot.groupMembers()).containsExactlyEntriesOf(Map.of("department+group", Set.of("a:1", "b")));
        assertThat(snapshot.projectRoleMembers())
                .containsExactlyEntriesOf(
                        Map.of(project.projectId(), Map.of("80001", Set.of("a:1", "b"), "80002", Set.of("b"))));
        assertThat(paths).doesNotHaveDuplicates().hasSize(10);
    }

    @Test
    void readsProjectRolesByKeyWhenNoJiraProjectIdIsStored_AC_013_3() {
        var project = new ActiveJiraProject(UUID.randomUUID(), null, "ALPHA", "Support");
        when(projects.listActiveProjects()).thenReturn(List.of(project));
        when(mappings.getEffectiveMapping())
                .thenReturn(new JiraMappingResponse(
                        List.of(new ProjectRoleMapping("80001", "Managers", ProjectRole.PROJECT_MANAGER)),
                        List.of(),
                        List.of()));
        stub(
                CLOUD,
                "app-one",
                Map.of(USERS + "0" + SIZE, "[]", "/project/ALPHA/role", """
                        {"Managers":"https://site.example.test/rest/api/3/project/ALPHA/role/80001"}
                        """, "/project/ALPHA/role/80001", """
                        {"actors":[{"type":"atlassian-user-role-actor","actorUser":{"accountId":"a:1"}}]}
                        """));

        assertThat(reader.readSnapshot().projectRoleMembers())
                .containsExactlyEntriesOf(Map.of(project.projectId(), Map.of("80001", Set.of("a:1"))));
    }

    @Test
    void listsFourSkipReasonsAndMatchesDomainIgnoringCase_AC_013_4() {
        stub(
                CLOUD,
                "app-one",
                Map.of(
                        USERS + "0" + SIZE,
                        """
                        [{"accountId":"app","displayName":"App","accountType":"app","active":false},
                         {"accountId":"retired","displayName":"Retired","accountType":"atlassian","active":false},
                         {"accountId":"hidden","displayName":"Hidden","accountType":"atlassian","active":true},
                         {"accountId":"missing","displayName":"Missing","accountType":"atlassian","active":true},
                         {"accountId":"malformed","displayName":"Malformed","accountType":"atlassian","active":true},
                         {"accountId":"outside","displayName":"Outside","accountType":"atlassian","active":true},
                         {"accountId":"inside","displayName":"Inside","accountType":"atlassian","active":true}]
                        """,
                        USERS + "7" + SIZE,
                        "[]",
                        EMAILS
                                + "app&accountId=retired&accountId=hidden&accountId=missing&accountId=malformed&accountId=outside&accountId=inside",
                        """
                        [{"accountId":"hidden","email":""},
                         {"accountId":"malformed","email":"no-at-sign"},
                         {"accountId":"outside","email":"outside@sub.company.test"},
                         {"accountId":"inside","email":"inside@COMPANY.TEST"}]
                        """));

        var snapshot = reader.readSnapshot();

        assertThat(snapshot.users()).containsExactly(new User("inside", "Inside", "inside@COMPANY.TEST"));
        assertThat(snapshot.skippedUsers())
                .containsExactly(
                        new SkippedUser("App", SkipReason.NOT_A_PERSON),
                        new SkippedUser("Retired", SkipReason.INACTIVE),
                        new SkippedUser("Hidden", SkipReason.EMAIL_HIDDEN),
                        new SkippedUser("Missing", SkipReason.EMAIL_HIDDEN),
                        new SkippedUser("Malformed", SkipReason.OUTSIDE_DOMAIN),
                        new SkippedUser("Outside", SkipReason.OUTSIDE_DOMAIN));
    }

    @Test
    void batchesBulkEmailReadsAcrossUserPages_AC_013_3() {
        String users =
                IntStream.range(0, 50).mapToObj(id -> """
                        {"accountId":"u%d","displayName":"User %d","accountType":"atlassian","active":true}
                        """.formatted(id, id)).collect(Collectors.joining(",", "[", "]"));
        String firstBatch =
                IntStream.range(0, 50).mapToObj(id -> "accountId=u" + id).collect(Collectors.joining("&"));
        var paths = stub(
                CLOUD,
                "app-one",
                Map.of(
                        USERS + "0" + SIZE, users,
                        USERS + "50" + SIZE, """
                        [{"accountId":"last","displayName":"Last","accountType":"atlassian","active":true}]
                        """,
                        USERS + "51" + SIZE, "[]",
                        "/user/email/bulk?" + firstBatch, "[]",
                        EMAILS + "last", """
                        {"accountId":"last","email":"last@company.test"}
                        """));

        var snapshot = reader.readSnapshot();

        assertThat(snapshot.users()).containsExactly(new User("last", "Last", "last@company.test"));
        assertThat(snapshot.skippedUsers()).hasSize(50).allMatch(user -> user.reason() == SkipReason.EMAIL_HIDDEN);
        assertThat(paths)
                .containsExactly(
                        USERS + "0" + SIZE,
                        USERS + "50" + SIZE,
                        USERS + "51" + SIZE,
                        "/user/email/bulk?" + firstBatch,
                        EMAILS + "last");
    }

    @Test
    void failsWholeReadAfterRetryBudget_AC_013_18() {
        List<Duration> emailTimeouts = new ArrayList<>();
        when(http.sendAsync(any(HttpRequest.class), stringBody())).thenAnswer(invocation -> {
            HttpRequest request = invocation.getArgument(0);
            String query = request.uri().getRawQuery();
            if (query.startsWith("startAt=0")) {
                return response(200, """
                        [{"accountId":"a","displayName":"Ada","accountType":"atlassian","active":true}]
                        """);
            }
            if (query.startsWith("startAt=1")) {
                return response(200, "[]");
            }
            assertThat(query).isEqualTo("accountId=a");
            emailTimeouts.add(request.timeout().orElseThrow());
            advance(Duration.ofSeconds(3));
            return response(emailTimeouts.size() < 3 ? 503 : 401, "");
        });

        assertThatThrownBy(reader::readSnapshot)
                .isInstanceOfSatisfying(
                        JiraDirectoryUnavailableException.class,
                        failure -> assertThat(failure.jiraStatusCode()).isEqualTo(401));
        assertThat(emailTimeouts)
                .containsExactly(Duration.ofNanos(3_333_333_333L), Duration.ofMillis(3500), Duration.ofSeconds(4));
    }

    @Test
    void acceptsLateSuccessWithinOneReadDeadline_AC_013_18() {
        List<Duration> timeouts = new ArrayList<>();
        when(http.sendAsync(any(HttpRequest.class), stringBody())).thenAnswer(invocation -> {
            HttpRequest request = invocation.getArgument(0);
            var timeout = request.timeout().orElseThrow();
            timeouts.add(timeout);
            if (timeouts.size() <= 2) {
                advance(timeout);
                return CompletableFuture.failedFuture(new HttpTimeoutException("attempt expired"));
            }
            advance(timeout.minusMillis(1));
            return response(200, "[]");
        });

        assertThat(reader.readSnapshot().users()).isEmpty();
        assertThat(timeouts).hasSize(3);
        assertThat(timeouts.stream().reduce(Duration.ZERO, Duration::plus)).isEqualTo(Duration.ofSeconds(10));
    }

    @Test
    void failsWithoutHttpWhenTheAppTokenIsMissing_AC_013_18() {
        when(auth.current()).thenReturn(Optional.empty());

        assertThatThrownBy(reader::readSnapshot)
                .isInstanceOfSatisfying(
                        JiraDirectoryUnavailableException.class,
                        failure -> assertThat(failure.jiraStatusCode()).isNull());
        verifyNoInteractions(workspaces, mappings, projects, http);
    }

    @Test
    void dropsEarlierHttpStatusWhenFinalAttemptTimesOutAndRestartsNextRead_AC_013_18() {
        List<String> paths = new ArrayList<>();
        when(http.sendAsync(any(HttpRequest.class), stringBody())).thenAnswer(invocation -> {
            HttpRequest request = invocation.getArgument(0);
            String query = request.uri().getRawQuery();
            paths.add(query);
            return switch (paths.size()) {
                case 1 -> response(200, """
                        [{"accountId":"a","displayName":"Ada","accountType":"atlassian","active":true}]
                        """);
                case 2, 3 -> response(503, "");
                case 4 -> {
                    advance(request.timeout().orElseThrow());
                    yield CompletableFuture.failedFuture(new HttpTimeoutException("attempt expired"));
                }
                default -> response(200, "[]");
            };
        });

        assertThatThrownBy(reader::readSnapshot)
                .isInstanceOfSatisfying(
                        JiraDirectoryUnavailableException.class,
                        failure -> assertThat(failure.jiraStatusCode()).isNull());
        assertThat(reader.readSnapshot().users()).isEmpty();
        assertThat(paths)
                .containsExactly(
                        "startAt=0" + SIZE,
                        "startAt=1" + SIZE,
                        "startAt=1" + SIZE,
                        "startAt=1" + SIZE,
                        "startAt=0" + SIZE);
    }

    @Test
    void usesOnlyTheBoundJiraCredentials_AC_013_21() {
        UUID otherWorkspace = UUID.randomUUID();
        when(scope.currentWorkspaceId()).thenReturn(WORKSPACE, otherWorkspace);
        when(workspaces.findById(otherWorkspace)).thenReturn(Optional.of(workspace(otherWorkspace, "other.test")));
        var firstPaths = stub(CLOUD, "app-one", Map.of(USERS + "0" + SIZE, "[]"));
        assertThat(reader.readSnapshot().users()).isEmpty();
        when(auth.current()).thenReturn(Optional.of(new JiraDirectoryCredential(OTHER_CLOUD, "app-two")));
        var secondPaths = stub(OTHER_CLOUD, "app-two", Map.of(USERS + "0" + SIZE, "[]"));
        assertThat(reader.readSnapshot().users()).isEmpty();

        assertThat(firstPaths).containsExactly(USERS + "0" + SIZE);
        assertThat(secondPaths).containsExactly(USERS + "0" + SIZE);
        verify(workspaces).findById(WORKSPACE);
        verify(workspaces).findById(otherWorkspace);
        verify(auth, times(2)).current();
    }

    @Test
    void usesFallbackCompanyDomainWhenWorkspaceDomainIsBlank() {
        when(workspaces.findById(WORKSPACE)).thenReturn(Optional.of(workspace(WORKSPACE, "  ")));
        stub(CLOUD, "app-one", Map.of(USERS + "0" + SIZE, "[]"));
        var withFallback = new JiraUserSnapshotReaderImpl(
                scope,
                workspaces,
                Optional.of((CompanyDomainFallback) () -> "fallback.test"),
                mappings,
                projects,
                new JiraDirectoryReaderImpl(auth, new ObjectMapper(), http, clock::get));

        assertThat(withFallback.readSnapshot().users()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void failsWhenNeitherWorkspaceNorFallbackProvidesCompanyDomain(boolean blankFallback) {
        when(workspaces.findById(WORKSPACE)).thenReturn(Optional.empty());
        var readerWithoutDomain = new JiraUserSnapshotReaderImpl(
                scope,
                workspaces,
                blankFallback ? Optional.of((CompanyDomainFallback) () -> "   ") : Optional.empty(),
                mappings,
                projects,
                new JiraDirectoryReaderImpl(auth, new ObjectMapper(), http, clock::get));

        assertThatThrownBy(readerWithoutDomain::readSnapshot)
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Workspace company domain is unavailable");
    }

    private List<String> stub(String cloud, String token, Map<String, String> bodies) {
        List<String> paths = new ArrayList<>();
        String base = BASE + cloud + "/rest/api/3";
        doAnswer(invocation -> {
                    HttpRequest request = invocation.getArgument(0);
                    assertThat(request.uri().toString()).startsWith(base);
                    assertThat(request.method()).isEqualTo("GET");
                    assertThat(request.headers().firstValue("Authorization")).contains("Bearer " + token);
                    String path = request.uri().toString().substring(base.length());
                    paths.add(path);
                    assertThat(bodies).containsKey(path);
                    return response(200, bodies.get(path));
                })
                .when(http)
                .sendAsync(any(HttpRequest.class), stringBody());
        return paths;
    }

    private void advance(Duration elapsed) {
        clock.addAndGet(elapsed.toNanos());
    }

    private static WorkspaceRef workspace(UUID id, String domain) {
        return new WorkspaceRef(id, domain, domain, WorkspaceRef.Status.ACTIVE, "test", null);
    }

    private static HttpResponse.BodyHandler<String> stringBody() {
        return any();
    }

    @SuppressWarnings("unchecked")
    private static CompletableFuture<HttpResponse<String>> response(int status, String body) {
        HttpResponse<String> response = mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(status);
        when(response.body()).thenReturn(body);
        return CompletableFuture.completedFuture(response);
    }
}
