package vn.tsolve.identity.mock;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class MockCompanyDomainFallbackTest {

    @Test
    void returnsConfiguredCompanyDomain() {
        var properties = new MockIdentityProperties("admin@acme.test", UUID.randomUUID(), "acme.test");

        assertThat(new MockCompanyDomainFallback(properties).companyDomain()).isEqualTo("acme.test");
    }
}
