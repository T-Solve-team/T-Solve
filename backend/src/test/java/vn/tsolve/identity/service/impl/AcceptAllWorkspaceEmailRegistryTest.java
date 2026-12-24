package vn.tsolve.identity.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class AcceptAllWorkspaceEmailRegistryTest {

    @Test
    void claimsEveryEmailAndReleasesWithoutError() {
        var registry = new AcceptAllWorkspaceEmailRegistry();
        UUID workspaceId = UUID.randomUUID();

        assertThat(registry.claim(workspaceId, "alice@acme.test")).isTrue();
        assertThatCode(() -> registry.release(workspaceId, "alice@acme.test")).doesNotThrowAnyException();
    }
}
