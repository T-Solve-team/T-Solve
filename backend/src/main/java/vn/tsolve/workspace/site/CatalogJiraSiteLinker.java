package vn.tsolve.workspace.site;

import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URI;
import java.time.Duration;
import java.util.Locale;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import vn.tsolve.common.exception.BusinessRuleException;
import vn.tsolve.platform.service.WorkspaceCatalog;

/** Links the site through the Workspace catalog and reads tenant information for Setup's initial cloud ID check. */
@Component
public class CatalogJiraSiteLinker implements JiraSiteLinker {

    private static final Logger log = LoggerFactory.getLogger(CatalogJiraSiteLinker.class);

    private static final Pattern CLOUD_ID =
            Pattern.compile("(?i)[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");

    private final ObjectProvider<WorkspaceCatalog> catalogs;
    private final RestClient http;

    @Autowired
    public CatalogJiraSiteLinker(
            ObjectProvider<WorkspaceCatalog> catalogs,
            @Value("${tsolve.tracker.jira.connect-timeout:5s}") Duration connectTimeout,
            @Value("${tsolve.tracker.jira.read-timeout:10s}") Duration readTimeout) {
        this(catalogs, clientBuilder(connectTimeout, readTimeout));
    }

    /** The production client: a redirect could escape the validated Jira host, so none is followed (AC-011.4). */
    static RestClient.Builder clientBuilder(Duration connectTimeout, Duration readTimeout) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory() {
            @Override
            protected void prepareConnection(HttpURLConnection connection, String httpMethod) throws IOException {
                super.prepareConnection(connection, httpMethod);
                connection.setInstanceFollowRedirects(false);
            }
        };
        factory.setConnectTimeout(connectTimeout);
        factory.setReadTimeout(readTimeout);
        return RestClient.builder().requestFactory(factory);
    }

    CatalogJiraSiteLinker(ObjectProvider<WorkspaceCatalog> catalogs, RestClient.Builder builder) {
        this.catalogs = catalogs;
        this.http = builder.build();
    }

    @Override
    public String linkJiraSite(String normalisedSiteUrl) {
        WorkspaceCatalog catalog = catalogs.getIfAvailable();
        if (catalog == null) {
            log.warn("no Registry: Jira site ownership not checked");
            return readCloudId(normalisedSiteUrl);
        }
        try {
            return catalog.linkJiraSite(normalisedSiteUrl)
                    .jiraCloudId()
                    .orElseThrow(
                            () -> new JiraSiteLinkRefusedException(JiraSiteLinkRefusedException.Reason.UNREADABLE));
        } catch (BusinessRuleException failure) {
            throw new JiraSiteLinkRefusedException(
                    "MSG153".equals(failure.getCode())
                            ? JiraSiteLinkRefusedException.Reason.LINKED_ELSEWHERE
                            : JiraSiteLinkRefusedException.Reason.UNREADABLE);
        } catch (WorkspaceCatalog.JiraSiteLinkRefusedException failure) {
            throw new JiraSiteLinkRefusedException(JiraSiteLinkRefusedException.Reason.UNREADABLE);
        }
    }

    @Override
    public String readCloudId(String normalisedSiteUrl) {
        if (JiraSiteRule.normalise(normalisedSiteUrl)
                .filter(site -> site.equals(normalisedSiteUrl))
                .isEmpty()) {
            throw new JiraSiteLinkRefusedException(JiraSiteLinkRefusedException.Reason.UNREADABLE);
        }
        String host = URI.create(normalisedSiteUrl).getHost();
        try {
            ResponseEntity<JsonNode> response = http.get()
                    .uri(URI.create(normalisedSiteUrl + "/_edge/tenant_info"))
                    .accept(MediaType.APPLICATION_JSON)
                    .retrieve()
                    .onStatus(status -> status.value() != 200, (request, answer) -> {
                        throw unreadable(host, answer.getStatusCode().value());
                    })
                    .toEntity(JsonNode.class);
            JsonNode body = response.getBody();
            String cloudId = body == null ? "" : body.path("cloudId").asText("");
            // AC-011.8: only a canonical UUID may become part of the gateway path.
            if (!CLOUD_ID.matcher(cloudId).matches()) {
                throw unreadable(host, response.getStatusCode().value());
            }
            return cloudId.toLowerCase(Locale.ROOT);
        } catch (RestClientException e) {
            // No response (0), or a response that cannot be decoded. Never retain the body or cause.
            throw unreadable(host, 0);
        }
    }

    private static JiraSiteLinkRefusedException unreadable(String host, int status) {
        log.warn("Jira tenant information unreadable: host={}, status={}", host, status);
        return new JiraSiteLinkRefusedException(JiraSiteLinkRefusedException.Reason.UNREADABLE);
    }
}
