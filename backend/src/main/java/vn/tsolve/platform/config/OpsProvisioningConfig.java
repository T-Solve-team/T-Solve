package vn.tsolve.platform.config;

import org.springframework.beans.factory.BeanFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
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

/**
 * Wires provisioning for the {@code ops} runner (AC-013.13): the owner-credential database provisioner and the service,
 * over the Registry beans the profile already starts with (no second Registry pool).
 */
@Configuration(proxyBeanMethods = false)
@Profile("ops")
public class OpsProvisioningConfig {

    @Bean
    TenantDatabaseProvisioner tenantDatabaseProvisioner(
            @Value("${tsolve.tenant-db.host}") String host,
            @Value("${tsolve.tenant-db.port}") int port,
            @Value("${tsolve.tenant-db.owner-user:}") String ownerUser,
            @Value("${tsolve.tenant-db.owner-password:}") String ownerPassword,
            @Value("${tsolve.tenant-db.template}") String template,
            @Value("${tsolve.tenant-db.name-prefix}") String namePrefix) {
        return new TenantDatabaseProvisioner(host, port, ownerUser, ownerPassword, template, namePrefix);
    }

    /** The Registry transaction manager and the pool registry are not autowire candidates, so they are read by name. */
    @Bean
    WorkspaceProvisioningService workspaceProvisioningService(
            TenantDatabaseProvisioner dbProvisioner,
            TenantMigrator migrator,
            RegistryRepository registry,
            PasswordCipher cipher,
            WorkspaceSignInProvisioner signInProvisioner,
            FirstAdminCreator firstAdminCreator,
            InvitationJobQueue invitationJobQueue,
            TenantContext tenantContext,
            ApplicationEventPublisher events,
            BeanFactory beans) {
        return new WorkspaceProvisioningService(
                dbProvisioner,
                migrator,
                registry,
                cipher,
                beans.getBean("tenantDataSources", TenantPoolRegistry.class),
                signInProvisioner,
                firstAdminCreator,
                invitationJobQueue,
                tenantContext,
                beans.getBean("registryTransactionManager", PlatformTransactionManager.class),
                events);
    }
}
