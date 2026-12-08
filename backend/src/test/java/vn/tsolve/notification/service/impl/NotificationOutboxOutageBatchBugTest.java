package vn.tsolve.notification.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.identity.account.service.AccountLookupService;
import vn.tsolve.notification.dto.NotificationStored;
import vn.tsolve.notification.dto.NotificationTarget;
import vn.tsolve.notification.dto.NotificationTargetType;
import vn.tsolve.notification.dto.NotificationType;
import vn.tsolve.notification.entity.Notification;
import vn.tsolve.notification.repository.NotificationRepository;
import vn.tsolve.platform.service.WorkspaceCatalog;
import vn.tsolve.tracker.service.JiraServiceAccount;
import vn.tsolve.worker.exception.EmailOutboxUnavailableException;
import vn.tsolve.worker.service.EmailOutboxService;

/**
 * BUG-226: a batch Reject / Request Changes calls notify once per ticket. With the Jobs database down, every call used
 * to make its own outbox attempt on the request thread; the writes of one committed transaction now stop at the first.
 */
@ExtendWith(OutputCaptureExtension.class)
class NotificationOutboxOutageBatchBugTest {

    private static final UUID WORKSPACE = UUID.randomUUID();
    private static final String ADDRESS = "writer@example.test";

    private final TenantContext tenant = mock(TenantContext.class);
    private final AccountLookupService accounts = mock(AccountLookupService.class);
    private final NotificationRepository repository = mock(NotificationRepository.class);
    private final PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final EmailOutboxService outbox = mock(EmailOutboxService.class);
    private final NotificationServiceImpl service =
            new NotificationServiceImpl(tenant, accounts, repository, transactions, events);

    @AfterEach
    void clearTransaction() {
        TransactionSynchronizationManager.clear();
    }

    private void wire() {
        var outboxes = new StaticListableBeanFactory();
        outboxes.addBean("outbox", outbox);
        var enqueuer = new NotificationEmailEnqueuer(
                outboxes.getBeanProvider(EmailOutboxService.class),
                tenant,
                accounts,
                new StaticListableBeanFactory().getBeanProvider(WorkspaceCatalog.class),
                mock(JiraServiceAccount.class),
                transactions,
                "https://{slug}.tsolve.test");
        doAnswer(call -> {
                    enqueuer.onStored(call.getArgument(0, NotificationStored.class));
                    return null;
                })
                .when(events)
                .publishEvent(any(NotificationStored.class));
        when(tenant.currentWorkspaceId()).thenReturn(Optional.of(WORKSPACE));
        doAnswer(call -> {
                    call.getArgument(1, Runnable.class).run();
                    return null;
                })
                .when(tenant)
                .runIn(any(UUID.class), any(Runnable.class));
        when(accounts.findActive(any()))
                .thenAnswer(call -> Optional.of(new TSolveUser(call.getArgument(0), ADDRESS, "Linh", Set.of())));
        when(transactions.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        when(repository.insert(any(), any(), any(), any(), any())).thenAnswer(call -> {
            NotificationTarget target = call.getArgument(2);
            return Optional.of(new Notification(
                    UUID.randomUUID(),
                    call.getArgument(0),
                    call.getArgument(1),
                    target,
                    "Private reason",
                    null,
                    Instant.now()));
        });
    }

    private void commitAfterNotifying(int count) {
        TransactionSynchronizationManager.initSynchronization();
        TransactionSynchronizationManager.setActualTransactionActive(true);
        for (int i = 0; i < count; i++) {
            var target = new NotificationTarget(
                    NotificationTargetType.SOLUTION,
                    UUID.randomUUID().toString(),
                    "Private title",
                    "SRC-1",
                    null,
                    null);
            service.notify(
                    Set.of(UUID.randomUUID()), NotificationType.SOLUTION_REJECTED, target, "Private reason", null);
        }
        var callbacks = TransactionSynchronizationManager.getSynchronizations();
        assertThat(callbacks).hasSize(count);
        callbacks.forEach(callback -> callback.afterCompletion(TransactionSynchronization.STATUS_COMMITTED));
        TransactionSynchronizationManager.clear();
    }

    @Test
    void AC_005_6_BUG_226_aBatchMakesOneOutboxAttemptWhenTheOutboxIsDownAndTheNextRequestTriesAgain(
            CapturedOutput output) {
        wire();
        when(outbox.queue(any())).thenThrow(new EmailOutboxUnavailableException());

        commitAfterNotifying(5);

        verify(outbox, times(1)).queue(any());
        verify(repository, times(5)).insert(any(), any(), any(), any(), any());
        assertThat(output.getAll()
                        .lines()
                        .filter(line -> line.contains("the email outbox is unavailable"))
                        .count())
                .isEqualTo(1);
        assertThat(output.getAll()).contains("5").doesNotContain(ADDRESS, "Private");

        commitAfterNotifying(2);

        verify(outbox, times(2)).queue(any());
    }

    @Test
    void AC_005_6_BUG_226_aBatchWithAHealthyOutboxQueuesEveryEmail() {
        wire();
        when(outbox.queue(any())).thenReturn(UUID.randomUUID());

        commitAfterNotifying(3);

        verify(outbox, times(3)).queue(any());
        verify(events, times(3)).publishEvent(any(NotificationStored.class));
    }
}
