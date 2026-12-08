package vn.tsolve.notification.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.jobrunr.jobs.mappers.JobMapper;
import org.jobrunr.scheduling.JobRequestScheduler;
import org.jobrunr.storage.InMemoryStorageProvider;
import org.jobrunr.utils.mapper.jackson.JacksonJsonMapper;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import vn.tsolve.notification.job.NotificationRetentionRegistration;
import vn.tsolve.worker.config.JobRunrRuntime;

class NotificationRetentionConfigTest {

    @Test
    void AC_006_2_defaultsAndRejectsInvalidSettingAtStartup() {
        assertThat(NotificationRetentionProperties.days(null)).isEqualTo(90);
        assertThat(NotificationRetentionProperties.days("")).isEqualTo(90);
        assertThat(NotificationRetentionProperties.days("   ")).isEqualTo(90);
        assertThat(NotificationRetentionProperties.days("1")).isEqualTo(1);
        assertThat(NotificationRetentionProperties.days(" 30 ")).isEqualTo(30);
        for (String invalid : new String[] {"0", "-5", "abc", "1.5", "30d", "9 9", "+", "١٢"}) {
            assertThatThrownBy(() -> NotificationRetentionProperties.days(invalid))
                    .as(invalid)
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("NOTIFICATION_RETENTION_DAYS");
        }
    }

    @Test
    void AC_006_2_aNumberBeyondTheIntegerRangeIsStillAWholeNumberOfAtLeastOne() {
        assertThat(NotificationRetentionProperties.days("99999999999999999999")).isEqualTo(Integer.MAX_VALUE);
    }

    @Test
    void AC_006_2_theApplicationFailsToStartWithAnInvalidValueAndStartsWithTheDefault() {
        var runner = new ApplicationContextRunner().withUserConfiguration(NotificationRetentionProperties.class);

        runner.withPropertyValues("NOTIFICATION_RETENTION_DAYS=0")
                .run(context -> assertThat(context.getStartupFailure())
                        .hasRootCauseInstanceOf(IllegalStateException.class)
                        .rootCause()
                        .hasMessageContaining("NOTIFICATION_RETENTION_DAYS"));
        runner.run(context -> assertThat(
                        context.getBean(NotificationRetentionProperties.class).days())
                .isEqualTo(90));
        runner.withPropertyValues("NOTIFICATION_RETENTION_DAYS=").run(context -> assertThat(
                        context.getBean(NotificationRetentionProperties.class).days())
                .isEqualTo(90));
        runner.withPropertyValues("NOTIFICATION_RETENTION_DAYS=7").run(context -> assertThat(
                        context.getBean(NotificationRetentionProperties.class).days())
                .isEqualTo(7));
    }

    @Test
    void AC_006_1_registersOneNightlyJobAtMidnightInVietnam() {
        try (var storage = new InMemoryStorageProvider()) {
            storage.setJobMapper(new JobMapper(new JacksonJsonMapper()));
            var runtime = mock(JobRunrRuntime.class);
            when(runtime.scheduler()).thenReturn(new JobRequestScheduler(storage));
            var registration = new NotificationRetentionRegistration(runtime);

            registration.register();
            registration.register();

            assertThat(storage.getRecurringJobs()).singleElement().satisfies(job -> {
                assertThat(job.getId()).isEqualTo("notification-retention");
                assertThat(job.getScheduleExpression()).isEqualTo("0 0 * * *");
                assertThat(job.getZoneId()).isEqualTo("Asia/Ho_Chi_Minh");
            });
        }
    }
}
