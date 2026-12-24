package vn.tsolve.platform.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.params.provider.Arguments.arguments;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.headerDoesNotExist;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.client.ResponseActions;
import org.springframework.web.client.RestClient;

class RestTenantInfoClientTest {

    private static final URI SITE = URI.create("https://acme.atlassian.net");
    private static final String CLOUD_ID = "1324a887-45db-1bf4-1e99-ef0ff456d421";
    private static final String JSON = "{\"cloudId\":\"1324A887-45DB-1BF4-1E99-EF0FF456D421\"}";
    private final RestClient.Builder builder = RestClient.builder();
    private final MockRestServiceServer jira =
            MockRestServiceServer.bindTo(builder).build();
    private final RestClient http = builder.build();
    private RestTenantInfoClient client;

    @BeforeEach
    void usePublicDnsAnswer() throws IOException {
        var publicAddress = InetAddress.getByName("8.8.8.8");
        client = new RestTenantInfoClient(
                host -> {
                    assertThat(host).isEqualTo(SITE.getHost());
                    return new InetAddress[] {publicAddress};
                },
                factory -> http);
    }

    @AfterEach
    void verifyRequests() {
        jira.verify();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "8.8.8.8",
                "100.63.0.1",
                "100.128.0.1",
                "192.1.0.1",
                "192.0.1.1",
                "198.20.0.1",
                "198.51.101.1",
                "203.1.0.1",
                "203.0.114.1",
                "2606:4700::1",
                "2003::1",
                "2001:0e00::1",
                "2001:0db9::1",
                "3ffe::1",
                "3fff:1000::1"
            })
    void requestsPublicTenantInfoAndReturnsCanonicalCloudId_AC_004_19(String publicIp) throws IOException {
        var publicAddress = InetAddress.getByName(publicIp);
        var allowedClient = new RestTenantInfoClient(
                host -> {
                    assertThat(host).isEqualTo(SITE.getHost());
                    return new InetAddress[] {publicAddress};
                },
                factory -> http);
        expectTenantInfo().andRespond(withSuccess(JSON, MediaType.APPLICATION_JSON));

        assertThat(allowedClient.readCloudId(SITE)).isEqualTo(CLOUD_ID);
    }

    @Test
    void defaultConstructorWiresRequestFactoryWithRedirectsDisabled_AC_004_19() throws IOException {
        InetAddress publicAddress = InetAddress.getByAddress(new byte[] {8, 8, 8, 8});
        RestClient.Builder mockBuilder = mock(RestClient.Builder.class);
        AtomicReference<ClientHttpRequestFactory> capturedFactory = new AtomicReference<>();
        when(mockBuilder.requestFactory(any())).thenAnswer(invocation -> {
            ClientHttpRequestFactory factory = invocation.getArgument(0);
            capturedFactory.set(factory);
            factory.createRequest(URI.create("http://127.0.0.1:1/"), HttpMethod.GET);
            return mockBuilder;
        });
        when(mockBuilder.build()).thenReturn(http);
        expectTenantInfo().andRespond(withSuccess(JSON, MediaType.APPLICATION_JSON));

        try (MockedStatic<InetAddress> inet = mockStatic(InetAddress.class, CALLS_REAL_METHODS);
                MockedStatic<RestClient> rest = mockStatic(RestClient.class)) {
            inet.when(() -> InetAddress.getAllByName("acme.atlassian.net"))
                    .thenReturn(new InetAddress[] {publicAddress});
            rest.when(RestClient::builder).thenReturn(mockBuilder);

            assertThat(new RestTenantInfoClient().readCloudId(SITE)).isEqualTo(CLOUD_ID);
        }

        HttpURLConnection connection =
                (HttpURLConnection) ReflectionTestUtils.getField(capturedFactory.get(), "connection");
        assertThat(connection).isNotNull();
        assertThat(connection.getInstanceFollowRedirects()).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"http://acme.atlassian.net", "https:///no-host"})
    void refusesInvalidSiteUriBeforeTransport_AC_004_21(String siteUri) {
        assertThatThrownBy(() -> client.readCloudId(URI.create(siteUri)))
                .isInstanceOf(TenantInfoClient.InvalidHostException.class);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "0.0.0.0",
                "127.0.0.1",
                "10.1.2.3",
                "169.254.1.2",
                "224.0.0.1",
                "0.1.2.3",
                "240.0.0.1",
                "100.64.0.1",
                "192.0.0.1",
                "192.0.2.1",
                "198.18.0.1",
                "198.19.0.1",
                "198.51.100.1",
                "203.0.113.1",
                "::1",
                "fc00::1",
                "fe80::1",
                "2002::1",
                "2001:0db8::1",
                "3fff:0001::1"
            })
    void refusesDnsAnswerWithAnyNonPublicAddress_AC_004_21(String blocked) throws IOException {
        var publicAddress = InetAddress.getByName("8.8.8.8");
        var blockedAddress = InetAddress.getByName(blocked);
        var guardedClient =
                new RestTenantInfoClient(host -> new InetAddress[] {publicAddress, blockedAddress}, factory -> http);

        assertThatThrownBy(() -> guardedClient.readCloudId(SITE))
                .isInstanceOf(TenantInfoClient.InvalidHostException.class)
                .hasNoCause();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "",
                "{}",
                "not-json",
                "{\"cloudId\":null}",
                "{\"cloudId\":\"1-1-1-1-1\"}",
                "{\"cloudId\":\"1324a887-45db-1bf4-1e99-ef0ff456d421\"} {}"
            })
    void refusesMalformedResponse_AC_004_22(String body) {
        expectTenantInfo().andRespond(withSuccess(body, MediaType.APPLICATION_JSON));

        assertUnreadable(client);
    }

    @ParameterizedTest
    @ValueSource(ints = {204, 302, 503})
    void refusesNon200WithoutReadingBody_AC_004_22(int status) throws IOException {
        var response = mock(ClientHttpResponse.class);
        when(response.getStatusCode()).thenReturn(HttpStatusCode.valueOf(status));
        expectTenantInfo().andRespond(request -> response);

        assertUnreadable(client);
        verify(response, never()).getBody();
    }

    @Test
    void capsBodyAt64KilobytesEvenWithoutContentLength_AC_004_22() throws IOException {
        String atLimit = JSON + " ".repeat(64 * 1024 - JSON.length());
        var oversizedBody = new ByteArrayInputStream((atLimit + "  ").getBytes(StandardCharsets.UTF_8));
        var oversized = mock(ClientHttpResponse.class);
        when(oversized.getStatusCode()).thenReturn(HttpStatusCode.valueOf(200));
        when(oversized.getBody()).thenReturn(oversizedBody);
        expectTenantInfo().andRespond(withSuccess(atLimit, MediaType.APPLICATION_JSON));
        expectTenantInfo().andRespond(request -> oversized);

        assertThat(client.readCloudId(SITE)).isEqualTo(CLOUD_ID);
        assertUnreadable(client);
        assertThat(oversizedBody.available()).isEqualTo(1);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("transportAndDnsErrors")
    void omitsTransportOrEmptyDnsErrorFromRefusal_AC_004_22(
            String label, RestTenantInfoClient.DnsResolver dns, Consumer<RestTenantInfoClientTest> serverSetup) {
        var target = new RestTenantInfoClient(dns, factory -> http);
        serverSetup.accept(this);

        assertUnreadable(target);
    }

    static Stream<Arguments> transportAndDnsErrors() throws IOException {
        var publicAddress = InetAddress.getByName("8.8.8.8");
        Consumer<RestTenantInfoClientTest> failHttp =
                test -> test.expectTenantInfo().andRespond(request -> {
                    throw new IOException("private transport detail");
                });
        Consumer<RestTenantInfoClientTest> noHttp = test -> {};
        return Stream.of(
                arguments(
                        "transport IOException",
                        (RestTenantInfoClient.DnsResolver) host -> new InetAddress[] {publicAddress},
                        failHttp),
                arguments("empty DNS answer", (RestTenantInfoClient.DnsResolver) host -> new InetAddress[0], noHttp));
    }

    private void assertUnreadable(RestTenantInfoClient target) {
        assertThatThrownBy(() -> target.readCloudId(SITE))
                .isInstanceOf(TenantInfoClient.UnreadableException.class)
                .hasNoCause();
    }

    private ResponseActions expectTenantInfo() {
        return jira.expect(requestTo(SITE.resolve("/_edge/tenant_info")))
                .andExpect(method(HttpMethod.GET))
                .andExpect(headerDoesNotExist("Authorization"));
    }
}
