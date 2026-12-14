package vn.tsolve.identity.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import vn.tsolve.identity.repository.JiraSyncRunRepository;
import vn.tsolve.identity.repository.JiraSyncRunRepository.Delivery;
import vn.tsolve.identity.service.JiraSync;
import vn.tsolve.identity.signin.port.TenantScope;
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
}
