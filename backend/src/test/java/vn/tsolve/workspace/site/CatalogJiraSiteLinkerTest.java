package vn.tsolve.workspace.site;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.headerDoesNotExist;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.support.HttpRequestWrapper;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import vn.tsolve.common.exception.BusinessRuleException;
import vn.tsolve.platform.dto.WorkspaceStatus;
import vn.tsolve.platform.dto.WorkspaceSummary;
import vn.tsolve.platform.service.WorkspaceCatalog;

@ExtendWith(OutputCaptureExtension.class)
class CatalogJiraSiteLinkerTest {

    private static final String SITE = "https://acme.atlassian.net";
    private static final String TENANT_INFO = SITE + "/_edge/tenant_info";
    private static final String CLOUD_ID = "1324a887-45db-1bf4-1e99-ef0ff456d421";

    private final WorkspaceCatalog catalog = mock(WorkspaceCatalog.class);
    private final StaticListableBeanFactory beans = new StaticListableBeanFactory(Map.of("catalog", catalog));
    private MockRestServiceServer jira;
    private JiraSiteLinker linker;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        jira = MockRestServiceServer.bindTo(builder).build();
        linker = new CatalogJiraSiteLinker(beans.getBeanProvider(WorkspaceCatalog.class), builder);
    }

    @Test
    void linksThroughTheCatalog_AC_005_8() {
        when(catalog.linkJiraSite(SITE))
                .thenReturn(new WorkspaceSummary(
                        UUID.randomUUID(),
                        "acme",
                        "Acme Co",
                        WorkspaceStatus.ACTIVE,
                        "acme.test",
                        Optional.empty(),
                        Optional.of(SITE),
                        Optional.of(CLOUD_ID)));

        assertThat(linker.linkJiraSite(SITE)).isEqualTo(CLOUD_ID);
        jira.verify();
    }

    @Test
    void readsCloudIdWithoutRegistry_AC_005_8(CapturedOutput output) {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer jiraWithoutRegistry =
                MockRestServiceServer.bindTo(builder).build();
        var linkerWithoutRegistry = new CatalogJiraSiteLinker(
                new StaticListableBeanFactory().getBeanProvider(WorkspaceCatalog.class), builder);
        jiraWithoutRegistry
                .expect(requestTo(TENANT_INFO))
                .andExpect(method(HttpMethod.GET))
                .andExpect(headerDoesNotExist("Authorization"))
                .andRespond(withSuccess("{\"cloudId\":\"" + CLOUD_ID + "\"}", MediaType.APPLICATION_JSON));

        assertThat(linkerWithoutRegistry.linkJiraSite(SITE)).isEqualTo(CLOUD_ID);
        jiraWithoutRegistry.verify();
        assertThat(output.getAll())
                .contains("WARN")
                .containsOnlyOnce("no Registry: Jira site ownership not checked")
                .doesNotContain(SITE, CLOUD_ID);
    }

    static Stream<Arguments> catalogRefusals() {
        return Stream.of(
                Arguments.of(
                        new BusinessRuleException("MSG153", Map.of("tracker_name", "Jira"), "jiraSiteUrl"),
                        JiraSiteLinkRefusedException.Reason.LINKED_ELSEWHERE),
                Arguments.of(
                        new WorkspaceCatalog.JiraSiteLinkRefusedException(),
                        JiraSiteLinkRefusedException.Reason.UNREADABLE),
                Arguments.of(
                        new BusinessRuleException("MSG156", Map.of(), "jiraSiteUrl"),
                        JiraSiteLinkRefusedException.Reason.UNREADABLE));
    }

    @ParameterizedTest
    @MethodSource("catalogRefusals")
    void translatesCatalogRefusals_AC_005_9_AC_005_10(
            RuntimeException failure, JiraSiteLinkRefusedException.Reason expected) {
        when(catalog.linkJiraSite(SITE)).thenThrow(failure);

        assertThatThrownBy(() -> linker.linkJiraSite(SITE))
                .isInstanceOfSatisfying(JiraSiteLinkRefusedException.class, error -> assertThat(error.getReason())
                        .isEqualTo(expected))
                .hasNoCause();
        jira.verify();
    }

    @Test
    void refusesEmptyCloudIdFromCatalog_AC_005_10() {
        var configuredLinker = new CatalogJiraSiteLinker(
                beans.getBeanProvider(WorkspaceCatalog.class), Duration.ofSeconds(1), Duration.ofSeconds(1));
        when(catalog.linkJiraSite(SITE))
                .thenReturn(new WorkspaceSummary(
                        UUID.randomUUID(),
                        "acme",
                        "Acme Co",
                        WorkspaceStatus.ACTIVE,
                        "acme.test",
                        Optional.empty(),
                        Optional.of(SITE),
                        Optional.empty()));

        assertThatThrownBy(() -> configuredLinker.linkJiraSite(SITE))
                .isInstanceOfSatisfying(JiraSiteLinkRefusedException.class, error -> assertThat(error.getReason())
                        .isEqualTo(JiraSiteLinkRefusedException.Reason.UNREADABLE))
                .hasNoCause();
    }

    @Test
    @DisplayName("AC-011.8 readCloudId reads the same public tenant information before any link")
    void readsCloudIdWithoutLinking_AC_011_8() {
        jira.expect(requestTo(TENANT_INFO))
                .andExpect(method(HttpMethod.GET))
                .andExpect(headerDoesNotExist("Authorization"))
                .andRespond(withSuccess(
                        "{\"cloudId\":\"1324a887-45db-1bf4-1e99-ef0ff456d421\"}", MediaType.APPLICATION_JSON));

        assertThat(linker.readCloudId(SITE)).isEqualTo(CLOUD_ID);
        verifyNoInteractions(catalog);
        jira.verify();
    }

    @DisplayName(
            "AC-011.4 AC-011.8 refuses missing, malformed or non-UUID tenant information without exposing the body")
    @ParameterizedTest(name = "AC-011.4 AC-011.8 refuses tenant body [{0}]")
    @ValueSource(
            strings = {
                "{\"cloudId\":\"fake-cloud-id\"}",
                "{\"cloudId\":\"../admin\"}",
                "{\"cloudId\":\"1324a887-45db-1bf4-1e99-ef0ff456d421/../x\"}",
                "{\"cloudId\":\"1324a887-45db-1bf4-1e99-ef0ff456d42\"}",
                "{\"cloudId\":\"1324a887-45db-1bf4-1e99-ef0ff456d421?x=1\"}",
                "{\"cloudId\":\"1324a88745db1bf41e99ef0ff456d421\"}",
                "",
                "{}",
                "{\"cloudId\":null}",
                "{\"cloudId\":\"\"}",
                "{\"cloudId\":\"  \"}",
                "fake-private-body fake-token"
            })
    void refusesUnusableTenantInfoBody(String body, CapturedOutput output) {
        jira.expect(requestTo(TENANT_INFO)).andRespond(withSuccess(body, MediaType.APPLICATION_JSON));

        assertUnreadable();
        assertThat(output).doesNotContain("fake-private-body", "fake-token");
    }

    @DisplayName("AC-011.4 refuses every non-200 status and logs only host and status")
    @ParameterizedTest(name = "AC-011.4 refuses HTTP {0}")
    @ValueSource(ints = {201, 204, 301, 302, 307, 308, 400, 401, 403, 404, 429, 500})
    void refusesNon200(int status, CapturedOutput output) {
        jira.expect(requestTo(TENANT_INFO))
                .andRespond(withStatus(HttpStatus.valueOf(status))
                        .body("fake-private-body fake-token")
                        .contentType(MediaType.APPLICATION_JSON));

        assertUnreadable();
        assertThat(output)
                .contains("acme.atlassian.net", "status=" + status)
                .doesNotContain("fake-private-body", "fake-token");
    }

    @Test
    @DisplayName("AC-011.4 the production client refuses a 302 and never requests its Location")
    void productionClientFollowsNoRedirect() throws IOException {
        AtomicInteger targetHits = new AtomicInteger();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/_edge/tenant_info", exchange -> {
            try (exchange) {
                exchange.getResponseHeaders().set("Location", "/fake-private-target");
                exchange.sendResponseHeaders(302, -1);
            }
        });
        server.createContext("/fake-private-target", exchange -> {
            try (exchange) {
                targetHits.incrementAndGet();
                byte[] body = "{\"cloudId\":\"fake-cloud-id\"}".getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body);
            }
        });
        try {
            server.start();
            URI local = URI.create("http://127.0.0.1:" + server.getAddress().getPort());
            // Send the validated site's request to the local server; the production request factory still runs.
            RestClient.Builder realClient = CatalogJiraSiteLinker.clientBuilder(
                            Duration.ofSeconds(1), Duration.ofSeconds(1))
                    .requestInterceptor((request, body, execution) -> execution.execute(
                            new HttpRequestWrapper(request) {
                                @Override
                                public URI getURI() {
                                    return local.resolve(request.getURI().getRawPath());
                                }
                            },
                            body));
            linker = new CatalogJiraSiteLinker(beans.getBeanProvider(WorkspaceCatalog.class), realClient);

            assertThatThrownBy(() -> linker.readCloudId(SITE))
                    .isInstanceOfSatisfying(JiraSiteLinkRefusedException.class, error -> assertThat(error.getReason())
                            .isEqualTo(JiraSiteLinkRefusedException.Reason.UNREADABLE))
                    .hasMessage("Jira site link refused: UNREADABLE")
                    .hasNoCause();
            assertThat(targetHits).hasValue(0);
        } finally {
            server.stop(0);
        }
    }

    @Test
    @DisplayName("AC-011.4 refuses IO failures without exposing their messages or causes")
    void refusesIoFailure(CapturedOutput output) {
        jira.expect(requestTo(TENANT_INFO)).andRespond(request -> {
            throw new SocketTimeoutException("fake-private-body fake-token");
        });

        assertUnreadable();
        assertThat(output).contains("acme.atlassian.net", "status=0").doesNotContain("fake-private-body", "fake-token");
    }

    @DisplayName("AC-011.3 refuses unchecked or non-normalised input before any outbound call")
    @ParameterizedTest(name = "AC-011.3 makes no request for [{0}]")
    @NullAndEmptySource
    @ValueSource(
            strings = {
                "  HTTPS://ACME.atlassian.net/ ",
                "https://acme.atlassian.net/",
                "https://ACME.atlassian.net",
                "http://acme.atlassian.net",
                "https://localhost",
                "https://169.254.169.254",
                "https://acme.atlassian.net.evil.com",
                "https://fake-token@acme.atlassian.net",
                "garbage"
            })
    void refusesUncheckedInput(String raw, CapturedOutput output) {
        assertThatThrownBy(() -> linker.readCloudId(raw))
                .isInstanceOfSatisfying(JiraSiteLinkRefusedException.class, error -> assertThat(error.getReason())
                        .isEqualTo(JiraSiteLinkRefusedException.Reason.UNREADABLE))
                .hasMessage("Jira site link refused: UNREADABLE")
                .hasNoCause();
        assertThat(output).doesNotContain("fake-token");
        jira.verify();
    }

    private void assertUnreadable() {
        assertThatThrownBy(() -> linker.readCloudId(SITE))
                .isInstanceOfSatisfying(JiraSiteLinkRefusedException.class, error -> assertThat(error.getReason())
                        .isEqualTo(JiraSiteLinkRefusedException.Reason.UNREADABLE))
                .hasMessage("Jira site link refused: UNREADABLE")
                .hasNoCause();
        jira.verify();
    }
}
