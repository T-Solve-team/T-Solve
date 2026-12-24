package vn.tsolve.identity.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.UUID;
import org.jobrunr.scheduling.JobRequestScheduler;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import vn.tsolve.identity.config.JiraSyncProperties;
import vn.tsolve.identity.service.JiraSyncService;
import vn.tsolve.worker.config.JobRunrRuntime;
import vn.tsolve.worker.service.WorkerTenantService;

class JiraSyncRegistrationTest {

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void schedulesRecurringDispatchOnlyWhenAutoStartupIsEnabled(boolean autoStartup) {
        JobRunrRuntime runtime = mock(JobRunrRuntime.class);
        JobRequestScheduler scheduler = mock(JobRequestScheduler.class);
        when(runtime.isAutoStartup()).thenReturn(autoStartup);
        when(runtime.scheduler()).thenReturn(scheduler);
        var registration = new JiraSyncRegistration(
                runtime, mock(WorkerTenantService.class), mock(JiraSyncService.class), new JiraSyncProperties(10));

        registration.register();

        verify(scheduler, times(autoStartup ? 1 : 0))
                .scheduleRecurrently(
                        JiraSyncRegistration.ID, Duration.ofMinutes(10), new JiraSyncRegistration.Dispatch());
        assertThat(new JiraSyncRegistration.Dispatch().getJobRequestHandler()).isEqualTo(JiraSyncRegistration.class);
    }

    @Test
    void queuesActiveWorkspacesAndContinuesAfterOneWorkspaceFailure() {
        UUID failingWs = UUID.randomUUID();
        UUID inactiveWs = UUID.randomUUID();
        UUID okWs = UUID.randomUUID();
        WorkerTenantService tenants = mock(WorkerTenantService.class);
        JiraSyncService syncService = mock(JiraSyncService.class);
        when(tenants.activeWorkspaceIds()).thenReturn(new LinkedHashSet<>(List.of(failingWs, inactiveWs, okWs)));
        when(tenants.isWorkspaceActive(failingWs)).thenReturn(true);
        when(tenants.isWorkspaceActive(inactiveWs)).thenReturn(false);
        when(tenants.isWorkspaceActive(okWs)).thenReturn(true);
        doThrow(new IllegalStateException("db failed")).when(tenants).runIn(eq(failingWs), any());
        doAnswer(invocation -> {
                    invocation.<Runnable>getArgument(1).run();
                    return null;
                })
                .when(tenants)
                .runIn(eq(okWs), any());

        var registration =
                new JiraSyncRegistration(mock(JobRunrRuntime.class), tenants, syncService, new JiraSyncProperties(5));
        registration.run(new JiraSyncRegistration.Dispatch());

        verify(tenants, never()).runIn(eq(inactiveWs), any());
        verify(syncService, times(1)).queueRecurringRun();
    }
}
