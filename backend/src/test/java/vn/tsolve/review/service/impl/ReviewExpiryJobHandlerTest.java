package vn.tsolve.review.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.lang.reflect.RecordComponent;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.jobrunr.scheduling.JobRequestScheduler;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.LoggerFactory;
import vn.tsolve.common.tenant.ThreadLocalTenantContext;
import vn.tsolve.review.dto.DeadlineNearTicket;
import vn.tsolve.review.dto.ReviewExpiryDispatchRequest;
import vn.tsolve.review.dto.ReviewExpiryJobRequest;
import vn.tsolve.review.service.ReviewDeadlineNotifier;
import vn.tsolve.review.service.ReviewDeadlineService;
import vn.tsolve.review.service.ReviewExpiryService;
import vn.tsolve.support.FixedWorkingHours;
import vn.tsolve.worker.config.JobRunrRuntime;
import vn.tsolve.worker.service.impl.TenantExecutionServiceImpl;
import vn.tsolve.worker.support.FixedWorkerTenantService;

class ReviewExpiryJobHandlerTest {
    private static final UUID WORKSPACE = UUID.randomUUID();
    private static final UUID SUSPENDED = UUID.randomUUID();
    private final FixedWorkerTenantService tenants = new FixedWorkerTenantService(
            Set.of(WORKSPACE), Set.of(SUSPENDED), new ThreadLocalTenantContext(id -> true));
    private final Clock clock = Clock.fixed(Instant.parse("2026-11-08T17:30:00Z"), ZoneOffset.UTC);
    private final ReviewExpiryService expiry = mock(ReviewExpiryService.class);
    private final JobRunrRuntime runtime = mock(JobRunrRuntime.class);
    private final JobRequestScheduler scheduler = mock(JobRequestScheduler.class);
    private final ReviewDeadlineService deadlines = mock(ReviewDeadlineService.class);
    private final ReviewDeadlineNotifier notifier = mock(ReviewDeadlineNotifier.class);
    private final ReviewExpiryJobHandler handler = new ReviewExpiryJobHandler(
            tenants,
            new TenantExecutionServiceImpl(tenants),
            expiry,
            deadlines,
            notifier,
            runtime,
            clock,
            FixedWorkingHours.DEFAULT);

    private DeadlineNearTicket near(String key) {
        return new DeadlineNearTicket(
                UUID.randomUUID(), key, "T", UUID.randomUUID(), "HELP", LocalDate.of(2026, 11, 10));
    }

    @ParameterizedTest
    @ValueSource(ints = {9, 1})
    void defersEarlyStartUntilWorkspaceMidnight_AC_014_3_BUG_642(int secondsEarly) {
        Instant midnight = Instant.parse("2026-12-03T17:00:00Z");
        Clock jobClock = mock(Clock.class);
        when(jobClock.instant()).thenReturn(midnight.minusSeconds(secondsEarly), midnight);
        when(runtime.scheduler()).thenReturn(scheduler);
        var job = new ReviewExpiryJobHandler(
                tenants,
                new TenantExecutionServiceImpl(tenants),
                expiry,
                deadlines,
                notifier,
                runtime,
                jobClock,
                FixedWorkingHours.DEFAULT);
        var request = new ReviewExpiryJobRequest(WORKSPACE, 1);

        job.run(request);

        verify(scheduler).schedule(midnight, request);
        verifyNoInteractions(expiry, deadlines, notifier);
        assertThat(tenants.currentWorkspaceId()).isEmpty();

        job.run(request);

        verify(expiry).expireOverdue(LocalDate.of(2026, 12, 4));
        verify(deadlines).deadlineNear(LocalDate.of(2026, 12, 4));
    }

    @Test
    void expiresUsingVietnamDateAndNotifiesDeadlineNearInsideWorkspace_AC_014_3_AC_020_4() {
        var first = near("A");
        var second = near("B");
        when(expiry.expireOverdue(LocalDate.of(2026, 11, 9))).thenAnswer(call -> {
            assertThat(tenants.currentWorkspaceId()).contains(WORKSPACE);
            return Map.of();
        });
        when(deadlines.deadlineNear(LocalDate.of(2026, 11, 9))).thenAnswer(call -> {
            assertThat(tenants.currentWorkspaceId()).contains(WORKSPACE);
            return List.of(first, second);
        });

        handler.run(new ReviewExpiryJobRequest(WORKSPACE, 1));

        var order = inOrder(expiry, notifier);
        order.verify(expiry).expireOverdue(LocalDate.of(2026, 11, 9));
        order.verify(notifier).deadlineNear(first);
        order.verify(notifier).deadlineNear(second);
        assertThat(tenants.currentWorkspaceId()).isEmpty();
        verifyNoInteractions(runtime);
    }

    @Test
    void AC_020_5_aFailedNotifyIsLoggedWithTheTicketUuidOnlyAndTheLoopContinues() {
        Logger logger = (Logger) LoggerFactory.getLogger(ReviewExpiryJobHandler.class);
        var events = new ListAppender<ILoggingEvent>();
        events.start();
        logger.addAppender(events);
        try {
            var first = near("A");
            var second = near("B");
            when(deadlines.deadlineNear(LocalDate.of(2026, 11, 9))).thenReturn(List.of(first, second));
            doThrow(new IllegalStateException("private reason a@example.test"))
                    .when(notifier)
                    .deadlineNear(first);

            handler.run(new ReviewExpiryJobRequest(WORKSPACE, 1));

            verify(notifier).deadlineNear(second);
            verify(expiry, times(1)).expireOverdue(LocalDate.of(2026, 11, 9));
            verifyNoInteractions(runtime);
            assertThat(events.list).hasSize(1).allSatisfy(event -> {
                assertThat(event.getFormattedMessage())
                        .contains(first.ticketId().toString(), IllegalStateException.class.getSimpleName())
                        .doesNotContain("private reason")
                        .doesNotContain("example.test");
                assertThat(event.getThrowableProxy()).isNull();
            });
        } finally {
            logger.detachAppender(events);
            events.stop();
        }
    }

    @Test
    void AC_020_5_aFailedDeadlineLookupNeverRetriesTheExpiry() {
        when(deadlines.deadlineNear(LocalDate.of(2026, 11, 9))).thenThrow(new IllegalStateException("db"));

        handler.run(new ReviewExpiryJobRequest(WORKSPACE, 1));

        verify(expiry, times(1)).expireOverdue(LocalDate.of(2026, 11, 9));
        verifyNoInteractions(runtime, notifier);
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2})
    void schedulesTheNextAttemptFifteenMinutesLaterWithoutDeadlineNotices_AC_014_6_AC_020_4(int attempt) {
        when(runtime.scheduler()).thenReturn(scheduler);
        when(expiry.expireOverdue(LocalDate.of(2026, 11, 9))).thenThrow(new IllegalStateException("private SQL value"));

        handler.run(new ReviewExpiryJobRequest(WORKSPACE, attempt));

        verify(scheduler)
                .schedule(clock.instant().plusSeconds(900), new ReviewExpiryJobRequest(WORKSPACE, attempt + 1));
        verifyNoInteractions(deadlines, notifier);
        assertThat(tenants.currentWorkspaceId()).isEmpty();
    }

    @Test
    void stopsAfterTheThirdAttemptAndLogsNoExceptionMessageOrStackTrace_AC_014_6() {
        Logger logger = (Logger) LoggerFactory.getLogger(ReviewExpiryJobHandler.class);
        var events = new ListAppender<ILoggingEvent>();
        events.start();
        logger.addAppender(events);
        try {
            when(expiry.expireOverdue(LocalDate.of(2026, 11, 9)))
                    .thenThrow(new IllegalStateException("private SQL ticket content"));
            handler.run(new ReviewExpiryJobRequest(WORKSPACE, 3));
            verifyNoInteractions(runtime, deadlines, notifier);
            assertThat(events.list).hasSize(2).allSatisfy(event -> {
                assertThat(event.getFormattedMessage())
                        .contains(WORKSPACE.toString())
                        .doesNotContain("private SQL ticket content");
                assertThat(event.getThrowableProxy()).isNull();
            });
            assertThat(events.list.getFirst().getFormattedMessage())
                    .contains("3", IllegalStateException.class.getName());
        } finally {
            logger.detachAppender(events);
            events.stop();
        }
    }

    @Test
    void propagatesRetrySchedulingFailure_AC_014_6() {
        when(runtime.scheduler()).thenReturn(scheduler);
        when(expiry.expireOverdue(LocalDate.of(2026, 11, 9))).thenThrow(new IllegalStateException("expiry failed"));
        var failure = new IllegalStateException("scheduler failed");
        when(scheduler.schedule(clock.instant().plusSeconds(900), new ReviewExpiryJobRequest(WORKSPACE, 2)))
                .thenThrow(failure);
        assertThatThrownBy(() -> handler.run(new ReviewExpiryJobRequest(WORKSPACE, 1)))
                .isSameAs(failure);
    }

    @ParameterizedTest
    @MethodSource("inactiveWorkspaces")
    void skipsSuspendedAndUnknownWorkspacesWithoutRetry_AC_014_7(UUID inactiveWorkspace) {
        handler.run(new ReviewExpiryJobRequest(inactiveWorkspace, 1));
        verifyNoInteractions(expiry, runtime, deadlines, notifier);
        assertThat(tenants.currentWorkspaceId()).isEmpty();
    }

    private static Stream<Arguments> inactiveWorkspaces() {
        return Stream.of(Arguments.of(SUSPENDED), Arguments.of(UUID.randomUUID()));
    }

    @Test
    void payloadsContainOnlyWorkspaceAndAttempt_AC_014_8() {
        assertThat(ReviewExpiryJobRequest.class.getRecordComponents())
                .extracting(RecordComponent::getName)
                .containsExactly("workspaceId", "attempt");
        assertThat(ReviewExpiryJobRequest.class.getRecordComponents())
                .extracting(RecordComponent::getType)
                .containsExactly(UUID.class, int.class);
        assertThat(ReviewExpiryDispatchRequest.class.getRecordComponents()).isEmpty();
    }
}
