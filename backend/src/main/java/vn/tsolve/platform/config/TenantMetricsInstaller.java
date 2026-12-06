package vn.tsolve.platform.config;

import jakarta.annotation.PreDestroy;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.web.SecurityFilterChain;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.common.tenant.TenantMetrics;
import vn.tsolve.platform.dto.WorkspaceSummary;
import vn.tsolve.platform.service.WorkspaceCatalog;

/**
 * Connects {@link TenantMetrics} to {@link WorkspaceCatalog} at startup when a catalog bean is present, and opens
 * {@code /actuator/prometheus} for private-network scraping (blocked at Caddy for all public hosts, AC-016.8).
 */
@Configuration(proxyBeanMethods = false)
public class TenantMetricsInstaller {

    @Bean
    SmartInitializingSingleton tenantMetricsCatalogWiring(
            TenantContext tenantContext, ObjectProvider<WorkspaceCatalog> catalog) {
        return () -> {
            WorkspaceCatalog workspaces = catalog.getIfAvailable();
            if (workspaces != null) {
                TenantMetrics.install(
                        tenantContext, id -> workspaces.findById(id).map(WorkspaceSummary::siteName));
            }
        };
    }

    @Bean
    @Order(Ordered.HIGHEST_PRECEDENCE + 20)
    @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
    SecurityFilterChain prometheusActuatorSecurityChain(HttpSecurity http) throws Exception {
        return http.securityMatcher("/actuator/prometheus")
                .authorizeHttpRequests(requests -> requests.anyRequest().permitAll())
                .csrf(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .requestCache(AbstractHttpConfigurer::disable)
                .build();
    }

    @PreDestroy
    void resetMetrics() {
        TenantMetrics.reset();
    }
}
