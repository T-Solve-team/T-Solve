package vn.tsolve.jiraapp.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.Logger;
import vn.tsolve.ai.exception.AiUnavailableException;
import vn.tsolve.chatbot.exception.ChatbotProjectNotActiveException;

class JiraAppJobsTest {

    @Test
    @Timeout(120)
    void aTimedOutJobGivesItsThreadBack_AC_010_17() throws Exception {
        var pool = JiraAppJobs.pool(1, "JIRA_APP_ASK_THREADS", "test-");
        var started = new CountDownLatch(1);
        var interrupted = new CountDownLatch(1);
        try {
            var future = JiraAppJobs.supply(
                    () -> {
                        started.countDown();
                        try {
                            Thread.sleep(600_000);
                        } catch (InterruptedException e) {
                            interrupted.countDown();
                        }
                        return "late";
                    },
                    pool);
            started.await();

            // What orTimeout does at the deadline; no clock in a unit test (BUG_173).
            future.completeExceptionally(new TimeoutException());

            assertThat(interrupted.await(60, TimeUnit.SECONDS)).isTrue();
            assertThat(JiraAppJobs.supply(() -> "next", pool).get(60, TimeUnit.SECONDS))
                    .isEqualTo("next");
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void aJobDeadlineMustEndBeforeTheJiraAppStopsPolling_AC_010_17() {
        assertThat(JiraAppJobs.jobTimeout(Duration.ofSeconds(70), "JIRA_APP_ASK_TIMEOUT"))
                .isEqualTo(Duration.ofSeconds(70));
        for (var timeout :
                new Duration[] {Duration.ofSeconds(-1), Duration.ZERO, Duration.ofSeconds(71), Duration.ofSeconds(301)
                }) {
            assertThatThrownBy(() -> JiraAppJobs.jobTimeout(timeout, "JIRA_APP_ASK_TIMEOUT"))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageStartingWith("JIRA_APP_ASK_TIMEOUT");
        }
    }

    @Test
    void aTimedOutJobThatNeverStartedIsCancelled_AC_010_17() {
        var queued = new AtomicReference<Runnable>();
        var future = JiraAppJobs.supply(() -> "never", queued::set);

        future.completeExceptionally(new TimeoutException());

        assertThat(((FutureTask<?>) queued.get()).isCancelled()).isTrue();
    }

    @Test
    void aTimeoutAfterTheJobWasAlreadyCancelledDoesNotPurgeThePool_AC_010_17() {
        ThreadPoolExecutor pool = mock(ThreadPoolExecutor.class);
        var queued = new AtomicReference<Runnable>();
        doAnswer(call -> {
                    queued.set(call.getArgument(0));
                    return null;
                })
                .when(pool)
                .execute(any());
        var future = JiraAppJobs.supply(() -> "never", pool);
        ((FutureTask<?>) queued.get()).cancel(true);

        future.completeExceptionally(new TimeoutException());

        verify(pool, never()).purge();
    }

    @Test
    void keepsOnlyTheCodeOfARefusal_AC_010_17() {
        assertThat(JiraAppJobs.refusalCode(new CompletionException(new ChatbotProjectNotActiveException())))
                .isEqualTo("MSG08");
        assertThat(JiraAppJobs.refusalCode(new AiUnavailableException())).isNull();
        assertThat(JiraAppJobs.refusalCode(new TimeoutException())).isNull();
    }

    @ParameterizedTest
    @ValueSource(classes = {CompletionException.class, ExecutionException.class})
    void logsTheTypeOfAWrapperThatHasNoCause_AC_010_17(Class<? extends Exception> wrapper) throws Exception {
        Logger log = mock(Logger.class);
        UUID id = UUID.randomUUID();
        Exception noCause =
                wrapper.getConstructor(String.class, Throwable.class).newInstance("private", null);

        JiraAppJobs.logFailure(log, "Jira App job", id, noCause);

        verify(log).warn("{} {}: error type {}", "Jira App job", id, wrapper.getSimpleName());
    }
}
