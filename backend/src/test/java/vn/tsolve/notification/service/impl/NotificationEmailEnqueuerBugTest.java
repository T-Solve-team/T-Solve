package vn.tsolve.notification.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.transaction.PlatformTransactionManager;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.common.tenant.ThreadLocalTenantContext;
import vn.tsolve.identity.account.service.AccountLookupService;
import vn.tsolve.notification.dto.NotificationStored;
import vn.tsolve.notification.dto.NotificationTarget;
import vn.tsolve.notification.dto.NotificationTargetType;
import vn.tsolve.notification.dto.NotificationType;
import vn.tsolve.platform.service.WorkspaceCatalog;
import vn.tsolve.tracker.service.JiraServiceAccount;
import vn.tsolve.worker.exception.EmailOutboxUnavailableException;
import vn.tsolve.worker.exception.InvalidOutboundEmailException;
import vn.tsolve.worker.service.EmailOutboxService;

/**
 * The BUG-341 regressions of the retired review enqueuer, on the notification path: when no Workspace can be bound or
 * the outbox refuses an email, the log names the notification and says why, never the address or the mail.
 */
@ExtendWith(OutputCaptureExtension.class)
class NotificationEmailEnqueuerBugTest {

    private static final String ADDRESS = "writer@example.test";

    private final TenantContext tenant = mock(TenantContext.class);
    private final AccountLookupService accounts = mock(AccountLookupService.class);
    private final EmailOutboxService outbox = mock(EmailOutboxService.class);

    private NotificationEmailEnqueuer enqueuer() {
        return enqueuer(tenant);
    }

    private NotificationEmailEnqueuer enqueuer(TenantContext tenant) {
        var outboxes = new StaticListableBeanFactory();
        outboxes.addBean("outbox", outbox);
        return new NotificationEmailEnqueuer(
                outboxes.getBeanProvider(EmailOutboxService.class),
                tenant,
                accounts,
                new StaticListableBeanFactory().getBeanProvider(WorkspaceCatalog.class),
                mock(JiraServiceAccount.class),
                mock(PlatformTransactionManager.class),
                "https://{slug}.tsolve.test");
    }

    private static NotificationStored stored(UUID notificationId) {
        var target = new NotificationTarget(
                NotificationTargetType.SOLUTION, UUID.randomUUID().toString(), "Private title", "SRC-1", "SRC-1", null);
        return new NotificationStored(
                UUID.randomUUID(),
                List.of(new NotificationStored.Entry(
                        notificationId,
                        UUID.randomUUID(),
                        NotificationType.SOLUTION_REJECTED,
                        target,
                        "Private reason",
                        Instant.now())));
    }

    @Test
    void AC_005_6_BUG_341_namesTheNotificationWhenTheOutboxRejectsTheEmail(CapturedOutput output) {
        doAnswer(call -> {
                    ((Runnable) call.getArgument(1)).run();
                    return null;
                })
                .when(tenant)
                .runIn(any(UUID.class), any(Runnable.class));
        when(accounts.findActive(any()))
                .thenReturn(Optional.of(new TSolveUser(UUID.randomUUID(), ADDRESS, "Linh", Set.of())));
        when(outbox.queue(any())).thenThrow(new InvalidOutboundEmailException());
        var id = UUID.randomUUID();

        enqueuer().onStored(stored(id));

        assertThat(output.getAll())
                .contains("Notification email not queued", "SOLUTION_REJECTED", id.toString())
                .doesNotContain(ADDRESS, "Private title", "Private reason");
    }

    @Test
    void AC_005_6_BUG_341_logsTheNotificationAndQueuesNothingWhenNoWorkspaceCanBeBound(CapturedOutput output) {
        doThrow(new IllegalStateException(ADDRESS + " no Workspace"))
                .when(tenant)
                .runIn(any(UUID.class), any(Runnable.class));
        var id = UUID.randomUUID();

        enqueuer().onStored(stored(id));

        verifyNoInteractions(outbox, accounts);
        assertThat(output.getAll())
                .contains("Notification email not queued", "SOLUTION_REJECTED", id.toString())
                .doesNotContain(ADDRESS, "no Workspace", "Private title", "Private reason");
        verify(tenant).runIn(any(UUID.class), any(Runnable.class));
    }

    private static NotificationStored storedIn(UUID workspaceId, int count) {
        var target = new NotificationTarget(
                NotificationTargetType.SOLUTION, UUID.randomUUID().toString(), "Private title", "SRC-1", "SRC-1", null);
        return new NotificationStored(
                workspaceId,
                IntStream.range(0, count)
                        .mapToObj(i -> new NotificationStored.Entry(
                                UUID.randomUUID(),
                                UUID.randomUUID(),
                                NotificationType.SOLUTION_REJECTED,
                                target,
                                "Private reason",
                                Instant.now()))
                        .toList());
    }

    private void runInlineWithAnActiveAccount() {
        doAnswer(call -> {
                    ((Runnable) call.getArgument(1)).run();
                    return null;
                })
                .when(tenant)
                .runIn(any(UUID.class), any(Runnable.class));
        when(accounts.findActive(any()))
                .thenReturn(Optional.of(new TSolveUser(UUID.randomUUID(), ADDRESS, "Linh", Set.of())));
    }

    /** BUG-164: the sender's thread has no Workspace bound; the email is queued in the event's own Workspace. */
    @Test
    void AC_007_2_BUG_164_queuesInTheEventWorkspaceOnAnUnboundThreadAndLeavesItUnbound() {
        var real = new ThreadLocalTenantContext(id -> true);
        var workspaceId = UUID.randomUUID();
        when(accounts.findActive(any()))
                .thenReturn(Optional.of(new TSolveUser(UUID.randomUUID(), ADDRESS, "Linh", Set.of())));
        when(outbox.queue(any())).thenAnswer(call -> {
            assertThat(real.currentWorkspaceId()).contains(workspaceId);
            return UUID.randomUUID();
        });

        enqueuer(real).onStored(storedIn(workspaceId, 1));

        verify(outbox).queue(any());
        assertThat(real.currentWorkspaceId()).isEmpty();
    }

    /** BUG-164: another Workspace bound on the thread is never reused; nothing is queued in it. */
    @Test
    void AC_007_2_BUG_164_neverQueuesInAnotherWorkspaceBoundOnTheThread(CapturedOutput output) {
        var real = new ThreadLocalTenantContext(id -> true);
        var event = storedIn(UUID.randomUUID(), 1);

        real.runIn(UUID.randomUUID(), () -> enqueuer(real).onStored(event));

        verifyNoInteractions(outbox, accounts);
        assertThat(output.getAll()).contains("Notification email not queued", "SOLUTION_REJECTED");
    }

    /** BUG-164 and BUG-226: a Jobs outage stops the loop at the first email and logs the rest once. */
    @Test
    void AC_005_6_BUG_164_BUG_226_stopsAtTheFirstOutboxOutageWithOneWarning(CapturedOutput output) {
        runInlineWithAnActiveAccount();
        when(outbox.queue(any())).thenThrow(new EmailOutboxUnavailableException());

        enqueuer().onStored(storedIn(UUID.randomUUID(), 3));

        verify(outbox, times(1)).queue(any());
        assertThat(output.getAll()
                        .lines()
                        .filter(line -> line.contains("the email outbox is unavailable"))
                        .count())
                .isEqualTo(1);
        assertThat(output.getAll()).contains("3 of 3").doesNotContain(ADDRESS, "Private");
    }

    /** BUG-226: a per-email rejection is not an outage; the other emails still go out. */
    @Test
    void AC_005_6_BUG_226_continuesAfterAPerEmailFailure() {
        runInlineWithAnActiveAccount();
        when(outbox.queue(any())).thenThrow(new InvalidOutboundEmailException()).thenReturn(UUID.randomUUID());

        enqueuer().onStored(storedIn(UUID.randomUUID(), 2));

        verify(outbox, times(2)).queue(any());
    }
}
