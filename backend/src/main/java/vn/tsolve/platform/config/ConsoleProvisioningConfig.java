package vn.tsolve.platform.config;

import org.springframework.beans.factory.BeanFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;
import org.springframework.context.annotation.Profile;
import org.springframework.transaction.PlatformTransactionManager;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.identity.signin.port.WorkspaceSignInProvisioner;
import vn.tsolve.platform.registry.PasswordCipher;
import vn.tsolve.platform.registry.RegistryRepository;
import vn.tsolve.platform.registry.TenantPoolRegistry;
import vn.tsolve.platform.service.FirstAdminCreator;
import vn.tsolve.platform.service.InvitationJobQueue;
import vn.tsolve.platform.service.impl.WorkspaceProvisioningService;
import vn.tsolve.platform.tenantdb.TenantDatabaseProvisioner;
import vn.tsolve.platform.tenantdb.TenantMigrator;

/** Status changes need only the Registry. Do not install the ops database owner in the web process. */
@Configuration(proxyBeanMethods = false)
@Profile("!dev & !ops & !worker")
@ConditionalOnExpression("!'${tsolve.registry.url:}'.isBlank()")
public class ConsoleProvisioningConfig {
    @Bean
    WorkspaceProvisioningService workspaceProvisioningService(
            @Lazy TenantDatabaseProvisioner dbProvisioner,
            @Lazy TenantMigrator migrator,
            RegistryRepository registry,
            PasswordCipher cipher,
            @Lazy WorkspaceSignInProvisioner signInProvisioner,
            @Lazy FirstAdminCreator firstAdminCreator,
            @Lazy InvitationJobQueue invitationJobQueue,
            @Lazy TenantContext tenantContext,
            ApplicationEventPublisher events,
            BeanFactory beans) {
        var pools = beans.containsBean("tenantDataSources")
                ? beans.getBean("tenantDataSources", TenantPoolRegistry.class)
                : beans.getBean(TenantPoolRegistry.class);
        return new WorkspaceProvisioningService(
                dbProvisioner,
                migrator,
                registry,
                cipher,
                pools,
                signInProvisioner,
                firstAdminCreator,
                invitationJobQueue,
                tenantContext,
                beans.getBean("registryTransactionManager", PlatformTransactionManager.class),
                events);
    }
}
