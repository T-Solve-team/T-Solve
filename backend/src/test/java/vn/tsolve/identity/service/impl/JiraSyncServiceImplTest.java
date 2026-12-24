package vn.tsolve.identity.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import vn.tsolve.identity.dto.JiraSyncRunResponse;
import vn.tsolve.identity.dto.JiraSyncRunResponse.Skipped;
import vn.tsolve.identity.dto.JiraSyncRunResponse.Status;
import vn.tsolve.identity.dto.JiraUserSnapshot.SkipReason;
import vn.tsolve.identity.repository.JiraSyncRunRepository;
import vn.tsolve.identity.repository.JiraSyncRunRepository.Delivery;
import vn.tsolve.identity.service.JiraSync;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.worker.service.TenantJobService;
import vn.tsolve.worker.service.WebJobQueue;

class JiraSyncServiceImplTest {
    private final TenantScope scope = mock(TenantScope.class);
    private final JiraSyncRunRepository runs = mock(JiraSyncRunRepository.class);
    private final WebJobQueue webQueue = mock(WebJobQueue.class);
    private final PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);

    @Test
    void queueRunDelegatesToRequestRun_AC_013_2_AC_015_9() {
        UUID runId = UUID.randomUUID();
        when(scope.currentWorkspaceId()).thenReturn(UUID.randomUUID());
        when(transactions.getTransaction(any())).thenAnswer(ignored -> new SimpleTransactionStatus());
        when(runs.reserve()).thenReturn(runId);
        when(runs.lockForDelivery(false)).thenReturn(Optional.of(new Delivery(runId, false)));

        JiraSyncServiceImpl service =
                spy(new JiraSyncServiceImpl(scope, runs, Optional.empty(), Optional.of(webQueue), transactions));

        service.queueRun();

        verify(service).requestRun();
        verify(runs).reserve();
        verify(runs).lockForDelivery(false);
        verify(webQueue).enqueue(JiraSyncJobHandler.TYPE, runId);
        verify(runs).markEnqueued(runId);
        assertThat(((JiraSync) service).requestRun()).isEqualTo(runId);
    }

    @Test
    void requestRunThrowsWhenNoWorkspaceIsBound_AC_015_9() {
        when(scope.currentWorkspaceId()).thenThrow(new IllegalStateException("no Workspace is bound to this thread"));

        JiraSync sync = new JiraSyncServiceImpl(scope, runs, Optional.empty(), Optional.of(webQueue), transactions);

        assertThatThrownBy(sync::requestRun).isInstanceOf(IllegalStateException.class);
        verifyNoInteractions(runs, webQueue, transactions);
    }

    @Test
    void reservesWithoutDeliveringWhenNoQueueIsConfigured() {
        UUID runId = UUID.randomUUID();
        when(scope.currentWorkspaceId()).thenReturn(UUID.randomUUID());
        when(transactions.getTransaction(any())).thenAnswer(ignored -> new SimpleTransactionStatus());
        when(runs.reserve()).thenReturn(runId);

        var service = new JiraSyncServiceImpl(scope, runs, Optional.empty(), Optional.empty(), transactions);

        assertThat(service.requestRun()).isEqualTo(runId);
        verify(runs, never()).lockForDelivery(anyBoolean());
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void recurringRunRecoversRunningDeliveryOnlyWhenExecutionLockSucceeds(boolean lockAcquired) {
        UUID runId = UUID.randomUUID();
        TenantJobService workerQueue = mock(TenantJobService.class);
        when(scope.currentWorkspaceId()).thenReturn(UUID.randomUUID());
        when(transactions.getTransaction(any())).thenAnswer(ignored -> new SimpleTransactionStatus());
        when(runs.reserve()).thenReturn(runId);
        when(runs.lockForDelivery(true)).thenReturn(Optional.of(new Delivery(runId, true)));
        when(runs.withExecutionLock(eq(runId), any())).thenAnswer(invocation -> {
            if (lockAcquired) {
                invocation.<Runnable>getArgument(1).run();
            }
            return lockAcquired;
        });

        var service = new JiraSyncServiceImpl(scope, runs, Optional.of(workerQueue), Optional.empty(), transactions);
        service.queueRecurringRun();

        int expected = lockAcquired ? 1 : 0;
        verify(workerQueue, times(expected)).enqueue(JiraSyncJobHandler.TYPE, runId);
        verify(runs, times(expected)).markEnqueued(runId);
    }

    @Test
    void swallowsDeliveryFailureAndStillReturnsReservedRunId() {
        UUID runId = UUID.randomUUID();
        when(scope.currentWorkspaceId()).thenReturn(UUID.randomUUID());
        when(transactions.getTransaction(any())).thenAnswer(ignored -> new SimpleTransactionStatus());
        when(runs.reserve()).thenReturn(runId);
        when(runs.lockForDelivery(false)).thenReturn(Optional.of(new Delivery(runId, false)));
        doThrow(new IllegalStateException("queue down")).when(webQueue).enqueue(JiraSyncJobHandler.TYPE, runId);

        var service = new JiraSyncServiceImpl(scope, runs, Optional.empty(), Optional.of(webQueue), transactions);

        assertThat(service.requestRun()).isEqualTo(runId);
        verify(runs, never()).markEnqueued(any());
    }

    @Test
    void getLatestRunReturnsStoredSummaryOrEmptyDefault() {
        when(scope.currentWorkspaceId()).thenReturn(UUID.randomUUID());
        var service = new JiraSyncServiceImpl(scope, runs, Optional.empty(), Optional.empty(), transactions);

        when(runs.findLatestStarted()).thenReturn(Optional.empty());
        assertThat(service.getLatestRun().status()).isNull();

        Instant now = Instant.parse("2026-12-10T10:00:00Z");
        var latest = new JiraSyncRunResponse(
                Status.SUCCEEDED,
                now,
                now.plusSeconds(5),
                1,
                2,
                0,
                0,
                List.of(new Skipped("Bot", SkipReason.NOT_A_PERSON)),
                List.of());
        when(runs.findLatestStarted()).thenReturn(Optional.of(latest));
        assertThat(service.getLatestRun()).isEqualTo(latest);
    }
}
