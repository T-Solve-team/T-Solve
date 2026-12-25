package vn.tsolve.console.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.time.Clock;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.slf4j.LoggerFactory;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;
import vn.tsolve.console.config.ConsoleProperties;
import vn.tsolve.console.repository.SignupEmailCodeRepository;
import vn.tsolve.platform.service.WorkspaceCatalog;
import vn.tsolve.worker.dto.OutboundEmail;
import vn.tsolve.worker.service.EmailOutboxService;

class SignupEmailsTest {
    private static final String EMAIL = "alice+it@company.test";
    private static final String TEMPLATE = "https://{slug}.example.test";
    private final EmailOutboxService outbox = mock(EmailOutboxService.class);
    private final SignupEmails emails = new SignupEmails(outbox, TEMPLATE);

    @Test
    void queuesCodeAndVerificationLinkOnBaseDomain_AC_003_1() {
        assertThat(emails.queueCode(EMAIL, "012345", "token-_")).isTrue();

        var mail = onlyPlatformEmail();
        assertThat(mail.subject()).isEqualTo("012345 is your T-Solve verification code");
        assertThat(mail.bodyText()).contains("012345", "https://example.test/api/v1/signups/links/token-_");
        assertThat(mail.bodyHtml()).isNull();
    }

    @Test
    void queuesReceiptWithSiteNameAndNextStep_AC_003_1_AC_002_7() {
        assertThat(emails.queueReceived(EMAIL, "acme")).isTrue();

        var mail = onlyPlatformEmail();
        assertThat(mail.subject()).isEqualTo("We received your sign-up");
        assertThat(mail.bodyText()).contains("acme", "waiting for approval");
        assertThat(mail.bodyHtml()).isNull();
    }

    @Test
    void queuesRejectEmailWithReasonAndRefillLink_AC_003_3() {
        String reason = "Please choose a different site name.";
        assertThat(emails.queueRejected(EMAIL, "A&B Việt + #1=10%", reason)).isTrue();

        var mail = onlyPlatformEmail();
        assertThat(mail.subject()).isEqualTo("Your T-Solve sign-up was not approved");
        assertThat(mail.bodyText())
                .contains(
                        reason,
                        "https://example.test/signup#company=A%26B%20Vi%E1%BB%87t%20%2B%20%231%3D10%25&email=alice%2Bit%40company.test");
        assertThat(mail.bodyHtml()).isNull();
    }

    private OutboundEmail onlyPlatformEmail() {
        var captured = ArgumentCaptor.forClass(OutboundEmail.class);
        verify(outbox).queuePlatform(captured.capture());
        verifyNoMoreInteractions(outbox);
        assertThat(captured.getValue().recipient()).isEqualTo(EMAIL);
        return captured.getValue();
    }

    static Stream<Arguments> queueFailures() {
        return Stream.of(
                Arguments.of(
                        new IllegalStateException("Cannot queue for " + EMAIL),
                        (Function<SignupEmails, Boolean>) e -> e.queueRejected(EMAIL, "Acme", "Try again."),
                        "rejected",
                        "IllegalStateException",
                        List.of(EMAIL, "Cannot queue for")),
                Arguments.of(
                        new IllegalArgumentException("Cannot queue for " + EMAIL + " 012345 secret-token-_"),
                        (Function<SignupEmails, Boolean>) e -> e.queueCode(EMAIL, "012345", "secret-token-_"),
                        "code",
                        "IllegalArgumentException",
                        List.of(EMAIL, "012345", "secret-token-_", "Cannot queue for")));
    }

    @ParameterizedTest
    @MethodSource("queueFailures")
    void reportsQueueFailureWithOneSecretFreeWarning_AC_003_4(
            RuntimeException failure,
            Function<SignupEmails, Boolean> call,
            String kind,
            String exceptionType,
            List<String> forbidden) {
        when(outbox.queuePlatform(any())).thenThrow(failure);

        String message = queueWarning(() -> call.apply(emails));

        assertThat(message).contains(kind, exceptionType);
        assertThat(forbidden).allSatisfy(secret -> assertThat(message).doesNotContain(secret));
    }

    private String queueWarning(BooleanSupplier queue) {
        var logger = (Logger) LoggerFactory.getLogger(SignupEmails.class);
        var logs = new ListAppender<ILoggingEvent>();
        logs.start();
        logger.addAppender(logs);
        try {
            assertThat(queue.getAsBoolean()).isFalse();
        } finally {
            logger.detachAppender(logs);
            logs.stop();
        }
        assertThat(logs.list).hasSize(1);
        var event = logs.list.getFirst();
        assertThat(event.getLevel()).isEqualTo(Level.WARN);
        assertThat(event.getThrowableProxy()).isNull();
        return event.getFormattedMessage();
    }

    @Test
    void returnsAttemptEvenWhenQueueFailsAfterCommit_AC_003_1_AC_003_4() {
        var manager = mock(PlatformTransactionManager.class);
        var transaction = new SimpleTransactionStatus();
        when(manager.getTransaction(any())).thenReturn(transaction);
        var codes = mock(SignupEmailCodeRepository.class);
        var service = new SignupCodeServiceImpl(
                mock(ConsoleProperties.class),
                codes,
                mock(WorkspaceCatalog.class),
                new TransactionTemplate(manager),
                Clock.systemUTC(),
                mock(MxLookup.class),
                mock(SignupRateLimiter.class),
                outbox,
                TEMPLATE);
        when(outbox.queuePlatform(any())).thenThrow(new IllegalStateException("Outbox unavailable"));

        var result = service.request(EMAIL, "192.0.2.1");

        assertThat(result.attemptId()).isNotNull();
        var order = inOrder(codes, manager, outbox);
        order.verify(codes).replaceAndInsert(any());
        order.verify(manager).commit(transaction);
        order.verify(outbox).queuePlatform(any());
    }
}
