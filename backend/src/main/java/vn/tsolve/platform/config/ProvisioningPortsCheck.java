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
 * Platform checks both provisioning ports for ops, seed and Console (AC-013.15). Only ops requires the Operator Audit
 * port at startup (AC-013.31).
 */
@Configuration(proxyBeanMethods = false)
@Profile({"ops", "console", "seed"})
public class ProvisioningPortsCheck {

    @Bean
    SmartInitializingSingleton verifyProvisioningPorts(
            ObjectProvider<FirstAdminCreator> firstAdminCreator,
            ObjectProvider<InvitationJobQueue> invitationJobQueue) {
        return () -> {
            if (firstAdminCreator.getIfAvailable() == null) {
                throw new IllegalStateException("A FirstAdminCreator bean is required to provision Workspaces");
            }
            if (invitationJobQueue.getIfAvailable() == null) {
                throw new IllegalStateException("An InvitationJobQueue bean is required to provision Workspaces");
            }
        };
    }

    @Bean
    @Profile("ops")
    SmartInitializingSingleton verifyOpsAuditPort(ObjectProvider<OperatorAuditTrail> operatorAuditTrail) {
        return () -> {
            if (operatorAuditTrail.getIfAvailable() == null) {
                throw new IllegalStateException(
                        "The 'ops' profile requires an OperatorAuditTrail bean to record its commands");
            }
        };
    }
}
