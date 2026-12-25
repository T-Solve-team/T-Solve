package vn.tsolve.identity.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InOrder;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import vn.tsolve.common.event.JiraSyncFinished;
import vn.tsolve.identity.dto.JiraMappingResponse;
import vn.tsolve.identity.dto.JiraUserSnapshot;
import vn.tsolve.identity.exception.JiraDirectoryUnavailableException;
import vn.tsolve.identity.repository.JiraSyncRunRepository;
import vn.tsolve.identity.service.JiraUserReconciler;
import vn.tsolve.identity.service.JiraUserSnapshotReader;
import vn.tsolve.identity.signin.IdentityClock;
import vn.tsolve.identity.signin.port.TenantScope;

class JiraSyncJobHandlerTest {
    private static final UUID WORKSPACE = UUID.fromString("00000000-0000-4000-8000-000000000063");
    private static final UUID RUN_ID = UUID.fromString("00000000-0000-4000-8000-000000000163");
    private static final Instant NOW = Instant.parse("2026-12-14T10:00:00Z");

    private final TenantScope scope = mock(TenantScope.class);
    private final JiraSyncRunRepository runs = mock(JiraSyncRunRepository.class);
    private final JiraUserSnapshotReader snapshots = mock(JiraUserSnapshotReader.class);
    private final JiraUserReconciler reconciler = mock(JiraUserReconciler.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final IdentityClock clock = new IdentityClock(Clock.fixed(NOW, ZoneOffset.UTC));
    private final RecordingTransactionManager transactions = new RecordingTransactionManager();

    @Test
    void publishesNothingWhenTheClaimOrAttemptLockIsLost_AC_015_10() {
        when(scope.currentWorkspaceId()).thenReturn(WORKSPACE);
        when(runs.withExecutionLock(eq(RUN_ID), any())).thenAnswer(invocation -> {
            invocation.<Runnable>getArgument(1).run();
            return true;
        });
        when(runs.claim(eq(RUN_ID), any(), eq(NOW))).thenReturn(false);

        JiraSyncJobHandler handler = handler();
        handler.execute(RUN_ID);

        verifyNoInteractions(snapshots, reconciler, events);
        verify(runs, never()).succeed(any(), any(), any());
        verify(runs, never()).fail(any(), any(), any(), any());

        JiraUserSnapshot snapshot = emptySnapshot();
        when(runs.claim(eq(RUN_ID), any(), eq(NOW))).thenReturn(true);
        when(snapshots.readSnapshot()).thenReturn(snapshot);
        when(runs.lockAttempt(eq(RUN_ID), any())).thenReturn(false);

        handler.execute(RUN_ID);

        verifyNoInteractions(reconciler, events);
        verify(runs, never()).succeed(any(), any(), any());
        verify(runs, never()).fail(any(), any(), any(), any());
    }

    @Test
    void keepsTheRunSucceededWhenAListenerThrows_AC_015_10() {
        JiraUserSnapshot snapshot = emptySnapshot();
        JiraUserReconciler.Result result = emptyResult();
        when(scope.currentWorkspaceId()).thenReturn(WORKSPACE);
        when(runs.withExecutionLock(eq(RUN_ID), any())).thenAnswer(invocation -> {
            invocation.<Runnable>getArgument(1).run();
            return true;
        });
        when(runs.claim(eq(RUN_ID), any(), eq(NOW))).thenReturn(true);
        when(snapshots.readSnapshot()).thenReturn(snapshot);
        when(runs.lockAttempt(eq(RUN_ID), any())).thenReturn(true);
        when(reconciler.reconcile(RUN_ID, snapshot)).thenReturn(result);
        doThrow(new IllegalStateException("listener boom for secret@example.test"))
                .when(events)
                .publishEvent(new JiraSyncFinished(WORKSPACE, RUN_ID));

        Logger logger = (Logger) LoggerFactory.getLogger(JiraSyncJobHandler.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            assertThatCode(() -> handler().execute(RUN_ID)).doesNotThrowAnyException();
        } finally {
            logger.detachAppender(appender);
        }

        verify(runs).succeed(RUN_ID, NOW, result);
        verify(runs, never()).fail(any(), any(), any(), any());
        verify(events).publishEvent(new JiraSyncFinished(WORKSPACE, RUN_ID));
        assertThat(appender.list).singleElement().satisfies(logEvent -> {
            assertThat(logEvent.getLevel()).isEqualTo(Level.WARN);
            assertThat(logEvent.getFormattedMessage())
                    .contains("IllegalStateException")
                    .doesNotContain("Jira sync failed", "secret@example.test", WORKSPACE.toString(), RUN_ID.toString());
            assertThat(logEvent.getThrowableProxy()).isNull();
        });
    }

    @Test
    void publishesOutsideAnyTransaction_AC_015_10() {
        JiraUserSnapshot snapshot = emptySnapshot();
        JiraUserReconciler.Result result = emptyResult();
        when(scope.currentWorkspaceId()).thenReturn(WORKSPACE);
        when(runs.withExecutionLock(eq(RUN_ID), any())).thenAnswer(invocation -> {
            invocation.<Runnable>getArgument(1).run();
            return true;
        });
        when(runs.claim(eq(RUN_ID), any(), eq(NOW))).thenReturn(true);
        when(snapshots.readSnapshot()).thenReturn(snapshot);
        when(runs.lockAttempt(eq(RUN_ID), any())).thenReturn(true);

        var reconcileInTx = new AtomicBoolean();
        when(reconciler.reconcile(RUN_ID, snapshot)).thenAnswer(invocation -> {
            reconcileInTx.set(TransactionSynchronizationManager.isActualTransactionActive() && transactions.isActive());
            return result;
        });

        var succeedInTx = new AtomicBoolean();
        doAnswer(invocation -> {
                    succeedInTx.set(
                            TransactionSynchronizationManager.isActualTransactionActive() && transactions.isActive());
                    return null;
                })
                .when(runs)
                .succeed(RUN_ID, NOW, result);

        var publishedEvent = new AtomicReference<JiraSyncFinished>();
        var publishInTx = new AtomicBoolean(true);
        var publishManagerActive = new AtomicBoolean(true);
        var commitsAtPublish = new AtomicInteger();
        doAnswer(invocation -> {
                    publishedEvent.set(invocation.getArgument(0));
                    publishInTx.set(TransactionSynchronizationManager.isActualTransactionActive());
                    publishManagerActive.set(transactions.isActive());
                    commitsAtPublish.set(transactions.commits());
                    return null;
                })
                .when(events)
                .publishEvent(any(JiraSyncFinished.class));

        handler().execute(RUN_ID);

        assertThat(reconcileInTx.get()).isTrue();
        assertThat(succeedInTx.get()).isTrue();
        assertThat(publishedEvent.get()).isEqualTo(new JiraSyncFinished(WORKSPACE, RUN_ID));
        assertThat(publishInTx.get()).isFalse();
        assertThat(publishManagerActive.get()).isFalse();
        assertThat(commitsAtPublish.get()).isEqualTo(2);
        assertThat(transactions.rollbacks()).isZero();

        InOrder order = inOrder(runs, events);
        order.verify(runs).succeed(RUN_ID, NOW, result);
        order.verify(events).publishEvent(new JiraSyncFinished(WORKSPACE, RUN_ID));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void recordsFailureWithOrWithoutJiraStatusAndPublishesNoEvent(boolean jiraUnavailable) {
        when(scope.currentWorkspaceId()).thenReturn(WORKSPACE);
        when(runs.withExecutionLock(eq(RUN_ID), any())).thenAnswer(invocation -> {
            invocation.<Runnable>getArgument(1).run();
            return true;
        });
        when(runs.claim(eq(RUN_ID), any(), eq(NOW))).thenReturn(true);
        RuntimeException failure =
                jiraUnavailable ? new JiraDirectoryUnavailableException(503) : new IllegalStateException("boom");
        when(snapshots.readSnapshot()).thenThrow(failure);

        JiraSyncJobHandler handler = handler();
        assertThat(handler.handlerType()).isEqualTo(JiraSyncJobHandler.TYPE);
        handler.execute(RUN_ID);

        verify(runs).fail(eq(RUN_ID), any(), eq(NOW), eq(jiraUnavailable ? 503 : null));
        verifyNoInteractions(reconciler, events);
    }

    private JiraSyncJobHandler handler() {
        return new JiraSyncJobHandler(scope, runs, snapshots, reconciler, clock, transactions, events);
    }

    private static JiraUserSnapshot emptySnapshot() {
        return new JiraUserSnapshot(
                new JiraMappingResponse(List.of(), List.of(), List.of()),
                List.of(),
                List.of(),
                List.of(),
                Map.of(),
                Map.of());
    }

    private static JiraUserReconciler.Result emptyResult() {
        return new JiraUserReconciler.Result(0, 0, 0, 0, List.of(), List.of());
    }

    private static final class RecordingTransactionManager extends AbstractPlatformTransactionManager {
        private boolean active;
        private int commits;
        private int rollbacks;

        @Override
        protected Object doGetTransaction() {
            return new Object();
        }

        @Override
        protected void doBegin(Object transaction, TransactionDefinition definition) {
            active = true;
        }

        @Override
        protected void doCommit(DefaultTransactionStatus status) {
            commits++;
            active = false;
        }

        @Override
        protected void doRollback(DefaultTransactionStatus status) {
            rollbacks++;
            active = false;
        }

        boolean isActive() {
            return active;
        }

        int commits() {
            return commits;
        }

        int rollbacks() {
            return rollbacks;
        }
    }
}
