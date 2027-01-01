package vn.tsolve.platform.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.net.ServerSocket;
import java.sql.SQLException;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import vn.tsolve.identity.keycloak.KeycloakAdminClient;
import vn.tsolve.identity.keycloak.KeycloakProvisioningProperties;
import vn.tsolve.identity.keycloak.ProvisioningLock;
import vn.tsolve.platform.dto.ProvisioningReason;
import vn.tsolve.platform.dto.ProvisioningStep;
import vn.tsolve.platform.service.ProvisioningProgress;

/** The reason recorded for what the real sign-in classes throw at step 5. */
class ProvisioningReporterTest {

    @Test
    @DisplayName("BUG-835 AC-013.36 Keycloak that does not answer is recorded as KEYCLOAK_NO_ANSWER")
    void keycloakDown_BUG_835() throws IOException {
        int closedPort;
        try (ServerSocket socket = new ServerSocket(0)) {
            closedPort = socket.getLocalPort();
        }
        var client = new KeycloakAdminClient(new KeycloakProvisioningProperties(
                "http://localhost:" + closedPort, "tsolve", "secret", "id", "secret", "http://{slug}.localhost"));

        assertThat(reasonAtSignInSetup(client::readWebClientUris)).isEqualTo(ProvisioningReason.KEYCLOAK_NO_ANSWER);
    }

    @Test
    @DisplayName("BUG-838 AC-013.36 a Registry that is down at the provisioning lock is recorded as DATABASE_WRITE")
    void registryDownAtTheLock_BUG_838() throws SQLException {
        DataSource down = mock(DataSource.class);
        when(down.getConnection()).thenThrow(new SQLException("pool down", "08001"));

        assertThat(reasonAtSignInSetup(() -> new ProvisioningLock(down).runLocked(() -> "never")))
                .isEqualTo(ProvisioningReason.DATABASE_WRITE);
    }

    private static ProvisioningReason reasonAtSignInSetup(Runnable signIn) {
        var reporter = new ProvisioningReporter(UUID.randomUUID(), mock(ProvisioningProgress.class));
        reporter.start(ProvisioningStep.SIGN_IN_SETUP);
        return reporter.reasonFor(catchThrowableOfType(signIn::run, RuntimeException.class));
    }
}
