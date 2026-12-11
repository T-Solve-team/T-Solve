package vn.tsolve.tracker.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.ZonedDateTime;
import java.util.Set;
import java.util.UUID;
import org.jobrunr.jobs.mappers.JobMapper;
import org.jobrunr.scheduling.JobRequestScheduler;
import org.jobrunr.scheduling.cron.CronExpression;
import org.jobrunr.storage.InMemoryStorageProvider;
import org.jobrunr.utils.mapper.jackson.JacksonJsonMapper;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.event.EventListener;
import vn.tsolve.common.tenant.ThreadLocalTenantContext;
import vn.tsolve.tracker.dto.CountdownDispatchRequest;
import vn.tsolve.tracker.dto.CountdownJobRequest;
import vn.tsolve.tracker.service.CountdownService;
import vn.tsolve.worker.config.JobRunrRuntime;
import vn.tsolve.worker.service.TenantExecutionService;
import vn.tsolve.worker.service.WorkerTenantService;
import vn.tsolve.worker.support.FixedWorkerTenantService;

class CountdownDispatchHandlerTest {

    private final JobRunrRuntime runtime = mock(JobRunrRuntime.class);
    private final JobRequestScheduler scheduler = mock(JobRequestScheduler.class);

    @Test
    void registersRecurringScheduleEvery15MinutesLongerThanTickBudgetAndClaim_AC_018_1_AC_018_2_E86() throws Exception {
        try (var storage = new InMemoryStorageProvider()) {
            storage.setJobMapper(new JobMapper(new JacksonJsonMapper()));
            var realScheduler = new JobRequestScheduler(storage);
            when(runtime.scheduler()).thenReturn(realScheduler);

            var registration = new CountdownRegistration(runtime);
            registration.register();
            registration.register();

            assertThat(storage.getRecurringJobs()).singleElement().satisfies(job -> {
                assertThat(job.getId()).isEqualTo("tracker-countdown");
                assertThat(job.getScheduleExpression()).isEqualTo("*/15 * * * *");
                assertThat(job.getZoneId()).isEqualTo("Asia/Ho_Chi_Minh");
            });
        }

        // Validate the cron with JobRunr and confirm consecutive ticks are 15 minutes apart (> 10 min budget + claim).
        assertThat(new CronExpression(CountdownRegistration.CRON)).isNotNull();
        var springCron = org.springframework.scheduling.support.CronExpression.parse("0 " + CountdownRegistration.CRON);
        ZonedDateTime start = ZonedDateTime.of(2026, 12, 14, 9, 0, 0, 0, CountdownRegistration.ZONE);
        ZonedDateTime first = springCron.next(start);
        ZonedDateTime second = springCron.next(first);
        Duration interval = Duration.between(first, second);
        assertThat(interval).isEqualTo(Duration.ofMinutes(15));
        assertThat(interval).isGreaterThan(CountdownServiceImpl.TICK_BUDGET);
        assertThat(interval).isGreaterThan(CountdownServiceImpl.CLAIM_DURATION);

        EventListener listener =
                CountdownRegistration.class.getMethod("register").getAnnotation(EventListener.class);
        assertThat(listener).isNotNull();
        assertThat(listener.value()).containsExactly(ApplicationReadyEvent.class);
    }

    @Test
    void enqueuesOneCountdownJobPerActiveWorkspaceOnly_AC_018_1_AC_018_2() {
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        UUID suspended = UUID.randomUUID();
        var tenants = new FixedWorkerTenantService(
                Set.of(first, second), Set.of(suspended), new ThreadLocalTenantContext(id -> true));
        when(runtime.scheduler()).thenReturn(scheduler);

        new CountdownDispatchHandler(tenants, runtime).run(new CountdownDispatchRequest());

        verify(scheduler).enqueue(new CountdownJobRequest(first));
        verify(scheduler).enqueue(new CountdownJobRequest(second));
        verifyNoMoreInteractions(scheduler);
    }

    @Test
    void enqueuesNothingWhenNoActiveWorkspacesExist_AC_018_6() {
        var tenants = new FixedWorkerTenantService(
                Set.of(), Set.of(UUID.randomUUID()), new ThreadLocalTenantContext(id -> true));

        new CountdownDispatchHandler(tenants, runtime).run(new CountdownDispatchRequest());

        verifyNoInteractions(runtime);
    }

    @Test
    void propagatesCatalogFailureForJobRunrRetry_AC_018_1() {
        var tenants = mock(WorkerTenantService.class);
        var failure = new IllegalStateException("catalog unavailable");
        when(tenants.activeWorkspaceIds()).thenThrow(failure);

        var handler = new CountdownDispatchHandler(tenants, runtime);
        assertThatThrownBy(() -> handler.run(new CountdownDispatchRequest())).isSameAs(failure);
        verifyNoInteractions(runtime);
    }

    @Test
    void registersNoCountdownWorkerBeansWhenWorkerIsDisabled_E104() {
        var runner = countdownWorkerContextRunner();

        runner.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).doesNotHaveBean(CountdownRegistration.class);
            assertThat(context).doesNotHaveBean(CountdownDispatchHandler.class);
            assertThat(context).doesNotHaveBean(CountdownJobHandler.class);
        });
        runner.withPropertyValues("tsolve.worker.enabled=false").run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).doesNotHaveBean(CountdownRegistration.class);
            assertThat(context).doesNotHaveBean(CountdownDispatchHandler.class);
            assertThat(context).doesNotHaveBean(CountdownJobHandler.class);
        });
        runner.withPropertyValues("tsolve.worker.enabled=false", "tsolve.worker.web-jobs-enabled=true")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).doesNotHaveBean(CountdownRegistration.class);
                    assertThat(context).doesNotHaveBean(CountdownDispatchHandler.class);
                    assertThat(context).doesNotHaveBean(CountdownJobHandler.class);
                });
    }

    @Test
    void registersCountdownWorkerBeansWhenWorkerIsEnabled_E104() {
        countdownWorkerContextRunner()
                .withPropertyValues("tsolve.worker.enabled=true")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(CountdownRegistration.class);
                    assertThat(context).hasSingleBean(CountdownDispatchHandler.class);
                    assertThat(context).hasSingleBean(CountdownJobHandler.class);
                });

        Clock fixedClock = Clock.systemUTC();
        countdownWorkerContextRunner()
                .withBean(Clock.class, () -> fixedClock)
                .withPropertyValues("tsolve.worker.enabled=true")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(CountdownRegistration.class);
                    assertThat(context).hasSingleBean(CountdownDispatchHandler.class);
                    assertThat(context).hasSingleBean(CountdownJobHandler.class);
                });
    }

    private ApplicationContextRunner countdownWorkerContextRunner() {
        JobRunrRuntime runtimeBean = mock(JobRunrRuntime.class);
        WorkerTenantService tenantServiceBean = mock(WorkerTenantService.class);
        TenantExecutionService executionServiceBean = mock(TenantExecutionService.class);
        CountdownService countdownServiceBean = mock(CountdownService.class);
        return new ApplicationContextRunner()
                .withBean(JobRunrRuntime.class, () -> runtimeBean)
                .withBean(WorkerTenantService.class, () -> tenantServiceBean)
                .withBean(TenantExecutionService.class, () -> executionServiceBean)
                .withBean(CountdownService.class, () -> countdownServiceBean)
                .withUserConfiguration(
                        CountdownRegistration.class, CountdownDispatchHandler.class, CountdownJobHandler.class);
    }
}
