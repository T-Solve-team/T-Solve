package vn.tsolve.wiki.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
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
import vn.tsolve.wiki.config.WikiConfluenceSyncProperties;
import vn.tsolve.wiki.service.WikiConfluenceService;
import vn.tsolve.worker.config.JobRunrRuntime;
import vn.tsolve.worker.service.WorkerTenantService;

class WikiConfluenceSyncRegistrationTest {
    private final JobRunrRuntime runtime = mock(JobRunrRuntime.class);
    private final WorkerTenantService tenants = mock(WorkerTenantService.class);
    private final WikiConfluenceService service = mock(WikiConfluenceService.class);
    private final WikiConfluenceSyncRegistration registration =
            new WikiConfluenceSyncRegistration(runtime, tenants, service, new WikiConfluenceSyncProperties(30));

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void schedulesTheRecurringJobOnlyWhenTheWorkerStartsItself_AC_009_5(boolean autoStartup) {
        var scheduler = mock(JobRequestScheduler.class);
        when(runtime.isAutoStartup()).thenReturn(autoStartup);
        when(runtime.scheduler()).thenReturn(scheduler);

        registration.register();

        var request = new WikiConfluenceSyncRegistration.Dispatch();
        assertThat(request.getJobRequestHandler()).isEqualTo(WikiConfluenceSyncRegistration.class);
        verify(scheduler, times(autoStartup ? 1 : 0))
                .scheduleRecurrently("wiki-confluence-sync", Duration.ofMinutes(30), request);
    }

    @Test
    void queuesEveryActiveWorkspaceAndContinuesAfterAFailure_AC_009_5() {
        UUID failing = UUID.randomUUID();
        UUID inactive = UUID.randomUUID();
        UUID active = UUID.randomUUID();
        when(tenants.activeWorkspaceIds()).thenReturn(new LinkedHashSet<>(List.of(failing, inactive, active)));
        when(tenants.isWorkspaceActive(failing)).thenThrow(new IllegalStateException("down"));
        when(tenants.isWorkspaceActive(active)).thenReturn(true);
        doAnswer(call -> {
                    call.<Runnable>getArgument(1).run();
                    return null;
                })
                .when(tenants)
                .runIn(any(), any());

        registration.run(new WikiConfluenceSyncRegistration.Dispatch());

        verify(tenants).runIn(any(), any());
        verify(tenants).runIn(org.mockito.ArgumentMatchers.eq(active), any());
        verify(service).queueRecurringSyncs();
    }
}
