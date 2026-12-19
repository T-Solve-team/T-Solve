package vn.tsolve.platform.config;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import vn.tsolve.platform.service.FirstAdminCreator;
import vn.tsolve.platform.service.InvitationJobQueue;
import vn.tsolve.platform.service.OperatorAuditTrail;

/**
 * Fails start-up of the {@code ops} profile when a provisioning port (AC-013.15) or the Operator Audit port (AC-013.31)
 * has no bean. The Console profile check belongs to {@code platform-console}.
 */
@Configuration(proxyBeanMethods = false)
@Profile("ops")
public class ProvisioningPortsCheck {

    @Bean
    SmartInitializingSingleton verifyProvisioningPorts(
            ObjectProvider<FirstAdminCreator> firstAdminCreator,
            ObjectProvider<InvitationJobQueue> invitationJobQueue,
            ObjectProvider<OperatorAuditTrail> operatorAuditTrail) {
        return () -> {
            if (firstAdminCreator.getIfAvailable() == null) {
                throw new IllegalStateException(
                        "The 'ops' profile requires a FirstAdminCreator bean to provision Workspaces");
            }
            if (invitationJobQueue.getIfAvailable() == null) {
                throw new IllegalStateException(
                        "The 'ops' profile requires an InvitationJobQueue bean to provision Workspaces");
            }
            if (operatorAuditTrail.getIfAvailable() == null) {
                throw new IllegalStateException(
                        "The 'ops' profile requires an OperatorAuditTrail bean to record its commands");
            }
        };
    }
}
