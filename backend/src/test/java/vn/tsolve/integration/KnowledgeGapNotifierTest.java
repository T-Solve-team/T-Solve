package vn.tsolve.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.slf4j.LoggerFactory;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;
import vn.tsolve.knowledgegap.event.KnowledgeGapAssignedEvent;
import vn.tsolve.knowledgegap.event.KnowledgeGapReopenedEvent;
import vn.tsolve.notification.dto.NotificationTarget;
import vn.tsolve.notification.dto.NotificationTargetType;
import vn.tsolve.notification.dto.NotificationType;
import vn.tsolve.notification.service.NotificationService;

class KnowledgeGapNotifierTest {

    private static final UUID GAP_ID = UUID.fromString("55200000-0000-0000-0000-000000000001");
    private static final UUID ASSIGNEE_ID = UUID.fromString("55200000-0000-0000-0000-000000000002");
    private static final UUID PREVIOUS_PM_ID = UUID.fromString("55200000-0000-0000-0000-000000000003");
    private static final LocalDate DUE_DATE = LocalDate.of(2026, 12, 20);
    private static final Instant ASSIGNED_AT = Instant.parse("2026-12-10T03:00:00Z");
    private static final Instant REOPENED_AT = Instant.parse("2026-12-10T04:15:00Z");
    private static final String SECRET_TITLE = "Payroll VPN token 987654 fails after sleep";
    private static final String SECRET_DEPT = "IT Infrastructure";

    private final NotificationService notifications = mock(NotificationService.class);
    private final PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
    private final TransactionStatus txStatus = new SimpleTransactionStatus();
    private final KnowledgeGapNotifier notifier = new KnowledgeGapNotifier(notifications, transactions);

    private Logger logger;
    private ListAppender<ILoggingEvent> appender;

    @BeforeEach
    void setUp() {
        when(transactions.getTransaction(any())).thenReturn(txStatus);
        logger = (Logger) LoggerFactory.getLogger(KnowledgeGapNotifier.class);
        appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
    }

    @AfterEach
    void tearDown() {
        logger.detachAppender(appender);
        appender.stop();
    }

    @ParameterizedTest
    @MethodSource("assignCases")
    void notifiesAssigneeOnAssign_AC_004_2_AC_008_2(
            String departmentName,
            LocalDate dueDate,
            String eventKey,
            String expectedProjectName,
            String expectedText) {
        KnowledgeGapAssignedEvent event =
                new KnowledgeGapAssignedEvent(GAP_ID, ASSIGNEE_ID, SECRET_TITLE, departmentName, dueDate, eventKey);

        notifier.onKnowledgeGapAssigned(event);

        verify(transactions)
                .getTransaction(argThat(definition ->
                        definition.getPropagationBehavior() == TransactionDefinition.PROPAGATION_REQUIRES_NEW));
        verify(transactions).commit(txStatus);
        ArgumentCaptor<NotificationTarget> target = ArgumentCaptor.forClass(NotificationTarget.class);
        verify(notifications)
                .notify(
                        eq(Set.of(ASSIGNEE_ID)),
                        eq(NotificationType.KNOWLEDGE_GAP_ASSIGNED),
                        target.capture(),
                        eq(expectedText),
                        eq(eventKey));
        assertThat(target.getValue())
                .isEqualTo(new NotificationTarget(
                        NotificationTargetType.KNOWLEDGE_GAP,
                        GAP_ID.toString(),
                        SECRET_TITLE,
                        null,
                        null,
                        expectedProjectName));
        assertThat(appender.list).isEmpty();
    }

    private static Stream<Arguments> assignCases() {
        return Stream.of(
                Arguments.of(SECRET_DEPT, DUE_DATE, "assign:" + ASSIGNED_AT, SECRET_DEPT, "Due 2026-12-20"),
                Arguments.of(null, DUE_DATE, "assign:" + ASSIGNED_AT, null, "Due 2026-12-20"),
                Arguments.of("   ", null, "assign:" + ASSIGNED_AT, null, null),
                Arguments.of(
                        SECRET_DEPT,
                        DUE_DATE,
                        "handover:" + PREVIOUS_PM_ID + ":" + ASSIGNED_AT,
                        SECRET_DEPT,
                        "Due 2026-12-20"));
    }

    @ParameterizedTest
    @MethodSource("reopenCases")
    void notifiesAssigneeOnReopen_AC_006_2(
            String departmentName, int newSignals, String expectedProjectName, String expectedText) {
        KnowledgeGapReopenedEvent event = new KnowledgeGapReopenedEvent(
                GAP_ID, ASSIGNEE_ID, SECRET_TITLE, departmentName, newSignals, REOPENED_AT);
        assertThat(event.toString()).doesNotContain(SECRET_TITLE).doesNotContain(SECRET_DEPT);

        notifier.onKnowledgeGapReopened(event);

        verify(transactions)
                .getTransaction(argThat(definition ->
                        definition.getPropagationBehavior() == TransactionDefinition.PROPAGATION_REQUIRES_NEW));
        verify(transactions).commit(txStatus);
        ArgumentCaptor<NotificationTarget> target = ArgumentCaptor.forClass(NotificationTarget.class);
        verify(notifications)
                .notify(
                        eq(Set.of(ASSIGNEE_ID)),
                        eq(NotificationType.KNOWLEDGE_GAP_REOPENED),
                        target.capture(),
                        eq(expectedText),
                        eq("reopen:" + REOPENED_AT));
        assertThat(target.getValue())
                .isEqualTo(new NotificationTarget(
                        NotificationTargetType.KNOWLEDGE_GAP,
                        GAP_ID.toString(),
                        SECRET_TITLE,
                        null,
                        null,
                        expectedProjectName));
        assertThat(appender.list).isEmpty();
    }

    private static Stream<Arguments> reopenCases() {
        return Stream.of(
                Arguments.of(SECRET_DEPT, 3, SECRET_DEPT, "Reopened after 3 new signals"),
                Arguments.of(null, 5, null, "Reopened after 5 new signals"));
    }

    @ParameterizedTest
    @MethodSource("notifyFailureTriggers")
    void logsSingleWarnWithGapIdOnlyAndSwallowsNotifyFailure_Edge22_AC_004_9_AC_006_5(
            Consumer<KnowledgeGapNotifier> trigger) {
        doThrow(new IllegalStateException(
                        "Notify failed for '" + SECRET_TITLE + "' dept=" + SECRET_DEPT + " user=alice@example.test"))
                .when(notifications)
                .notify(any(), any(), any(), any(), any());

        assertThatCode(() -> trigger.accept(notifier)).doesNotThrowAnyException();

        verify(transactions).rollback(txStatus);
        verify(transactions, never()).commit(any());
        assertThat(appender.list).singleElement().satisfies(logEvent -> {
            assertThat(logEvent.getLevel()).isEqualTo(Level.WARN);
            assertThat(logEvent.getFormattedMessage())
                    .contains(GAP_ID.toString())
                    .contains("IllegalStateException")
                    .doesNotContain(SECRET_TITLE)
                    .doesNotContain(SECRET_DEPT)
                    .doesNotContain("alice@example.test")
                    .doesNotContain("Notify failed");
            assertThat(logEvent.getThrowableProxy()).isNull();
        });
    }

    private static Stream<Consumer<KnowledgeGapNotifier>> notifyFailureTriggers() {
        return Stream.of(
                n -> n.onKnowledgeGapAssigned(new KnowledgeGapAssignedEvent(
                        GAP_ID, ASSIGNEE_ID, SECRET_TITLE, SECRET_DEPT, DUE_DATE, "assign:" + ASSIGNED_AT)),
                n -> n.onKnowledgeGapReopened(
                        new KnowledgeGapReopenedEvent(GAP_ID, ASSIGNEE_ID, SECRET_TITLE, SECRET_DEPT, 3, REOPENED_AT)));
    }
}
