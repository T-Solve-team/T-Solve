package vn.tsolve.workspace;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import vn.tsolve.identity.service.CompanyDomainFallback;

/** creation-options needs a company domain (AC-019.8, AC-021.5); shared so that both ITs use one Spring context. */
@TestConfiguration(proxyBeanMethods = false)
class CompanyDomainConfiguration {
    @Bean
    CompanyDomainFallback companyDomainFallback() {
        return () -> "acme.test";
    }
}
