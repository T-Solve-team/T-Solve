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
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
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

    @Test
    void notifiesAssigneeWithKnowledgeGapTargetAndDueDate_AC_004_2() {
        KnowledgeGapAssignedEvent event = new KnowledgeGapAssignedEvent(
                GAP_ID, ASSIGNEE_ID, SECRET_TITLE, SECRET_DEPT, DUE_DATE, "assign:" + ASSIGNED_AT);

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
                        eq("Due 2026-12-20"),
                        eq("assign:" + ASSIGNED_AT));
        assertThat(target.getValue())
                .isEqualTo(new NotificationTarget(
                        NotificationTargetType.KNOWLEDGE_GAP,
                        GAP_ID.toString(),
                        SECRET_TITLE,
                        null,
                        null,
                        SECRET_DEPT));
        assertThat(appender.list).isEmpty();
    }

    @Test
    void notifiesAssigneeWithNullProjectNameForNoDepartmentTopic_AC_004_2() {
        KnowledgeGapAssignedEvent event = new KnowledgeGapAssignedEvent(
                GAP_ID, ASSIGNEE_ID, SECRET_TITLE, null, DUE_DATE, "assign:" + ASSIGNED_AT);

        notifier.onKnowledgeGapAssigned(event);

        ArgumentCaptor<NotificationTarget> target = ArgumentCaptor.forClass(NotificationTarget.class);
        verify(notifications)
                .notify(
                        eq(Set.of(ASSIGNEE_ID)),
                        eq(NotificationType.KNOWLEDGE_GAP_ASSIGNED),
                        target.capture(),
                        eq("Due 2026-12-20"),
                        eq("assign:" + ASSIGNED_AT));
        assertThat(target.getValue().projectName()).isNull();
    }

    @Test
    void preservesHandoverEventKeyWhenNotifyingAssignee_AC_008_2() {
        String handoverKey = "handover:" + PREVIOUS_PM_ID + ":" + ASSIGNED_AT;
        KnowledgeGapAssignedEvent event =
                new KnowledgeGapAssignedEvent(GAP_ID, ASSIGNEE_ID, SECRET_TITLE, SECRET_DEPT, DUE_DATE, handoverKey);

        notifier.onKnowledgeGapAssigned(event);

        ArgumentCaptor<NotificationTarget> target = ArgumentCaptor.forClass(NotificationTarget.class);
        verify(notifications)
                .notify(
                        eq(Set.of(ASSIGNEE_ID)),
                        eq(NotificationType.KNOWLEDGE_GAP_ASSIGNED),
                        target.capture(),
                        eq("Due 2026-12-20"),
                        eq(handoverKey));
        assertThat(target.getValue())
                .isEqualTo(new NotificationTarget(
                        NotificationTargetType.KNOWLEDGE_GAP,
                        GAP_ID.toString(),
                        SECRET_TITLE,
                        null,
                        null,
                        SECRET_DEPT));
    }

    @Test
    void logsSingleWarnWithGapIdOnlyAndSwallowsNotifyFailureOnAssign_Edge22_AC_004_9() {
        doThrow(new IllegalStateException(
                        "Notify failed for '" + SECRET_TITLE + "' dept=" + SECRET_DEPT + " user=alice@example.test"))
                .when(notifications)
                .notify(any(), any(), any(), any(), any());
        KnowledgeGapAssignedEvent event = new KnowledgeGapAssignedEvent(
                GAP_ID, ASSIGNEE_ID, SECRET_TITLE, SECRET_DEPT, DUE_DATE, "assign:" + ASSIGNED_AT);

        assertThatCode(() -> notifier.onKnowledgeGapAssigned(event)).doesNotThrowAnyException();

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

    @Test
    void notifiesAssigneeWithKnowledgeGapTargetAndReopenKey_AC_006_2() {
        KnowledgeGapReopenedEvent event =
                new KnowledgeGapReopenedEvent(GAP_ID, ASSIGNEE_ID, SECRET_TITLE, SECRET_DEPT, 3, REOPENED_AT);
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
                        eq("Reopened after 3 new signals"),
                        eq("reopen:" + REOPENED_AT));
        assertThat(target.getValue())
                .isEqualTo(new NotificationTarget(
                        NotificationTargetType.KNOWLEDGE_GAP,
                        GAP_ID.toString(),
                        SECRET_TITLE,
                        null,
                        null,
                        SECRET_DEPT));
        assertThat(appender.list).isEmpty();
    }

    @Test
    void notifiesAssigneeWithNullProjectNameWhenNoDepartmentTopicReopens_AC_006_2() {
        KnowledgeGapReopenedEvent event =
                new KnowledgeGapReopenedEvent(GAP_ID, ASSIGNEE_ID, SECRET_TITLE, null, 5, REOPENED_AT);

        notifier.onKnowledgeGapReopened(event);

        ArgumentCaptor<NotificationTarget> target = ArgumentCaptor.forClass(NotificationTarget.class);
        verify(notifications)
                .notify(
                        eq(Set.of(ASSIGNEE_ID)),
                        eq(NotificationType.KNOWLEDGE_GAP_REOPENED),
                        target.capture(),
                        eq("Reopened after 5 new signals"),
                        eq("reopen:" + REOPENED_AT));
        assertThat(target.getValue().projectName()).isNull();
    }

    @Test
    void logsSingleWarnWithGapIdOnlyAndSwallowsNotifyFailureOnReopen_AC_006_5() {
        doThrow(new IllegalStateException(
                        "Notify failed for '" + SECRET_TITLE + "' dept=" + SECRET_DEPT + " user=alice@example.test"))
                .when(notifications)
                .notify(any(), any(), any(), any(), any());
        KnowledgeGapReopenedEvent event =
                new KnowledgeGapReopenedEvent(GAP_ID, ASSIGNEE_ID, SECRET_TITLE, SECRET_DEPT, 3, REOPENED_AT);

        assertThatCode(() -> notifier.onKnowledgeGapReopened(event)).doesNotThrowAnyException();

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
}
