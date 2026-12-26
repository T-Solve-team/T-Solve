package vn.tsolve.identity.keycloak;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

/** The staging realm files build the staging Google identity providers; a reset must not lose the account chooser. */
class StagingRealmFilesTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    @Test
    void keepsStagingSignInLinksNeutral_AC_001_67_BUG_655() throws IOException {
        Path infra = Path.of("../infra");
        JsonNode realm = JSON.readTree(
                infra.resolve("keycloak/staging/realm-tsolve.json").toFile());
        String neutralUrl = "https://${TSOLVE_DOMAIN}/";
        assertThat(realm.path("clients")).anySatisfy(client -> {
            assertThat(client.path("clientId").asText()).isEqualTo("tsolve-web");
            assertThat(client.path("baseUrl").asText()).isEqualTo(neutralUrl);
        });

        Object config = new Yaml().load(Files.readString(infra.resolve("compose.staging.yml")));
        JsonNode compose = JSON.valueToTree(config);
        assertThat(compose.at("/services/keycloak/environment/TSOLVE_WEB_BASE_URL")
                        .asText())
                .isEqualTo(neutralUrl);
    }

    @Test
    @DisplayName("AC-001.80 the staging tsolve-ops realm has the confidential grafana client for the deployed base")
    void stagingOpsRealmHasTheGrafanaClient_AC_001_80() throws IOException {
        Path path = Path.of("../infra/keycloak/staging/realm-tsolve-ops.json")
                .toAbsolutePath()
                .normalize();
        JsonNode grafana = null;
        for (JsonNode client : JSON.readTree(path.toFile()).path("clients")) {
            if ("grafana".equals(client.path("clientId").asText())) {
                grafana = client;
            }
        }
        assertThat(grafana)
                .as("the staging realm tsolve-ops has the client grafana")
                .isNotNull();
        assertThat(grafana.path("publicClient").asBoolean(true)).isFalse();
        assertThat(grafana.path("clientAuthenticatorType").asText()).isEqualTo("client-secret");
        assertThat(grafana.path("secret").asText()).isEqualTo("${GRAFANA_OIDC_CLIENT_SECRET}");
        assertThat(grafana.path("standardFlowEnabled").asBoolean()).isTrue();
        assertThat(grafana.path("implicitFlowEnabled").asBoolean(true)).isFalse();
        assertThat(grafana.path("directAccessGrantsEnabled").asBoolean(true)).isFalse();
        assertThat(grafana.path("serviceAccountsEnabled").asBoolean(true)).isFalse();
        assertThat(grafana.path("attributes").path("pkce.code.challenge.method").asText())
                .isEqualTo("S256");
        assertThat(grafana.path("redirectUris")).hasSize(1);
        assertThat(grafana.path("redirectUris").get(0).asText())
                .isEqualTo("https://grafana.${TSOLVE_DOMAIN}/login/generic_oauth");
        assertThat(grafana.path("defaultClientScopes").toString()).contains("email");
    }

    @Test
    @DisplayName("BUG-322 the staging Google identity providers keep prompt=select_account")
    void stagingGoogleIdpsAskForTheAccountChooser_BUG_322() throws IOException {
        for (String file : new String[] {"realm-tsolve.json", "realm-tsolve-ops.json"}) {
            Path path =
                    Path.of("../infra/keycloak/staging", file).toAbsolutePath().normalize();
            JsonNode providers = JSON.readTree(path.toFile()).path("identityProviders");

            int google = 0;
            for (JsonNode idp : providers) {
                if ("google".equals(idp.path("providerId").asText())) {
                    google++;
                    assertThat(idp.path("config").path("prompt").asText())
                            .as("%s %s", file, idp.path("alias").asText())
                            .isEqualTo("select_account");
                }
            }
            assertThat(google).as("%s has a Google identity provider", file).isPositive();
        }
    }
}
