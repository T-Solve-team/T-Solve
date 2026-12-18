package vn.tsolve.identity.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.platform.config.ProvisioningPortsCheck;
import vn.tsolve.platform.service.FirstAdminCreator;
import vn.tsolve.platform.service.InvitationJobQueue;
import vn.tsolve.platform.service.OperatorAuditTrail;

/**
 * Task 14a (KAN-247): AC-010.8, the real {@link AccountFirstAdminCreator} is the {@link FirstAdminCreator} the
 * {@code ops} profile needs. A pinning test: it is green before the feature exists, because the stub is already a bean.
 */
class AccountFirstAdminCreatorOpsProfileTest {

    @Test
    @DisplayName("AC-010.8 the ops profile starts with AccountFirstAdminCreator as its FirstAdminCreator")
    void opsStartsWithAccountFirstAdminCreator_AC_010_8() {
        new ApplicationContextRunner()
                .withUserConfiguration(ProvisioningPortsCheck.class, AccountFirstAdminCreator.class)
                .withBean(TenantScope.class, () -> mock(TenantScope.class))
                .withBean(AccountRepository.class, () -> mock(AccountRepository.class))
                .withBean(AccountRoleRepository.class, () -> mock(AccountRoleRepository.class))
                .withBean(InvitationJobQueue.class, () -> mock(InvitationJobQueue.class))
                .withBean(OperatorAuditTrail.class, () -> mock(OperatorAuditTrail.class))
                .withPropertyValues("spring.profiles.active=ops")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getBean(FirstAdminCreator.class)).isInstanceOf(AccountFirstAdminCreator.class);
                });
    }
}
