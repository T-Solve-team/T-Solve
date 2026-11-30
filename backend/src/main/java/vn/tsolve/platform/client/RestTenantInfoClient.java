package vn.tsolve.platform.client;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.util.Locale;
import java.util.function.Function;
import java.util.regex.Pattern;
import org.springframework.http.MediaType;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

public final class RestTenantInfoClient implements TenantInfoClient {

    private static final int TIMEOUT_MS = 5_000;
    private static final int MAX_BODY_BYTES = 64 * 1024;
    private static final Pattern CLOUD_ID =
            Pattern.compile("(?i)[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");
    private static final ObjectReader JSON =
            new ObjectMapper().reader().with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);

    private final DnsResolver dns;
    private final Function<ClientHttpRequestFactory, RestClient> clientFactory;

    public RestTenantInfoClient() {
        this(
                InetAddress::getAllByName,
                factory -> RestClient.builder().requestFactory(factory).build());
    }

    RestTenantInfoClient(DnsResolver dns, Function<ClientHttpRequestFactory, RestClient> clientFactory) {
        this.dns = dns;
        this.clientFactory = clientFactory;
    }

    @Override
    public String readCloudId(URI site) {
        String host = site.getHost();
        if (host == null || !site.toString().equals("https://" + host)) {
            throw new InvalidHostException();
        }
        try (var factory = new TenantInfoRequestFactory()) {
            requirePublicAddresses(host);
            return clientFactory
                    .apply(factory)
                    .get()
                    .uri(site.resolve("/_edge/tenant_info"))
                    .accept(MediaType.APPLICATION_JSON)
                    .exchange((request, response) -> readCloudId(response), false);
        } catch (UnknownHostException | RestClientException failure) {
            throw new UnreadableException();
        }
    }

    private static String readCloudId(ClientHttpResponse response) throws IOException {
        if (response.getStatusCode().value() != 200) {
            throw new UnreadableException();
        }
        byte[] bytes = response.getBody().readNBytes(MAX_BODY_BYTES + 1);
        if (bytes.length > MAX_BODY_BYTES) {
            throw new UnreadableException();
        }
        JsonNode body = JSON.readTree(bytes);
        String cloudId = body == null ? "" : body.path("cloudId").asText("");
        if (!CLOUD_ID.matcher(cloudId).matches()) {
            throw new UnreadableException();
        }
        return cloudId.toLowerCase(Locale.ROOT);
    }

    private void requirePublicAddresses(String host) throws UnknownHostException {
        InetAddress[] addresses = dns.resolve(host);
        if (addresses.length == 0) {
            throw new UnknownHostException();
        }
        for (InetAddress address : addresses) {
            if (!isPublic(address)) {
                throw new InvalidHostException();
            }
        }
    }

    private static boolean isPublic(InetAddress address) {
        if (address.isAnyLocalAddress()
                || address.isLoopbackAddress()
                || address.isLinkLocalAddress()
                || address.isSiteLocalAddress()
                || address.isMulticastAddress()) {
            return false;
        }
        byte[] bytes = address.getAddress();
        int first = Byte.toUnsignedInt(bytes[0]);
        int second = Byte.toUnsignedInt(bytes[1]);
        int third = Byte.toUnsignedInt(bytes[2]);
        if (bytes.length == 4) {
            return first != 0
                    && first < 224
                    && !(first == 100 && second >= 64 && second <= 127)
                    && !(first == 192 && second == 0 && (third == 0 || third == 2))
                    && !(first == 198 && (second == 18 || second == 19 || second == 51 && third == 100))
                    && !(first == 203 && second == 0 && third == 113);
        }
        // Only currently allocated global-unicast space, excluding documentation and 6to4 ranges.
        return (first & 0xe0) == 0x20
                && !(first == 0x20 && second == 0x02)
                && !(first == 0x20 && second == 0x01 && third == 0x0d && bytes[3] == (byte) 0xb8)
                && !(first == 0x3f && second == 0xff && (third & 0xf0) == 0);
    }

    @FunctionalInterface
    interface DnsResolver {
        InetAddress[] resolve(String host) throws UnknownHostException;
    }

    private static final class TenantInfoRequestFactory extends SimpleClientHttpRequestFactory
            implements AutoCloseable {
        private HttpURLConnection connection;

        private TenantInfoRequestFactory() {
            setConnectTimeout(TIMEOUT_MS);
            setReadTimeout(TIMEOUT_MS);
        }

        @Override
        protected void prepareConnection(HttpURLConnection connection, String method) throws IOException {
            this.connection = connection;
            super.prepareConnection(connection, method);
            connection.setInstanceFollowRedirects(false);
        }

        @Override
        public void close() {
            // Spring drains the body when closing a response. Disconnect instead to keep the read bounded.
            if (connection != null) {
                connection.disconnect();
            }
        }
    }
}
