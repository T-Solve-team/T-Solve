package vn.tsolve.notification.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.identity.account.service.AccountLookupService;
import vn.tsolve.notification.dto.NotificationTarget;
import vn.tsolve.notification.dto.NotificationTargetType;
import vn.tsolve.notification.dto.NotificationType;
import vn.tsolve.notification.repository.NotificationRepository;

class NotificationServiceImplTest {

    private static final UUID WORKSPACE = UUID.randomUUID();
    private static final UUID RECIPIENT = UUID.randomUUID();
    private static final String TARGET_ID = UUID.randomUUID().toString();
    private static final NotificationType TYPE = NotificationType.SOLUTION_REJECTED;

    private final TenantContext tenant = mock(TenantContext.class);
    private final AccountLookupService accounts = mock(AccountLookupService.class);
    private final NotificationRepository repository = mock(NotificationRepository.class);
    private final PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final NotificationServiceImpl service =
            new NotificationServiceImpl(tenant, accounts, repository, transactions, events);

    @Test
    void AC_001_5_rejectsInvalidInputsBeforeWriteForNonemptyRecipients() {
        when(tenant.currentWorkspaceId()).thenReturn(Optional.empty());
        assertInvalid(TYPE, target("Title"), null);

        when(tenant.currentWorkspaceId()).thenReturn(Optional.of(WORKSPACE));
        assertInvalid(null, target("Title"), null);
        assertInvalid(TYPE, null, null);
        assertInvalid(TYPE, new NotificationTarget(null, TARGET_ID, "Title", null, null, null), null);
        assertInvalid(
                TYPE, new NotificationTarget(NotificationTargetType.SOLUTION, null, "Title", null, null, null), null);
        assertInvalid(
                TYPE, new NotificationTarget(NotificationTargetType.SOLUTION, " ", "Title", null, null, null), null);
        assertInvalid(TYPE, target(null), null);
        assertInvalid(TYPE, target(" \t"), null);
        assertInvalid(TYPE, target("Title"), "🚀".repeat(1001));
        verifyNoInteractions(accounts, repository, transactions, events);
    }

    @Test
    void AC_001_6_containsAndRedactsPostCommitFailure() {
        prepareWrite();
        when(repository.insert(eq(RECIPIENT), eq(TYPE), any(), eq("private text"), eq("private event")))
                .thenThrow(new IllegalStateException("private database message"));
        var logger = (Logger) LoggerFactory.getLogger(NotificationServiceImpl.class);
        var captured = new ListAppender<ILoggingEvent>();
        captured.start();
        logger.addAppender(captured);
        TransactionSynchronizationManager.initSynchronization();
        TransactionSynchronizationManager.setActualTransactionActive(true);
        try {
            service.notify(Set.of(RECIPIENT), TYPE, target("private title"), "private text", "private event");
            verifyNoInteractions(repository, transactions, events);
            var callbacks = TransactionSynchronizationManager.getSynchronizations();
            assertThat(callbacks).hasSize(1);
            assertThatCode(() -> callbacks.getFirst().afterCompletion(TransactionSynchronization.STATUS_COMMITTED))
                    .doesNotThrowAnyException();
            assertThat(captured.list).singleElement().satisfies(log -> {
                assertThat(log.getArgumentArray()).containsExactly(TYPE, TARGET_ID, 1);
                assertThat(log.getFormattedMessage())
                        .doesNotContain("private", RECIPIENT.toString(), WORKSPACE.toString());
                assertThat(log.getThrowableProxy()).isNull();
            });
            verifyNoInteractions(events);
        } finally {
            TransactionSynchronizationManager.clear();
            logger.detachAppender(captured);
            captured.stop();
        }
    }

    @Test
    void AC_001_7_emptySetReturnsWithoutValidatingInvalidArgumentsOrWriting() {
        assertThatCode(() -> service.notify(Set.of(), null, null, "x".repeat(1001), null))
                .doesNotThrowAnyException();
        verifyNoInteractions(tenant, accounts, repository, transactions, events);
    }

    @Test
    void AC_001_8_truncatesUnicodeTitleWithEllipsis() {
        prepareWrite();
        String atLimit = "🚀".repeat(255);
        String text = "🚀".repeat(1000);
        service.notify(Set.of(RECIPIENT), TYPE, target(atLimit), text, null);
        service.notify(Set.of(RECIPIENT), TYPE, target(atLimit + "x"), text, null);

        var targets = ArgumentCaptor.forClass(NotificationTarget.class);
        verify(repository, times(2)).insert(eq(RECIPIENT), eq(TYPE), targets.capture(), eq(text), isNull());
        assertThat(targets.getAllValues())
                .extracting(NotificationTarget::title)
                .containsExactly(atLimit, "🚀".repeat(254) + "…");
    }

    private void prepareWrite() {
        when(tenant.currentWorkspaceId()).thenReturn(Optional.of(WORKSPACE));
        doAnswer(call -> {
                    call.getArgument(1, Runnable.class).run();
                    return null;
                })
                .when(tenant)
                .runIn(eq(WORKSPACE), any(Runnable.class));
        when(accounts.findActive(RECIPIENT))
                .thenReturn(Optional.of(new TSolveUser(RECIPIENT, "recipient@example.test", "Recipient", Set.of())));
        when(transactions.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
    }

    private void assertInvalid(NotificationType type, NotificationTarget target, String text) {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> service.notify(Set.of(RECIPIENT), type, target, text, null));
    }

    private static NotificationTarget target(String title) {
        return new NotificationTarget(NotificationTargetType.SOLUTION, TARGET_ID, title, null, null, null);
    }
}
