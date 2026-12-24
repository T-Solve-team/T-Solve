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
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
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

    @AfterEach
    void clearTransactionState() {
        TransactionSynchronizationManager.clear();
    }

    @ParameterizedTest
    @MethodSource("invalidInputs")
    void AC_001_5_rejectsInvalidInputsBeforeWriteForNonemptyRecipients(
            Optional<UUID> boundWorkspace,
            NotificationType type,
            NotificationTarget target,
            String text,
            String expectedMessage) {
        when(tenant.currentWorkspaceId()).thenReturn(boundWorkspace);

        assertThatIllegalArgumentException()
                .isThrownBy(() -> service.notify(Set.of(RECIPIENT), type, target, text, null))
                .withMessage(expectedMessage);
        verifyNoInteractions(accounts, repository, transactions, events);
    }

    private static Stream<Arguments> invalidInputs() {
        return Stream.of(
                Arguments.of(
                        Optional.empty(), TYPE, target("Title"), null, "A Workspace must be bound to notify Accounts"),
                Arguments.of(Optional.of(WORKSPACE), null, target("Title"), null, "A notification type is required"),
                Arguments.of(
                        Optional.of(WORKSPACE),
                        TYPE,
                        null,
                        null,
                        "A notification target requires a type, id and title"),
                Arguments.of(
                        Optional.of(WORKSPACE),
                        TYPE,
                        new NotificationTarget(null, TARGET_ID, "Title", null, null, null),
                        null,
                        "A notification target requires a type, id and title"),
                Arguments.of(
                        Optional.of(WORKSPACE),
                        TYPE,
                        new NotificationTarget(NotificationTargetType.SOLUTION, null, "Title", null, null, null),
                        null,
                        "A notification target requires a type, id and title"),
                Arguments.of(
                        Optional.of(WORKSPACE),
                        TYPE,
                        new NotificationTarget(NotificationTargetType.SOLUTION, " ", "Title", null, null, null),
                        null,
                        "A notification target requires a type, id and title"),
                Arguments.of(
                        Optional.of(WORKSPACE),
                        TYPE,
                        target(null),
                        null,
                        "A notification target requires a type, id and title"),
                Arguments.of(
                        Optional.of(WORKSPACE),
                        TYPE,
                        target(" \t"),
                        null,
                        "A notification target requires a type, id and title"),
                Arguments.of(
                        Optional.of(WORKSPACE),
                        TYPE,
                        target("Title"),
                        "🚀".repeat(1001),
                        "Notification text exceeds 1,000 characters"));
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

    @Test
    void AC_001_1_writesImmediatelyWithoutSynchronizationWithNullTextAndSkipsInactiveRecipients() {
        prepareWrite();
        var inactive = UUID.randomUUID();
        var notificationId = UUID.randomUUID();
        var createdAt = Instant.parse("2026-12-01T10:00:00Z");
        var target = target("Title");
        when(accounts.findActive(inactive)).thenReturn(Optional.empty());
        when(repository.insert(RECIPIENT, TYPE, target, null, "ev-1"))
                .thenReturn(Optional.of(
                        new Notification(notificationId, RECIPIENT, TYPE, target, null, "ev-1", createdAt)));
        TransactionSynchronizationManager.setActualTransactionActive(true);

        service.notify(Set.of(RECIPIENT, inactive), TYPE, target, null, "ev-1");

        var txDef = ArgumentCaptor.forClass(TransactionDefinition.class);
        verify(transactions).getTransaction(txDef.capture());
        assertThat(txDef.getValue().getPropagationBehavior()).isEqualTo(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        verify(repository).insert(RECIPIENT, TYPE, target, null, "ev-1");
        var published = ArgumentCaptor.forClass(NotificationStored.class);
        verify(events).publishEvent(published.capture());
        assertThat(published.getValue().workspaceId()).isEqualTo(WORKSPACE);
        assertThat(published.getValue().entries())
                .containsExactly(
                        new NotificationStored.Entry(notificationId, RECIPIENT, TYPE, target, null, createdAt));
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

    private static NotificationTarget target(String title) {
        return new NotificationTarget(NotificationTargetType.SOLUTION, TARGET_ID, title, null, null, null);
    }
}
