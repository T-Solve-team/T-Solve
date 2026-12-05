package vn.tsolve.platform.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.headerDoesNotExist;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.client.ClientHttpResponse;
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

    @Test
    void requestsPublicTenantInfoAndReturnsCanonicalCloudId_AC_004_19() {
        expectTenantInfo().andRespond(withSuccess(JSON, MediaType.APPLICATION_JSON));

        assertThat(client.readCloudId(SITE)).isEqualTo(CLOUD_ID);
    }

    @Test
    void refusesHttpBeforeTransport_AC_004_21() {
        assertThatThrownBy(() -> client.readCloudId(URI.create("http://acme.atlassian.net")))
                .isInstanceOf(TenantInfoClient.InvalidHostException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"127.0.0.1", "10.1.2.3", "169.254.1.2", "::1", "fc00::1", "fe80::1"})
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

        assertUnreadable();
    }

    @ParameterizedTest
    @ValueSource(ints = {204, 302, 503})
    void refusesNon200WithoutReadingBody_AC_004_22(int status) throws IOException {
        var response = mock(ClientHttpResponse.class);
        when(response.getStatusCode()).thenReturn(HttpStatusCode.valueOf(status));
        expectTenantInfo().andRespond(request -> response);

        assertUnreadable();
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
        assertUnreadable();
        assertThat(oversizedBody.available()).isEqualTo(1);
    }

    @Test
    void omitsTransportErrorFromRefusal_AC_004_22() {
        expectTenantInfo().andRespond(request -> {
            throw new IOException("private transport detail");
        });

        assertUnreadable();
    }

    private void assertUnreadable() {
        assertThatThrownBy(() -> client.readCloudId(SITE))
                .isInstanceOf(TenantInfoClient.UnreadableException.class)
                .hasNoCause();
    }

    private ResponseActions expectTenantInfo() {
        return jira.expect(requestTo(SITE.resolve("/_edge/tenant_info")))
                .andExpect(method(HttpMethod.GET))
                .andExpect(headerDoesNotExist("Authorization"));
    }
}
