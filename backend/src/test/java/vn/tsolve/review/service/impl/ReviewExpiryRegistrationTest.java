package vn.tsolve.review.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.UUID;
import java.util.stream.Stream;
import org.jobrunr.jobs.mappers.JobMapper;
import org.jobrunr.scheduling.JobRequestScheduler;
import org.jobrunr.storage.InMemoryStorageProvider;
import org.jobrunr.utils.mapper.jackson.JacksonJsonMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import vn.tsolve.review.dto.ReviewExpiryJobRequest;
import vn.tsolve.worker.config.JobRunrRuntime;

class ReviewExpiryRegistrationTest {

    @ParameterizedTest
    @MethodSource("cronValues")
    void registersOneVietnamRecurringJobFromConfiguredOrDefaultCron_AC_014_1(String configured, String expected) {
        try (var storage = new InMemoryStorageProvider()) {
            storage.setJobMapper(new JobMapper(new JacksonJsonMapper()));
            var scheduler = new JobRequestScheduler(storage);
            var runtime = mock(JobRunrRuntime.class);
            when(runtime.scheduler()).thenReturn(scheduler);
            var registration = new ReviewExpiryRegistration(runtime, configured);
            registration.register();
            registration.register();
            assertThat(storage.getRecurringJobs()).singleElement().satisfies(job -> {
                assertThat(job.getId()).isEqualTo("review-job-02-expire-overdue");
                assertThat(job.getScheduleExpression()).isEqualTo(expected);
                assertThat(job.getZoneId()).isEqualTo("Asia/Ho_Chi_Minh");
            });
        }
    }

    private static Stream<Arguments> cronValues() {
        return Stream.of(
                Arguments.of(null, "0 0 * * *"),
                Arguments.of("", "0 0 * * *"),
                Arguments.of("  ", "0 0 * * *"),
                Arguments.of(" 30 1 * * * ", "30 1 * * *"));
    }

    @Test
    void refusesToStartWithAnInvalidCronNamingTheVariable_AC_014_1() {
        var runtime = mock(JobRunrRuntime.class);
        assertThatThrownBy(() -> new ReviewExpiryRegistration(runtime, "every night"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("REVIEW_EXPIRY_CRON");
    }

    @Test
    void jobRunrHonorsZeroRetriesOnTheRequestHandler_AC_014_6() {
        try (var storage = new InMemoryStorageProvider()) {
            storage.setJobMapper(new JobMapper(new JacksonJsonMapper()));
            var scheduler = new JobRequestScheduler(storage);
            var id = scheduler.enqueue(new ReviewExpiryJobRequest(UUID.randomUUID(), 1));
            assertThat(storage.getJobById(id.asUUID()).getAmountOfRetries()).isZero();
        }
    }
}
