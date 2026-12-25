package vn.tsolve.platform.config;

import jakarta.annotation.PreDestroy;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.common.tenant.TenantMetrics;
import vn.tsolve.platform.dto.WorkspaceSummary;
import vn.tsolve.platform.service.WorkspaceCatalog;

/** Connects {@link TenantMetrics} to {@link WorkspaceCatalog} at startup when a catalog bean is present. */
@Configuration(proxyBeanMethods = false)
public class TenantMetricsInstaller {

    private final TenantContext tenantContext;

    TenantMetricsInstaller(TenantContext tenantContext) {
        this.tenantContext = tenantContext;
    }

    @Bean
    SmartInitializingSingleton tenantMetricsCatalogWiring(ObjectProvider<WorkspaceCatalog> catalog) {
        return () -> {
            WorkspaceCatalog workspaces = catalog.getIfAvailable();
            if (workspaces != null) {
                TenantMetrics.install(
                        tenantContext, id -> workspaces.findById(id).map(WorkspaceSummary::siteName));
            }
        };
    }

    @PreDestroy
    void resetMetrics() {
        TenantMetrics.uninstall(tenantContext);
    }
}
