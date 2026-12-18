package vn.tsolve.notification.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.transaction.PlatformTransactionManager;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.identity.account.service.AccountLookupService;
import vn.tsolve.notification.dto.NotificationStored;
import vn.tsolve.notification.dto.NotificationTarget;
import vn.tsolve.notification.dto.NotificationTargetType;
import vn.tsolve.notification.dto.NotificationType;
import vn.tsolve.platform.service.WorkspaceCatalog;
import vn.tsolve.tracker.service.JiraServiceAccount;
import vn.tsolve.worker.service.EmailOutboxService;

@ExtendWith(OutputCaptureExtension.class)
class NotificationEmailEnqueuerTest {

    @Test
    void AC_005_6_logsOnlyTypeAndIdWhenJobQueueingIsDisabledInTheProcess(CapturedOutput output) {
        var tenant = mock(TenantContext.class);
        doAnswer(call -> {
                    ((Runnable) call.getArgument(1)).run();
                    return null;
                })
                .when(tenant)
                .runIn(any(UUID.class), any(Runnable.class));
        var accounts = mock(AccountLookupService.class);
        var noOutbox = new StaticListableBeanFactory().getBeanProvider(EmailOutboxService.class);
        var catalog = new StaticListableBeanFactory().getBeanProvider(WorkspaceCatalog.class);
        var enqueuer = new NotificationEmailEnqueuer(
                noOutbox,
                tenant,
                accounts,
                catalog,
                mock(JiraServiceAccount.class),
                mock(PlatformTransactionManager.class),
                "https://{slug}.tsolve.test");
        var id = UUID.randomUUID();
        var target = new NotificationTarget(
                NotificationTargetType.SOLUTION, UUID.randomUUID().toString(), "Private title", "SRC-1", null, null);

        enqueuer.onStored(new NotificationStored(
                UUID.randomUUID(),
                List.of(
                        new NotificationStored.Entry(
                                id,
                                UUID.randomUUID(),
                                NotificationType.SOLUTION_REJECTED,
                                target,
                                "Secret",
                                Instant.now()),
                        new NotificationStored.Entry(
                                UUID.randomUUID(),
                                UUID.randomUUID(),
                                NotificationType.SOLUTION_APPROVED,
                                target,
                                null,
                                Instant.now()))));

        assertThat(output.getAll())
                .contains("SOLUTION_REJECTED", id.toString())
                .doesNotContain("Private title", "Secret", "SOLUTION_APPROVED");
        verifyNoInteractions(accounts);
    }
}
