package vn.tsolve.identity.keycloak;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.containing;
import static com.github.tomakehurst.wiremock.client.WireMock.deleteRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.matchingJsonPath;
import static com.github.tomakehurst.wiremock.client.WireMock.moreThanOrExactly;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathMatching;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.client.MappingBuilder;
import com.github.tomakehurst.wiremock.core.WireMockConfiguration;
import java.io.IOException;
import java.net.ServerSocket;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;
import vn.tsolve.identity.signin.port.WorkspaceSignInProvisioner.ProvisionedObjects;

/** The Admin API client and the adapter's lookups against a fake Keycloak (WireMock, no Docker). */
class KeycloakAdminClientTest {

    private static final String SECRET = "unit-test-provisioner-secret";
    private static final String TOKEN_PATH = "/realms/tsolve/protocol/openid-connect/token";
    private static final String ADMIN = "/admin/realms/tsolve";
    private static final UUID WORKSPACE = UUID.fromString("11111111-2222-3333-4444-555555555555");
    private static final String WEB_CLIENT_JSON = """
            [{"id":"web-uuid","clientId":"tsolve-web",
              "redirectUris":["http://acme.localhost:8080/api/v1/auth/callback"],
              "attributes":{"post.logout.redirect.uris":"http://acme.localhost:8080/login"}}]
            """;
    private static final String ORGANIZATION_JSON = """
            {"id":"org-1","alias":"acme","enabled":true,
             "attributes":{"tsolve.workspace-id":["11111111-2222-3333-4444-555555555555"]},
             "domains":[{"name":"acme.test","verified":false}]}
            """;
    private static final String IDP_JSON = """
            {"alias":"google-acme","providerId":"google",
             "config":{"tsolve.workspace-id":"11111111-2222-3333-4444-555555555555"}}
            """;

    private static WireMockServer keycloak;

    @BeforeAll
    static void start() {
        keycloak = new WireMockServer(WireMockConfiguration.options().dynamicPort());
        keycloak.start();
    }

    @AfterAll
    static void stop() {
        keycloak.stop();
    }

    @BeforeEach
    void reset() {
        keycloak.resetAll();
    }

    private static KeycloakProvisioningProperties properties() {
        return new KeycloakProvisioningProperties(
                keycloak.baseUrl(), "tsolve", SECRET, "google-id", "google-secret", "http://{slug}.localhost:8080");
    }

    private static KeycloakAdminClient client() {
        return new KeycloakAdminClient(properties());
    }

    private static KeycloakWorkspaceSignInProvisioner adapter() {
        // the lock gets a DataSource that accepts every statement: these tests are about the HTTP calls
        ProvisioningLock lock = new ProvisioningLock(mock(DataSource.class, RETURNS_DEEP_STUBS));
        return new KeycloakWorkspaceSignInProvisioner(client(), lock, properties());
    }

    private static void stubToken() {
        keycloak.stubFor(post(urlPathEqualTo(TOKEN_PATH))
                .willReturn(aResponse()
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"access_token\":\"tok-1\",\"expires_in\":300,\"token_type\":\"Bearer\"}")));
    }

    private static void stubJson(MappingBuilder request, String body) {
        keycloak.stubFor(request.willReturn(
                aResponse().withHeader("Content-Type", "application/json").withBody(body)));
    }

    @Test
    @DisplayName(
            "AC-001.61 authenticates as tsolve-provisioner with client credentials on the realm tsolve and sends the token as a Bearer")
    void authenticatesAsProvisioner_AC_001_61() {
        stubToken();
        stubJson(get(urlPathMatching(ADMIN + "/clients.*")), WEB_CLIENT_JSON);

        KeycloakAdminClient client = client();
        client.readWebClientUris();
        client.readWebClientUris();

        String form = "grant_type=client_credentials&client_id=tsolve-provisioner&client_secret=" + SECRET;
        keycloak.verify(
                1,
                postRequestedFor(urlPathEqualTo(TOKEN_PATH))
                        .withRequestBody(equalTo(form))
                        .withHeader("Content-Type", containing("application/x-www-form-urlencoded")));
        keycloak.verify(0, postRequestedFor(urlPathMatching("/realms/master/.*")));
        keycloak.verify(
                2,
                getRequestedFor(urlPathMatching(ADMIN + "/clients.*"))
                        .withHeader("Authorization", equalTo("Bearer tok-1")));

        // a 401 from the token endpoint: no secret and no response body in the message
        keycloak.resetAll();
        String refusal = "{\"error\":\"unauthorized_client\",\"error_description\":\"BODY-MARKER-" + SECRET + "\"}";
        keycloak.stubFor(post(urlPathEqualTo(TOKEN_PATH))
                .willReturn(aResponse()
                        .withStatus(401)
                        .withHeader("Content-Type", "application/json")
                        .withBody(refusal)));
        assertThatThrownBy(() -> client().readWebClientUris())
                .isInstanceOf(RuntimeException.class)
                .satisfies(e -> {
                    StringBuilder chain = new StringBuilder();
                    for (Throwable t = e; t != null; t = t.getCause()) {
                        chain.append(t.getMessage()).append('\n');
                    }
                    assertThat(chain.toString()).doesNotContain(SECRET).doesNotContain("BODY-MARKER");
                });
    }

    @Test
    @DisplayName("AC-001.58 N8 an Organization answer without a Location header is an error, not an empty id")
    void createOrganizationWithoutLocationThrows_AC_001_58_N8() {
        stubToken();
        keycloak.stubFor(post(urlPathEqualTo(ADMIN + "/organizations"))
                .willReturn(aResponse().withStatus(201)));

        assertThatThrownBy(() -> client().createOrganization(WORKSPACE, "acme", "acme.test"))
                .isInstanceOf(IllegalStateException.class)
                .satisfies(e -> assertThat(e.getMessage()).doesNotContain(SECRET));
    }

    @Test
    @DisplayName("BUG-322 the Google IdP asks Google for the account chooser on every sign-in")
    void googleIdpPromptsForAccountChoice_BUG_322() {
        stubToken();
        keycloak.stubFor(post(urlPathMatching(ADMIN + "/identity-provider/instances.*"))
                .willReturn(aResponse().withStatus(201)));
        keycloak.stubFor(post(urlPathEqualTo(ADMIN + "/organizations/org-1/identity-providers"))
                .willReturn(aResponse().withStatus(204)));

        client().createGoogleIdentityProvider("acme", WORKSPACE, "acme.test", "org-1");

        keycloak.verify(
                1,
                postRequestedFor(urlPathEqualTo(ADMIN + "/identity-provider/instances"))
                        .withRequestBody(matchingJsonPath("$.config[?(@.prompt == 'select_account')]")));
    }

    /** Bound as Spring binds them, so the setting's name is part of the test. */
    private static KeycloakProvisioningProperties bound(String baseUrl, String adminBaseUrl) {
        Map<String, String> values = Map.of(
                "p.base-url", baseUrl,
                "p.admin-base-url", adminBaseUrl,
                "p.realm", "tsolve",
                "p.admin-client-secret", SECRET,
                "p.google-client-id", "google-id",
                "p.google-client-secret", "google-secret",
                "p.site-origin-template", "http://{slug}.localhost:8080");
        return new Binder(new MapConfigurationPropertySource(values))
                .bind("p", KeycloakProvisioningProperties.class)
                .get();
    }

    @Test
    @DisplayName("BUG-488 AC-013.22 with an admin base URL the token and the Admin API are called there, not publicly")
    void callsTheAdminBaseUrl_BUG_488() {
        stubToken();
        stubJson(get(urlPathMatching(ADMIN + "/clients.*")), WEB_CLIENT_JSON);

        // nothing listens on the public origin, as staging's Caddy serves no /admin there
        new KeycloakAdminClient(bound("http://localhost:1", keycloak.baseUrl())).readWebClientUris();

        keycloak.verify(1, postRequestedFor(urlPathEqualTo(TOKEN_PATH)));
        keycloak.verify(1, getRequestedFor(urlPathMatching(ADMIN + "/clients.*")));
    }

    @Test
    @DisplayName("BUG-488 plain http is allowed for a one-label admin host only; the public origin stays https")
    void plainHttpOnlyInsideTheStack_BUG_488() {
        assertThat(bound("https://login.example.test", "http://keycloak:8080")).isNotNull();
        assertThatThrownBy(() -> bound("https://login.example.test", "http://login.example.test"))
                .rootCause()
                .hasMessageContaining("KEYCLOAK_ADMIN_BASE_URL");
        assertThatThrownBy(() -> bound("http://keycloak:8080", ""))
                .rootCause()
                .hasMessageContaining("TSOLVE_LOGIN_ORIGIN");
    }

    // ---- S4: the IdP is found through the Organization, never by scanning every IdP ----

    private static void stubExistingWorkspace() {
        stubToken();
        stubJson(get(urlPathEqualTo(ADMIN + "/organizations")), "[{\"id\":\"org-1\",\"alias\":\"acme\"}]");
        stubJson(get(urlPathEqualTo(ADMIN + "/organizations/org-1")), ORGANIZATION_JSON);
        stubJson(get(urlPathEqualTo(ADMIN + "/identity-provider/instances/google-acme")), IDP_JSON);
        // the decoy: the unpaged list of every IdP. It answers correctly, so only the request count can fail the test
        stubJson(get(urlPathEqualTo(ADMIN + "/identity-provider/instances")), "[" + IDP_JSON + "]");
        stubJson(get(urlPathMatching(ADMIN + "/clients.*")), WEB_CLIENT_JSON);
    }

    private static void verifyNoUnpagedIdpList() {
        keycloak.verify(0, getRequestedFor(urlPathEqualTo(ADMIN + "/identity-provider/instances")));
        keycloak.verify(
                moreThanOrExactly(1),
                getRequestedFor(urlPathEqualTo(ADMIN + "/identity-provider/instances/google-acme")));
    }

    @Test
    @DisplayName(
            "AC-001.57 S4 check finds the IdP by google-<slug> of the Organization and makes no unpaged call of all IdPs")
    void checkLocatesIdpThroughOrganization_AC_001_57_S4() {
        stubExistingWorkspace();

        ProvisionedObjects objects = adapter().check(WORKSPACE);

        assertThat(objects).isEqualTo(new ProvisionedObjects(true, true, true, true));
        verifyNoUnpagedIdpList();
    }

    @Test
    @DisplayName(
            "AC-001.62 S4 remove finds the IdP by google-<slug> of the Organization and makes no unpaged call of all IdPs")
    void removeLocatesIdpThroughOrganization_AC_001_62_S4() {
        stubExistingWorkspace();
        keycloak.stubFor(delete(ADMIN + "/identity-provider/instances/google-acme")
                .willReturn(aResponse().withStatus(204)));
        keycloak.stubFor(put(ADMIN + "/clients/web-uuid").willReturn(aResponse().withStatus(204)));
        stubJson(get(urlPathEqualTo(ADMIN + "/organizations/org-1/members")), "[]");
        keycloak.stubFor(
                delete(ADMIN + "/organizations/org-1").willReturn(aResponse().withStatus(204)));

        adapter().remove(WORKSPACE);

        verifyNoUnpagedIdpList();
        keycloak.verify(1, deleteRequestedFor(urlPathEqualTo(ADMIN + "/identity-provider/instances/google-acme")));
        keycloak.verify(1, deleteRequestedFor(urlPathEqualTo(ADMIN + "/organizations/org-1")));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "[{\"id\":\"web-uuid\",\"clientId\":\"tsolve-web\"}]",
                "[{\"id\":\"web-uuid\",\"clientId\":\"tsolve-web\",\"attributes\":null}]"
            })
    void writesClientUrisCreatingMissingOrNullAttributesAndReadsBlankLogoutUris(String clientJson) {
        stubToken();
        stubJson(get(urlPathMatching(ADMIN + "/clients.*")), clientJson);
        keycloak.stubFor(put(ADMIN + "/clients/web-uuid").willReturn(aResponse().withStatus(204)));

        KeycloakAdminClient client = new KeycloakAdminClient(new KeycloakProvisioningProperties(
                keycloak.baseUrl() + "/", "tsolve", SECRET, "google-id", "google-secret", "http://{slug}.localhost"));

        assertThat(client.readWebClientUris().postLogoutRedirectUris()).isEmpty();
        client.writeWebClientUris(new KeycloakAdminClient.ClientUris(List.of("http://a/cb"), List.of("http://a/out")));
        keycloak.verify(
                1,
                com.github.tomakehurst.wiremock.client.WireMock.putRequestedFor(
                                urlPathEqualTo(ADMIN + "/clients/web-uuid"))
                        .withRequestBody(matchingJsonPath("$.redirectUris[0]", equalTo("http://a/cb")))
                        .withRequestBody(matchingJsonPath(
                                "$.attributes['post.logout.redirect.uris']", equalTo("http://a/out"))));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "[]", "[1]"})
    void throwsWhenWebClientLookupReturnsUnexpectedShape(String body) {
        stubToken();
        stubJson(get(urlPathMatching(ADMIN + "/clients.*")), body);

        assertThatThrownBy(() -> client().readWebClientUris())
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("The Keycloak client tsolve-web was not found");
    }

    @Test
    void extractsOrganizationIdFromLocationHeader() {
        stubToken();
        keycloak.stubFor(post(urlPathEqualTo(ADMIN + "/organizations"))
                .willReturn(aResponse()
                        .withStatus(201)
                        .withHeader("Location", keycloak.baseUrl() + "/organizations/org-42")));

        assertThat(client().createOrganization(WORKSPACE, "acme", "acme.test")).isEqualTo("org-42");
    }

    @ParameterizedTest
    @ValueSource(strings = {"[]", "[{\"id\":\"org-other\"}]"})
    void returnsEmptyWhenOrganizationIsAbsentOrUntagged(String listBody) {
        stubToken();
        stubJson(get(urlPathEqualTo(ADMIN + "/organizations")), listBody);
        stubJson(get(urlPathEqualTo(ADMIN + "/organizations/org-other")), "{\"id\":\"org-other\",\"attributes\":{}}");

        assertThat(client().findOrganization(WORKSPACE)).isEmpty();
    }

    @Test
    void deletesOrganizationUsersAcrossPagesAndStopsOnNonArray() {
        stubToken();
        keycloak.stubFor(get(urlPathEqualTo(ADMIN + "/organizations/org-1/members"))
                .inScenario("members")
                .whenScenarioStateIs("Started")
                .willReturn(aResponse()
                        .withHeader("Content-Type", "application/json")
                        .withBody("[{\"id\":\"u-1\"}]"))
                .willSetStateTo("done"));
        keycloak.stubFor(get(urlPathEqualTo(ADMIN + "/organizations/org-1/members"))
                .inScenario("members")
                .whenScenarioStateIs("done")
                .willReturn(aResponse()
                        .withHeader("Content-Type", "application/json")
                        .withBody("{}")));
        keycloak.stubFor(delete(ADMIN + "/users/u-1").willReturn(aResponse().withStatus(204)));

        client().deleteOrganizationUsers("org-1");

        keycloak.verify(1, deleteRequestedFor(urlPathEqualTo(ADMIN + "/users/u-1")));
    }

    @ParameterizedTest
    @ValueSource(ints = {404, 200})
    void returnsEmptyForMissingOrMismatchedDirectIdpAlias(int status) {
        stubToken();
        keycloak.stubFor(get(urlPathEqualTo(ADMIN + "/identity-provider/instances/google-other"))
                .willReturn(aResponse()
                        .withStatus(status)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"alias\":\"google-other\",\"config\":{\"tsolve.workspace-id\":\"other\"}}")));

        assertThat(client().findIdentityProviderAlias(WORKSPACE, Optional.of("other")))
                .isEmpty();
    }

    static Stream<Arguments> idpScans() {
        String hundredOther = IntStream.range(0, 100)
                .mapToObj(i -> "{\"alias\":\"google-x" + i + "\",\"config\":{\"tsolve.workspace-id\":\"other\"}}")
                .collect(Collectors.joining(",", "[", "]"));
        String oneOther = "[{\"alias\":\"google-other\",\"config\":{\"tsolve.workspace-id\":\"other\"}}]";
        return Stream.of(
                Arguments.of("match on the second page", hundredOther, Optional.of("google-acme")),
                Arguments.of("no match on a short page", oneOther, Optional.empty()));
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @MethodSource("idpScans")
    void scansIdpPagesForTheWorkspaceTagWhenNoOrganizationAliasIsGiven(
            String scenario, String firstPage, Optional<String> expected) {
        stubToken();
        stubJson(
                get(urlPathEqualTo(ADMIN + "/identity-provider/instances")).withQueryParam("first", equalTo("0")),
                firstPage);
        stubJson(
                get(urlPathEqualTo(ADMIN + "/identity-provider/instances")).withQueryParam("first", equalTo("100")),
                "[" + IDP_JSON + "]");

        assertThat(client().findIdentityProviderAlias(WORKSPACE, Optional.empty()))
                .isEqualTo(expected);
    }

    @Test
    void refreshesExpiredBearerToken() {
        keycloak.stubFor(post(urlPathEqualTo(TOKEN_PATH))
                .willReturn(aResponse()
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"access_token\":\"short\",\"expires_in\":0}")));
        stubJson(get(urlPathMatching(ADMIN + "/clients.*")), WEB_CLIENT_JSON);
        KeycloakAdminClient client = client();

        client.readWebClientUris();
        client.readWebClientUris();

        keycloak.verify(2, postRequestedFor(urlPathEqualTo(TOKEN_PATH)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"invalidClientJson", "unexpectedStatus", "unusableToken"})
    void throwsIllegalStateForInvalidJsonUnexpectedStatusOrUnusableToken(String kind) {
        String expectedMessage;
        switch (kind) {
            case "invalidClientJson" -> {
                stubToken();
                keycloak.stubFor(get(urlPathMatching(ADMIN + "/clients.*"))
                        .willReturn(aResponse().withStatus(200).withBody("not-json")));
                expectedMessage = "is not JSON";
            }
            case "unexpectedStatus" -> {
                stubToken();
                keycloak.stubFor(get(urlPathMatching(ADMIN + "/clients.*"))
                        .willReturn(aResponse().withStatus(500)));
                expectedMessage = "answered 500";
            }
            case "unusableToken" -> {
                keycloak.stubFor(post(urlPathEqualTo(TOKEN_PATH))
                        .willReturn(aResponse().withStatus(200).withBody("{\"no_token\":true}")));
                expectedMessage = "without a usable token";
            }
            default -> throw new AssertionError(kind);
        }

        assertThatThrownBy(() -> client().readWebClientUris())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(expectedMessage);
    }

    @Test
    void reportsUnreachableKeycloakAsIllegalState() throws IOException {
        int closedPort;
        try (ServerSocket socket = new ServerSocket(0)) {
            closedPort = socket.getLocalPort();
        }
        KeycloakAdminClient unreachable = new KeycloakAdminClient(new KeycloakProvisioningProperties(
                "http://localhost:" + closedPort,
                "tsolve",
                SECRET,
                "google-id",
                "google-secret",
                "http://{slug}.localhost"));

        assertThatThrownBy(unreachable::readWebClientUris)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Keycloak could not be reached");
    }

    @Test
    void preservesInterruptFlagWhenInterruptedDuringHttpCall() {
        keycloak.stubFor(post(urlPathEqualTo(TOKEN_PATH))
                .willReturn(aResponse().withFixedDelay(5_000).withStatus(200)));

        Thread.currentThread().interrupt();
        try {
            assertThatThrownBy(() -> client().readWebClientUris())
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessage("Interrupted while waiting for Keycloak");
            assertThat(Thread.currentThread().isInterrupted()).isTrue();
        } finally {
            Thread.interrupted();
        }
    }

    private static MappingBuilder delete(String path) {
        return com.github.tomakehurst.wiremock.client.WireMock.delete(urlPathEqualTo(path));
    }

    private static MappingBuilder put(String path) {
        return com.github.tomakehurst.wiremock.client.WireMock.put(urlPathEqualTo(path));
    }
}
