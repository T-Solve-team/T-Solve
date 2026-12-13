package vn.tsolve.platform.config;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import vn.tsolve.platform.service.FirstAdminCreator;
import vn.tsolve.platform.service.InvitationJobQueue;

/**
 * Fails start-up of the {@code ops} profile when either provisioning port has no bean (AC-013.15). The Console profile
 * check belongs to {@code platform-console}.
 */
@Configuration(proxyBeanMethods = false)
@Profile("ops")
public class ProvisioningPortsCheck {

    @Bean
    SmartInitializingSingleton verifyProvisioningPorts(
            ObjectProvider<FirstAdminCreator> firstAdminCreator,
            ObjectProvider<InvitationJobQueue> invitationJobQueue) {
        return () -> {
            if (firstAdminCreator.getIfAvailable() == null) {
                throw new IllegalStateException(
                        "The 'ops' profile requires a FirstAdminCreator bean to provision Workspaces");
            }
            if (invitationJobQueue.getIfAvailable() == null) {
                throw new IllegalStateException(
                        "The 'ops' profile requires an InvitationJobQueue bean to provision Workspaces");
            }
        };
    }
}
