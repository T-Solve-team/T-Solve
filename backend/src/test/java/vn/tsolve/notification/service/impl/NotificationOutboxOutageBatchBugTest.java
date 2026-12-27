package vn.tsolve.notification.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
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
import vn.tsolve.worker.dto.OutboundEmail;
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
    private final WorkspaceCatalog catalog = mock(WorkspaceCatalog.class);
    private final JiraServiceAccount jira = mock(JiraServiceAccount.class);
    private final EmailOutboxService outbox = mock(EmailOutboxService.class);
    private final NotificationServiceImpl service =
            new NotificationServiceImpl(tenant, accounts, repository, transactions, events);

    @AfterEach
    void clearTransaction() {
        TransactionSynchronizationManager.clear();
    }

    private void wire() {
        var beans = new StaticListableBeanFactory();
        beans.addBean("outbox", outbox);
        beans.addBean("catalog", catalog);
        var enqueuer = new NotificationEmailEnqueuer(
                beans.getBeanProvider(EmailOutboxService.class),
                tenant,
                accounts,
                beans.getBeanProvider(WorkspaceCatalog.class),
                jira,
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
        commitAfterNotifying(count, UUID::randomUUID);
    }

    private void commitAfterNotifying(int count, Supplier<UUID> writer) {
        TransactionSynchronizationManager.initSynchronization();
        TransactionSynchronizationManager.setActualTransactionActive(true);
        for (int i = 0; i < count; i++) {
            var target = new NotificationTarget(
                    NotificationTargetType.SOLUTION,
                    UUID.randomUUID().toString(),
                    "Private title",
                    "SRC-" + (i + 1),
                    null,
                    null);
            service.notify(Set.of(writer.get()), NotificationType.SOLUTION_REJECTED, target, "Private reason", null);
        }
        var callbacks = TransactionSynchronizationManager.getSynchronizations();
        assertThat(callbacks).hasSize(1);
        callbacks.forEach(callback -> callback.afterCompletion(TransactionSynchronization.STATUS_COMMITTED));
        TransactionSynchronizationManager.clear();
    }

    @Test
    void storesAndQueuesABulkRejectInOneBatch_BUG_654() {
        wire();
        UUID writer = UUID.randomUUID();

        commitAfterNotifying(100, () -> writer);

        verify(repository, times(100)).insert(eq(writer), any(), any(), any(), any());
        ArgumentCaptor<List<OutboundEmail>> emails = ArgumentCaptor.captor();
        verify(outbox).queueAll(emails.capture());
        assertThat(emails.getValue()).hasSize(100);
        verify(outbox, never()).queue(any());
        verify(tenant, times(2)).runIn(eq(WORKSPACE), any(Runnable.class));
        verify(transactions, times(2)).getTransaction(any());
        verify(catalog).findById(WORKSPACE);
        verify(jira).current();
        verify(accounts, times(2)).findActive(writer);
        var stored = ArgumentCaptor.forClass(NotificationStored.class);
        verify(events).publishEvent(stored.capture());
        assertThat(stored.getValue().entries())
                .extracting(entry -> entry.target().key())
                .containsExactlyElementsOf(
                        IntStream.rangeClosed(1, 100).mapToObj(i -> "SRC-" + i).toList());
        var phases = inOrder(accounts, transactions, events);
        phases.verify(accounts).findActive(writer);
        phases.verify(transactions).commit(any());
        phases.verify(events).publishEvent(any(NotificationStored.class));
        phases.verify(accounts).findActive(writer);
    }

    @Test
    void fallsBackPerCallAfterABatchWriteFails_BUG_654(CapturedOutput output) {
        wire();
        doThrow(new IllegalStateException("Private failure"))
                .when(repository)
                .insert(any(), any(), argThat(target -> "SRC-2".equals(target.key())), any(), any());

        commitAfterNotifying(3);

        verify(transactions, times(2)).rollback(any());
        verify(transactions, times(4)).commit(any());
        var stored = ArgumentCaptor.forClass(NotificationStored.class);
        verify(events, times(2)).publishEvent(stored.capture());
        assertThat(stored.getAllValues())
                .flatExtracting(NotificationStored::entries)
                .extracting(entry -> entry.target().key())
                .containsExactly("SRC-1", "SRC-3");
        var emails = ArgumentCaptor.forClass(OutboundEmail.class);
        verify(outbox, times(2)).queue(emails.capture());
        assertThat(emails.getAllValues())
                .extracting(OutboundEmail::subject)
                .containsExactly("[SRC-1] Your ticket was rejected", "[SRC-3] Your ticket was rejected");
        assertThat(output.getAll())
                .containsOnlyOnce("Notification processing failed")
                .doesNotContain("Private");
    }

    @Test
    void doesNotRetryCommittedWritesWhenAListenerFails_BUG_654() {
        wire();
        doThrow(new IllegalStateException()).when(events).publishEvent(any(NotificationStored.class));

        commitAfterNotifying(3);

        verify(repository, times(3)).insert(any(), any(), any(), any(), any());
        verify(events).publishEvent(any(NotificationStored.class));
    }

    @Test
    void retriesAFailedEmailAccountLookupOnTheNextEntry_BUG_654() {
        wire();
        UUID writer = UUID.randomUUID();
        var active = Optional.of(new TSolveUser(writer, ADDRESS, "Linh", Set.of()));
        when(accounts.findActive(writer))
                .thenReturn(active)
                .thenThrow(new IllegalStateException())
                .thenReturn(active);

        commitAfterNotifying(3, () -> writer);

        verify(accounts, times(3)).findActive(writer);
        ArgumentCaptor<List<OutboundEmail>> emails = ArgumentCaptor.captor();
        verify(outbox).queueAll(emails.capture());
        assertThat(emails.getValue())
                .extracting(OutboundEmail::subject)
                .containsExactly("[SRC-2] Your ticket was rejected", "[SRC-3] Your ticket was rejected");
    }

    @Test
    void keepsWorkspacesSeparateDuringOneOutage_BUG_654(CapturedOutput output) {
        wire();
        UUID other = UUID.randomUUID();
        when(tenant.currentWorkspaceId())
                .thenReturn(Optional.of(WORKSPACE))
                .thenReturn(Optional.of(other))
                .thenReturn(Optional.of(WORKSPACE));
        doThrow(new EmailOutboxUnavailableException()).when(outbox).queueAll(any());

        commitAfterNotifying(3);

        var stored = ArgumentCaptor.forClass(NotificationStored.class);
        verify(events, times(2)).publishEvent(stored.capture());
        assertThat(stored.getAllValues())
                .extracting(NotificationStored::workspaceId)
                .containsExactly(WORKSPACE, other);
        assertThat(stored.getAllValues().getFirst().entries())
                .extracting(entry -> entry.target().key())
                .containsExactly("SRC-1", "SRC-3");
        assertThat(stored.getAllValues().getLast().entries())
                .extracting(entry -> entry.target().key())
                .containsExactly("SRC-2");
        verify(outbox).queueAll(any());
        verify(outbox, never()).queue(any());
        assertThat(output.getAll())
                .containsOnlyOnce("the email outbox is unavailable")
                .contains("not queued: 3");
    }

    @Test
    void AC_005_6_BUG_226_aBatchMakesOneOutboxAttemptWhenTheOutboxIsDownAndTheNextRequestTriesAgain(
            CapturedOutput output) {
        wire();
        doThrow(new EmailOutboxUnavailableException()).when(outbox).queueAll(any());

        commitAfterNotifying(5);

        verify(outbox).queueAll(any());
        verify(outbox, never()).queue(any());
        verify(repository, times(5)).insert(any(), any(), any(), any(), any());
        assertThat(output.getAll()
                        .lines()
                        .filter(line -> line.contains("the email outbox is unavailable"))
                        .count())
                .isEqualTo(1);
        assertThat(output.getAll()).contains("not queued: 5").doesNotContain(ADDRESS, "Private");

        commitAfterNotifying(2);

        verify(outbox, times(2)).queueAll(any());
        verify(outbox, never()).queue(any());
    }

    @Test
    void AC_005_6_BUG_226_aBatchWithAHealthyOutboxQueuesEveryEmail() {
        wire();

        commitAfterNotifying(3);

        verify(outbox).queueAll(argThat(emails -> emails.size() == 3));
        verify(outbox, never()).queue(any());
        verify(events).publishEvent(any(NotificationStored.class));
    }
}
