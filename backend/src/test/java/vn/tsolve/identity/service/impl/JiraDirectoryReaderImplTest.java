package vn.tsolve.identity.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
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
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import vn.tsolve.identity.dto.JiraDirectoryCredential;
import vn.tsolve.identity.dto.JiraMappingOptionsResponse.Option;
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

    @SuppressWarnings("unchecked")
    private static CompletableFuture<HttpResponse<String>> response(int status, String body) {
        HttpResponse<String> response = mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(status);
        when(response.body()).thenReturn(body);
        return CompletableFuture.completedFuture(response);
    }
}
