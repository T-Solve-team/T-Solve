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
import org.jobrunr.scheduling.JobRequestScheduler;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.LoggerFactory;
import vn.tsolve.common.tenant.ThreadLocalTenantContext;
import vn.tsolve.review.dto.DeadlineNearTicket;
import vn.tsolve.review.dto.ReviewExpiryDispatchRequest;
import vn.tsolve.review.dto.ReviewExpiryJobRequest;
import vn.tsolve.review.service.ReviewDeadlineNotifier;
import vn.tsolve.review.service.ReviewDeadlineService;
import vn.tsolve.review.service.ReviewExpiryService;
import vn.tsolve.worker.config.JobRunrRuntime;
import vn.tsolve.worker.service.impl.TenantExecutionServiceImpl;
import vn.tsolve.worker.support.FixedWorkerTenantService;

class ReviewExpiryJobHandlerTest {
    private final UUID workspace = UUID.randomUUID();
    private final UUID suspended = UUID.randomUUID();
    private final FixedWorkerTenantService tenants = new FixedWorkerTenantService(
            Set.of(workspace), Set.of(suspended), new ThreadLocalTenantContext(id -> true));
    private final Clock clock = Clock.fixed(Instant.parse("2026-11-08T17:30:00Z"), ZoneOffset.UTC);
    private final ReviewExpiryService expiry = mock(ReviewExpiryService.class);
    private final JobRunrRuntime runtime = mock(JobRunrRuntime.class);
    private final JobRequestScheduler scheduler = mock(JobRequestScheduler.class);
    private final ReviewDeadlineService deadlines = mock(ReviewDeadlineService.class);
    private final ReviewDeadlineNotifier notifier = mock(ReviewDeadlineNotifier.class);
    private final ReviewExpiryJobHandler handler = new ReviewExpiryJobHandler(
            tenants, new TenantExecutionServiceImpl(tenants), expiry, deadlines, notifier, runtime, clock);

    private DeadlineNearTicket near(String key) {
        return new DeadlineNearTicket(
                UUID.randomUUID(), key, "T", UUID.randomUUID(), "HELP", LocalDate.of(2026, 11, 10));
    }

    @Test
    void AC_020_4_tellsEveryTicketNearItsDeadlineAfterTheExpiryInsideTheWorkspace() {
        var first = near("A");
        var second = near("B");
        when(deadlines.deadlineNear(LocalDate.of(2026, 11, 9))).thenAnswer(call -> {
            assertThat(tenants.currentWorkspaceId()).contains(workspace);
            return List.of(first, second);
        });

        handler.run(new ReviewExpiryJobRequest(workspace, 1));

        var order = inOrder(expiry, notifier);
        order.verify(expiry).expireOverdue(LocalDate.of(2026, 11, 9));
        order.verify(notifier).deadlineNear(first);
        order.verify(notifier).deadlineNear(second);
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

            handler.run(new ReviewExpiryJobRequest(workspace, 1));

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

        handler.run(new ReviewExpiryJobRequest(workspace, 1));

        verify(expiry, times(1)).expireOverdue(LocalDate.of(2026, 11, 9));
        verifyNoInteractions(runtime, notifier);
    }

    @Test
    void AC_020_4_noDeadlineNoticesWhenTheExpiryFailedAndWillRetry() {
        when(runtime.scheduler()).thenReturn(scheduler);
        when(expiry.expireOverdue(LocalDate.of(2026, 11, 9))).thenThrow(new IllegalStateException("x"));

        handler.run(new ReviewExpiryJobRequest(workspace, 1));

        verifyNoInteractions(deadlines, notifier);
    }

    @Test
    void expiresInsideTheWorkspaceUsingTheVietnamDate_AC_014_3() {
        when(expiry.expireOverdue(LocalDate.of(2026, 11, 9))).thenAnswer(call -> {
            assertThat(tenants.currentWorkspaceId()).contains(workspace);
            return Map.of();
        });
        handler.run(new ReviewExpiryJobRequest(workspace, 1));
        verify(expiry).expireOverdue(LocalDate.of(2026, 11, 9));
        assertThat(tenants.currentWorkspaceId()).isEmpty();
        verifyNoInteractions(runtime);
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2})
    void schedulesTheNextAttemptFifteenMinutesLater_AC_014_6(int attempt) {
        when(runtime.scheduler()).thenReturn(scheduler);
        when(expiry.expireOverdue(LocalDate.of(2026, 11, 9))).thenThrow(new IllegalStateException("private SQL value"));
        handler.run(new ReviewExpiryJobRequest(workspace, attempt));
        verify(scheduler)
                .schedule(clock.instant().plusSeconds(900), new ReviewExpiryJobRequest(workspace, attempt + 1));
        assertThat(tenants.currentWorkspaceId()).isEmpty();
    }

    @Test
    void stopsAfterTheThirdAttempt_AC_014_6() {
        when(expiry.expireOverdue(LocalDate.of(2026, 11, 9))).thenThrow(new IllegalStateException("private SQL value"));
        handler.run(new ReviewExpiryJobRequest(workspace, 3));
        verifyNoInteractions(runtime);
    }

    @Test
    void failureLogsContainNoExceptionMessageOrStackTrace_AC_014_6() {
        Logger logger = (Logger) LoggerFactory.getLogger(ReviewExpiryJobHandler.class);
        var events = new ListAppender<ILoggingEvent>();
        events.start();
        logger.addAppender(events);
        try {
            when(expiry.expireOverdue(LocalDate.of(2026, 11, 9)))
                    .thenThrow(new IllegalStateException("private SQL ticket content"));
            handler.run(new ReviewExpiryJobRequest(workspace, 3));
            assertThat(events.list).hasSize(2).allSatisfy(event -> {
                assertThat(event.getFormattedMessage())
                        .contains(workspace.toString())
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
        when(scheduler.schedule(clock.instant().plusSeconds(900), new ReviewExpiryJobRequest(workspace, 2)))
                .thenThrow(failure);
        assertThatThrownBy(() -> handler.run(new ReviewExpiryJobRequest(workspace, 1)))
                .isSameAs(failure);
    }

    @Test
    void skipsSuspendedAndUnknownWorkspacesWithoutRetry_AC_014_7() {
        handler.run(new ReviewExpiryJobRequest(suspended, 1));
        handler.run(new ReviewExpiryJobRequest(UUID.randomUUID(), 1));
        verifyNoInteractions(expiry, runtime);
        assertThat(tenants.currentWorkspaceId()).isEmpty();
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
