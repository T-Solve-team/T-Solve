package vn.tsolve.jiraapp.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.lang.reflect.Constructor;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Queue;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import vn.tsolve.ai.exception.AiUnavailableException;
import vn.tsolve.chatbot.answer.dto.ChatbotAnswerResponse;
import vn.tsolve.chatbot.answer.dto.ChatbotAnswerResponse.Outcome;
import vn.tsolve.chatbot.answer.dto.ChatbotQuestionRequest;
import vn.tsolve.chatbot.answer.dto.ChatbotTurnRequest;
import vn.tsolve.chatbot.answer.service.ChatbotAnswerService;
import vn.tsolve.chatbot.exception.ChatbotProjectNotActiveException;
import vn.tsolve.chatbot.rating.entity.ChatbotRating;
import vn.tsolve.chatbot.rating.exception.ChatbotAnswerNotFoundException;
import vn.tsolve.common.exception.NotFoundException;
import vn.tsolve.common.security.JiraAppPrincipal;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.common.tenant.ThreadLocalTenantContext;
import vn.tsolve.identity.signin.port.PlatformTenantScope;
import vn.tsolve.jiraapp.dto.JiraAppJobStatus;
import vn.tsolve.jiraapp.dto.JiraAppQuestionJobResult;
import vn.tsolve.jiraapp.dto.JiraAppQuestionRequest;
import vn.tsolve.jiraapp.dto.JiraAppRatingRequest;
import vn.tsolve.jiraapp.dto.JiraAskerEligibility.Status;
import vn.tsolve.jiraapp.exception.JiraAppQuestionJobNotFoundException;
import vn.tsolve.jiraapp.exception.JiraIssueAccessDeniedException;
import vn.tsolve.jiraapp.exception.JiraSiteNotConnectedException;
import vn.tsolve.jiraapp.service.JiraAskerLookup;
import vn.tsolve.jiraapp.service.JiraWorkspaceLookup;
import vn.tsolve.project.service.ProjectService;

class JiraAppQuestionServiceImplTest {

    // Any Jira user, linked to T-Solve or not: Ask T-Solve needs no sign-in (KAN-294).
    private static final JiraAppPrincipal CALLER = new JiraAppPrincipal("cloud-1", "jira-1", null, "DP");
    private static final UUID PROJECT = UUID.fromString("30000000-0000-0000-0000-000000000001");
    private static final ChatbotAnswerResponse ANSWER = new ChatbotAnswerResponse(
            UUID.fromString("70000000-0000-0000-0000-000000000001"),
            Outcome.ANSWERED,
            "Restart the VPN [1]",
            List.of());

    private static final UUID WORKSPACE = UUID.fromString("20000000-0000-0000-0000-000000000001");

    private final JiraWorkspaceLookup workspaces = mock(JiraWorkspaceLookup.class);
    private final PlatformTenantScope tenantScope = new PlatformTenantScope(new ThreadLocalTenantContext(id -> true));
    private final ProjectService projects = mock(ProjectService.class);
    private final JiraAskerLookup askers = mock(JiraAskerLookup.class);
    private final ChatbotAnswerService answers = mock(ChatbotAnswerService.class);
    private final Queue<Runnable> queued = new ArrayDeque<>();
    private final Queue<Runnable> completions = new ArrayDeque<>();
    private boolean rejectTasks;
    private boolean rejectCompletions;
    private final Executor executor = task -> {
        if (rejectTasks) {
            throw new RejectedExecutionException("private executor error");
        }
        queued.add(task);
    };
    // Production falls back to a new virtual thread; inline here keeps the test synchronous.
    private final Executor completionExecutor = JiraAppJobCompletions.withFallback(
            task -> {
                if (rejectCompletions) throw new RejectedExecutionException("private completion error");
                completions.add(task);
            },
            Runnable::run);
    private final InMemoryAskJobStore jobs = new InMemoryAskJobStore();
    private final AtomicReference<CompletableFuture<ChatbotAnswerResponse>> pending = new AtomicReference<>();
    private final Logger logger = (Logger) LoggerFactory.getLogger(JiraAppQuestionServiceImpl.class);
    private final ListAppender<ILoggingEvent> appender = new ListAppender<>();

    @BeforeEach
    void registerTheSiteAndProject() {
        appender.start();
        logger.addAppender(appender);
        when(workspaces.workspaceOf("cloud-1")).thenReturn(Optional.of(WORKSPACE));
        when(projects.findActivePublicIdByJiraProjectKey("DP")).thenReturn(Optional.of(PROJECT));
    }

    @AfterEach
    void stopCapturingLogs() {
        logger.detachAppender(appender);
        appender.stop();
    }

    @Test
    void answers503Msg06WhenRedisCannotCreateTheJob_AC_010_4_AC_010_18() {
        jobs.failCreates = true;

        assertThatThrownBy(() -> service(Duration.ofSeconds(60))
                        .start(CALLER, new JiraAppQuestionRequest("private question", List.of())))
                .isInstanceOfSatisfying(AiUnavailableException.class, e -> {
                    assertThat(e.getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
                    assertThat(e.getCode()).isEqualTo("MSG06");
                });
        verifyNoInteractions(answers);
        assertThat(queued).isEmpty();
        assertThat(jobs.records).isEmpty();
        assertOnlyLog(jobs.lastCreateId, "RedisConnectionFailureException");
    }

    @Test
    void answers503Msg06WhenRedisCannotReadTheJob_AC_010_4_AC_010_18() {
        UUID id = UUID.randomUUID();
        jobs.failReads = true;

        assertThatThrownBy(() -> service(Duration.ofSeconds(60)).result(CALLER, id))
                .isInstanceOfSatisfying(AiUnavailableException.class, e -> {
                    assertThat(e.getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
                    assertThat(e.getCode()).isEqualTo("MSG06");
                });
        assertOnlyLog(id, "RedisConnectionFailureException");
    }

    @Test
    void schedulesTheCompletionApartFromTheAskPoolWithoutWaitingForQueuedCalls_AC_010_4_AC_010_17() {
        when(answers.askForProject(any(), any(), any(), any())).thenReturn(ANSWER);
        var service = service(Duration.ofSeconds(60));
        var first = service.start(CALLER, new JiraAppQuestionRequest("first", List.of()));
        var firstCall = pending.get();
        var second = service.start(CALLER, new JiraAppQuestionRequest("second", List.of()));

        queued.remove().run();

        assertThat(firstCall).isCompletedWithValue(ANSWER);
        assertThat(service.result(CALLER, first.jobId()).status()).isEqualTo(JiraAppJobStatus.PENDING);
        assertThat(queued).hasSize(1);
        assertThat(completions).hasSize(1);
        completions.remove().run();
        assertThat(service.result(CALLER, first.jobId()))
                .isEqualTo(new JiraAppQuestionJobResult(JiraAppJobStatus.DONE, ANSWER));
        assertThat(service.result(CALLER, second.jobId()).status()).isEqualTo(JiraAppJobStatus.PENDING);
        assertThat(queued).hasSize(1);
    }

    @Test
    void recordsFailedOnTimeoutOffTheCompletingThreadAndIgnoresALateAnswer_AC_010_4_AC_010_8_AC_010_17() {
        var service = service(Duration.ofSeconds(60));
        var job = service.start(CALLER, new JiraAppQuestionRequest("q", List.of()));

        pending.get().completeExceptionally(new TimeoutException("private timeout"));

        assertThat(service.result(CALLER, job.jobId()).status()).isEqualTo(JiraAppJobStatus.PENDING);
        assertThat(queued).hasSize(1);
        assertThat(completions).hasSize(1);
        completions.remove().run();
        assertThat(service.result(CALLER, job.jobId()))
                .isEqualTo(new JiraAppQuestionJobResult(JiraAppJobStatus.FAILED, null));
        assertThat(pending.get().complete(ANSWER)).isFalse();
        queued.remove().run();
        verifyNoInteractions(answers);
        assertThat(service.result(CALLER, job.jobId()).status()).isEqualTo(JiraAppJobStatus.FAILED);
        assertOnlyLog(job.jobId(), "TimeoutException");
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void completesThroughTheFallbackWhenTheCompletionPoolRejectsTheCallback_AC_010_4_AC_010_17(boolean timeout) {
        var service = service(Duration.ofSeconds(60));
        var job = service.start(CALLER, new JiraAppQuestionRequest("q", List.of()));
        rejectCompletions = true;

        if (timeout) {
            pending.get().completeExceptionally(new TimeoutException("private timeout"));
        } else {
            pending.get().complete(ANSWER);
        }

        assertThat(service.result(CALLER, job.jobId()))
                .isEqualTo(new JiraAppQuestionJobResult(
                        timeout ? JiraAppJobStatus.FAILED : JiraAppJobStatus.DONE, timeout ? null : ANSWER));
        assertThat(appender.list).allSatisfy(event -> {
            assertThat(event.getFormattedMessage()).doesNotContain("private", ANSWER.text());
            assertThat(event.getThrowableProxy()).isNull();
        });
    }

    static Stream<Arguments> chatbotFailures() {
        return Stream.of(
                Arguments.of(new AiUnavailableException(), null),
                Arguments.of(new ChatbotProjectNotActiveException(), "MSG08"));
    }

    @ParameterizedTest
    @MethodSource("chatbotFailures")
    void recordsFailedWithTheRefusalCodeAndLogsTheChatbotFailure_AC_010_4_AC_010_8_AC_010_12_AC_010_17(
            RuntimeException failure, String code) {
        when(answers.askForProject(any(), any(), any(), any())).thenThrow(failure);
        var service = service(Duration.ofSeconds(60));
        var job = service.start(CALLER, new JiraAppQuestionRequest("q", List.of()));

        runQueuedTasks();

        assertThat(service.result(CALLER, job.jobId()))
                .isEqualTo(new JiraAppQuestionJobResult(JiraAppJobStatus.FAILED, null, code));
        assertOnlyLog(job.jobId(), failure.getClass().getSimpleName());
    }

    @Test
    void unwrapsNestedCompletionAndExecutionExceptionsForLogging_AC_010_12_AC_010_17() {
        var job = service(Duration.ofSeconds(60)).start(CALLER, new JiraAppQuestionRequest("q", List.of()));

        pending.get()
                .completeExceptionally(new CompletionException(
                        new ExecutionException(new CompletionException(new TimeoutException("private timeout")))));
        runQueuedTasks();

        assertOnlyLog(job.jobId(), "TimeoutException");
    }

    private void assertOnlyLog(UUID id, String errorType) {
        assertThat(appender.list).singleElement().satisfies(event -> {
            assertThat(event.getFormattedMessage())
                    .isEqualTo("Jira App question job " + id + ": error type " + errorType);
            assertThat(event.getThrowableProxy()).isNull();
        });
    }

    private void runQueuedTasks() {
        while (!queued.isEmpty()) {
            queued.remove().run();
        }
        while (!completions.isEmpty()) {
            completions.remove().run();
        }
    }

    @Test
    void asksOnItsOwnPoolNotTheSharedTaskExecutor_BUG_183() {
        Constructor<?> springConstructor = Arrays.stream(JiraAppQuestionServiceImpl.class.getConstructors())
                .filter(constructor -> constructor.isAnnotationPresent(Autowired.class))
                .findFirst()
                .orElseThrow();

        assertThat(springConstructor.getParameterTypes()).doesNotContain(Executor.class);
    }

    @ParameterizedTest
    @CsvSource({"3, JIRA_APP_ASK_THREADS, jira-app-ask-", "4, JIRA_APP_REWRITE_THREADS, jira-app-rewrite-"})
    void buildsABoundedPoolThatRefusesWhenFull_AC_007_8_BUG_183(int threads, String variable, String prefix) {
        ThreadPoolExecutor pool = JiraAppJobs.pool(threads, variable, prefix);
        try {
            assertThat(pool.getCorePoolSize()).isEqualTo(threads);
            assertThat(pool.getMaximumPoolSize()).isEqualTo(threads);
            assertThat(pool.getQueue().remainingCapacity()).isEqualTo(threads);
            assertThat(pool.getRejectedExecutionHandler()).isInstanceOf(ThreadPoolExecutor.AbortPolicy.class);
            var thread = pool.getThreadFactory().newThread(() -> {});
            assertThat(thread.isDaemon()).isTrue();
            assertThat(thread.getName()).startsWith(prefix);
        } finally {
            pool.shutdownNow();
        }
        assertThatThrownBy(() -> JiraAppJobs.pool(0, variable, prefix))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(variable + " must be positive");
    }

    @Test
    void refusesAFullPoolAndDeletesTheJob_AC_010_18_BUG_183() {
        Executor full = task -> {
            throw new RejectedExecutionException();
        };
        var service = new JiraAppQuestionServiceImpl(
                workspaces,
                tenantScope,
                projects,
                askers,
                answers,
                jobs,
                full,
                completionExecutor,
                Duration.ofSeconds(60));

        assertThatThrownBy(() -> service.start(CALLER, new JiraAppQuestionRequest("q", List.of())))
                .isInstanceOfSatisfying(AiUnavailableException.class, e -> {
                    assertThat(e.getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
                    assertThat(e.getCode()).isEqualTo("MSG06");
                });
        assertThat(jobs.records).isEmpty();
        assertThat(jobs.created).isEqualTo(1);
        verifyNoInteractions(answers);
        assertThat(jobs.records).isEmpty();
        assertThat(queued).isEmpty();
    }

    @Test
    void staysUnavailableAndLogsBothFailuresWhenTheCleanupOfAFullPoolFails_AC_010_18() {
        jobs.failDeletes = true;
        Executor full = task -> {
            throw new RejectedExecutionException();
        };
        var service = new JiraAppQuestionServiceImpl(
                workspaces,
                tenantScope,
                projects,
                askers,
                answers,
                jobs,
                full,
                completionExecutor,
                Duration.ofSeconds(60));

        assertThatThrownBy(() -> service.start(CALLER, new JiraAppQuestionRequest("q", List.of())))
                .isInstanceOf(AiUnavailableException.class);

        assertThat(appender.list)
                .extracting(ILoggingEvent::getFormattedMessage)
                .containsExactly(
                        "Jira App question job " + jobs.lastCreateId + ": error type IllegalStateException",
                        "Jira App question job " + jobs.lastCreateId + ": error type EXECUTOR_BUSY");
        assertThat(jobs.records).hasSize(1);
        verifyNoInteractions(answers);
    }

    @Test
    @Timeout(60)
    void asksOnItsOwnPoolWhenCreatedByTheContainer_AC_010_4_AC_010_17() throws Exception {
        AtomicReference<String> askThread = new AtomicReference<>();
        when(answers.askForProject(any(), any(), any(), any())).thenAnswer(call -> {
            askThread.set(Thread.currentThread().getName());
            return ANSWER;
        });
        var ownCompletions = new JiraAppJobCompletions();
        var created = new JiraAppQuestionServiceImpl(
                workspaces, tenantScope, projects, askers, answers, jobs, ownCompletions, 1, "30s");
        try {
            var job = created.start(CALLER, new JiraAppQuestionRequest("q", List.of()));
            jobs.updated.await();

            assertThat(created.result(CALLER, job.jobId()))
                    .isEqualTo(new JiraAppQuestionJobResult(JiraAppJobStatus.DONE, ANSWER));
            assertThat(askThread.get()).startsWith("jira-app-ask-");
        } finally {
            created.stop();
            ownCompletions.stop();
        }
    }

    @Test
    void stopsThePoolItAsksOn_AC_010_17() {
        ExecutorService pool = mock(ExecutorService.class);
        var service = new JiraAppQuestionServiceImpl(
                workspaces,
                tenantScope,
                projects,
                askers,
                answers,
                jobs,
                pool,
                completionExecutor,
                Duration.ofSeconds(60));

        service.stop();

        verify(pool).shutdownNow();
    }

    @Test
    void leavesAnExecutorThatIsNotAPoolRunning_AC_010_17() {
        Executor plain = mock(Executor.class);
        var service = new JiraAppQuestionServiceImpl(
                workspaces,
                tenantScope,
                projects,
                askers,
                answers,
                jobs,
                plain,
                completionExecutor,
                Duration.ofSeconds(60));

        service.stop();

        verifyNoInteractions(plain);
    }

    @Test
    void returnsAJobBeforeTheChatbotAnswersThenPendingBecomesDone_AC_010_4_BUG_343() {
        List<ChatbotTurnRequest> history = List.of(new ChatbotTurnRequest("VPN fails", "Check the client [1]"));
        when(answers.askForProject(any(), any(), any(), any())).thenReturn(ANSWER);
        var service = service(Duration.ofSeconds(60));

        var job = service.start(CALLER, new JiraAppQuestionRequest("Still failing", history));

        assertThat(job.jobId()).isNotNull();
        assertThat(service.result(CALLER, job.jobId()))
                .isEqualTo(new JiraAppQuestionJobResult(JiraAppJobStatus.PENDING, null));
        assertThat(pending.get()).isNotCompleted();
        verifyNoInteractions(answers);
        runQueuedTasks();
        assertThat(service.result(CALLER, job.jobId()))
                .isEqualTo(new JiraAppQuestionJobResult(JiraAppJobStatus.DONE, ANSWER));
        verify(answers)
                .askForProject(PROJECT, null, Optional.empty(), new ChatbotQuestionRequest("Still failing", history));
    }

    static Stream<Arguments> askers() {
        TSolveUser linked = new TSolveUser(UUID.randomUUID(), "an@t-solve.vn", "An", java.util.Set.of());
        List<ChatbotTurnRequest> turns = List.of(new ChatbotTurnRequest("VPN fails", "Check the client [1]"));
        return Stream.of(
                Arguments.of(Optional.of(linked), turns, turns), Arguments.of(Optional.empty(), null, List.of()));
    }

    @ParameterizedTest
    @MethodSource("askers")
    void asksInTheSitesWorkspaceAsTheLinkedUserWithTheHistoryElseEmpty_AC_010_4_BUG_318(
            Optional<TSolveUser> linked, List<ChatbotTurnRequest> history, List<ChatbotTurnRequest> sent) {
        AtomicReference<UUID> boundAtLookup = new AtomicReference<>();
        AtomicReference<UUID> boundAtAnswer = new AtomicReference<>();
        when(askers.find("cloud-1", "jira-1")).thenAnswer(call -> {
            boundAtLookup.set(tenantScope.currentWorkspaceId());
            return linked;
        });
        when(answers.askForProject(any(), any(), any(), any())).thenAnswer(call -> {
            boundAtAnswer.set(tenantScope.currentWorkspaceId());
            return ANSWER;
        });

        service(Duration.ofSeconds(5)).start(CALLER, new JiraAppQuestionRequest("VPN fails", history));
        queued.remove().run();

        verify(answers).askForProject(PROJECT, null, linked, new ChatbotQuestionRequest("VPN fails", sent));
        assertThat(boundAtLookup).hasValue(WORKSPACE);
        assertThat(boundAtAnswer).hasValue(WORKSPACE);
    }

    @Test
    void refusesAProjectThatIsNotAnActiveTsolveProjectsWithMsg08_AC_010_11() {
        when(projects.findActivePublicIdByJiraProjectKey("DP")).thenReturn(Optional.empty());

        assertThatThrownBy(
                        () -> service(Duration.ofSeconds(5)).start(CALLER, new JiraAppQuestionRequest("q", List.of())))
                .isInstanceOfSatisfying(JiraIssueAccessDeniedException.class, e -> {
                    assertThat(e.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
                    assertThat(e.getCode()).isEqualTo("MSG08");
                });
        verifyNoInteractions(answers);
        assertThat(jobs.records).isEmpty();
        assertThat(queued).isEmpty();
    }

    static Stream<Arguments> callsRefusedBeforeTheProject() {
        return Stream.of(
                Arguments.of(
                        new JiraAppPrincipal("cloud-2", "jira-1", null, "DP"),
                        JiraSiteNotConnectedException.class,
                        "MSG124"),
                Arguments.of(
                        new JiraAppPrincipal("cloud-1", "jira-1", null), JiraIssueAccessDeniedException.class, "MSG08"),
                Arguments.of(
                        new JiraAppPrincipal("cloud-1", "jira-1", null, " "),
                        JiraIssueAccessDeniedException.class,
                        "MSG08"),
                Arguments.of(
                        new JiraAppPrincipal("cloud-1", null, null, "DP"),
                        JiraIssueAccessDeniedException.class,
                        "MSG08"),
                Arguments.of(
                        new JiraAppPrincipal("cloud-1", " ", null, "DP"),
                        JiraIssueAccessDeniedException.class,
                        "MSG08"));
    }

    @ParameterizedTest
    @MethodSource("callsRefusedBeforeTheProject")
    void refusesAQuestionWithoutASiteProjectOrUserWithoutCallingTheAi_AC_010_11_AC_010_13(
            JiraAppPrincipal caller, Class<? extends Exception> refusal, String code) {
        assertThatThrownBy(
                        () -> service(Duration.ofSeconds(5)).start(caller, new JiraAppQuestionRequest("q", List.of())))
                .isInstanceOf(refusal)
                .extracting("status", "code")
                .containsExactly(HttpStatus.FORBIDDEN, code);
        verifyNoInteractions(projects, answers);
        assertThat(jobs.records).isEmpty();
        assertThat(queued).isEmpty();
    }

    static Stream<Arguments> ratingsRefusedBeforeTheProject() {
        return Stream.of(
                Arguments.of(new JiraAppPrincipal("cloud-1", " ", null, "DP"), JiraIssueAccessDeniedException.class),
                Arguments.of(
                        new JiraAppPrincipal("cloud-2", "jira-1", null, "DP"), JiraSiteNotConnectedException.class));
    }

    @ParameterizedTest
    @MethodSource("ratingsRefusedBeforeTheProject")
    void refusesARatingWithoutASiteOrUser_AC_010_11_AC_010_15(
            JiraAppPrincipal caller, Class<? extends Exception> refusal) {
        assertThatThrownBy(() -> service(Duration.ofSeconds(5))
                        .rate(caller, UUID.randomUUID(), new JiraAppRatingRequest(ChatbotRating.HELPFUL)))
                .isInstanceOf(refusal);
        verifyNoInteractions(projects, answers);
        assertThat(jobs.records).isEmpty();
        assertThat(queued).isEmpty();
    }

    static Stream<Arguments> eligibilities() {
        return Stream.of(
                Arguments.of(CALLER, Status.CONNECTED),
                Arguments.of(new JiraAppPrincipal("cloud-1", "jira-1", null), Status.PROJECT_NOT_CONNECTED),
                Arguments.of(new JiraAppPrincipal("cloud-1", "jira-1", null, "NOPE"), Status.PROJECT_NOT_CONNECTED),
                Arguments.of(new JiraAppPrincipal("cloud-2", "jira-1", null, "DP"), Status.SITE_NOT_CONNECTED));
    }

    @ParameterizedTest
    @MethodSource("eligibilities")
    void reportsTheThreeStatusesWithoutCallingTheAi_AC_010_14(JiraAppPrincipal caller, Status status) {
        assertThat(service(Duration.ofSeconds(5)).eligibility(caller).status()).isEqualTo(status);
        verifyNoInteractions(answers);
        assertThat(jobs.records).isEmpty();
        assertThat(queued).isEmpty();
    }

    @Test
    void reportsNoConnectionWithoutAJiraUserBeforeReadingTheProject_AC_010_14() {
        JiraAppPrincipal anonymous = new JiraAppPrincipal("cloud-1", null, null, "DP");

        assertThat(service(Duration.ofSeconds(5)).eligibility(anonymous).status())
                .isEqualTo(Status.PROJECT_NOT_CONNECTED);
        verifyNoInteractions(projects, answers);
        assertThat(jobs.records).isEmpty();
        assertThat(queued).isEmpty();
    }

    @Test
    void findsTheProjectInTheWorkspaceOfTheSite_BUG_318() {
        AtomicReference<UUID> boundAtLookup = new AtomicReference<>();
        when(projects.findActivePublicIdByJiraProjectKey("DP")).thenAnswer(call -> {
            boundAtLookup.set(tenantScope.currentWorkspaceId());
            return Optional.of(PROJECT);
        });

        assertThat(service(Duration.ofSeconds(5)).eligibility(CALLER).status()).isEqualTo(Status.CONNECTED);
        assertThat(boundAtLookup).hasValue(WORKSPACE);
    }

    @Test
    void ratesTheAnswerInTheProjectAndWorkspaceOfTheFit_AC_010_15() {
        UUID answerId = UUID.randomUUID();
        AtomicReference<UUID> boundAtRating = new AtomicReference<>();
        org.mockito.Mockito.doAnswer(call -> {
                    boundAtRating.set(tenantScope.currentWorkspaceId());
                    return null;
                })
                .when(answers)
                .rateForProject(PROJECT, answerId, ChatbotRating.HELPFUL);

        service(Duration.ofSeconds(5)).rate(CALLER, answerId, new JiraAppRatingRequest(ChatbotRating.HELPFUL));

        verify(answers).rateForProject(PROJECT, answerId, ChatbotRating.HELPFUL);
        assertThat(boundAtRating).hasValue(WORKSPACE);
    }

    @Test
    void passesOnTheNotFoundOfAnAnswerOfAnotherProject_AC_010_15() {
        UUID answerId = UUID.randomUUID();
        doThrow(new ChatbotAnswerNotFoundException())
                .when(answers)
                .rateForProject(PROJECT, answerId, ChatbotRating.NOT_HELPFUL);

        assertThatThrownBy(() -> service(Duration.ofSeconds(5))
                        .rate(CALLER, answerId, new JiraAppRatingRequest(ChatbotRating.NOT_HELPFUL)))
                .isInstanceOf(ChatbotAnswerNotFoundException.class);
    }

    @Test
    void refusesANonPositiveDeadline_AC_010_4() {
        assertThatThrownBy(() -> service(Duration.ZERO)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void hidesJobsOfAnotherAccountSiteOrProject_AC_010_16() {
        var service = service(Duration.ofSeconds(60));
        var job = service.start(CALLER, new JiraAppQuestionRequest("q", List.of()));
        queued.remove().run();
        for (var caller : List.of(
                new JiraAppPrincipal("cloud-2", "jira-1", null, "DP"),
                new JiraAppPrincipal("cloud-1", "jira-2", null, "DP"),
                new JiraAppPrincipal("cloud-1", "jira-1", null, "OTHER"))) {
            assertThatThrownBy(() -> service.result(caller, job.jobId()))
                    .isInstanceOfSatisfying(NotFoundException.class, e -> assertThat(e.getCode())
                            .isEqualTo("MSG06"));
        }
    }

    @Test
    void hidesUnknownAndExpiredJobs_AC_010_16() {
        var service = service(Duration.ofSeconds(60));
        assertThatThrownBy(() -> service.result(CALLER, UUID.randomUUID()))
                .isInstanceOfSatisfying(
                        NotFoundException.class, e -> assertThat(e.getCode()).isEqualTo("MSG06"));
        var job = service.start(CALLER, new JiraAppQuestionRequest("q", List.of()));
        jobs.records.clear();
        assertThatThrownBy(() -> service.result(CALLER, job.jobId()))
                .isInstanceOfSatisfying(JiraAppQuestionJobNotFoundException.class, e -> assertThat(e.getCode())
                        .isEqualTo("MSG06"));
    }

    @Test
    void logsOnlyJobIdAndErrorTypeWhenRedisUpdateFails_AC_010_12_AC_010_17() {
        jobs.failUpdates = true;
        when(answers.askForProject(any(), any(), any(), any())).thenReturn(ANSWER);
        var service = service(Duration.ofSeconds(60));
        var job = service.start(CALLER, new JiraAppQuestionRequest("private question", List.of()));
        runQueuedTasks();
        assertOnlyLog(job.jobId(), "IllegalStateException");
        assertThat(service.result(CALLER, job.jobId()).status()).isEqualTo(JiraAppJobStatus.PENDING);
    }

    private static class InMemoryAskJobStore extends RedisAskJobStore {
        final Map<UUID, Job<?>> records = new HashMap<>();
        int created;
        boolean failUpdates;
        boolean failCreates;
        boolean failReads;
        boolean failDeletes;
        final CountDownLatch updated = new CountDownLatch(1);
        UUID lastCreateId;

        InMemoryAskJobStore() {
            super(mock(StringRedisTemplate.class), new ObjectMapper());
        }

        @Override
        <T> void create(String prefix, UUID id, Job<T> job) {
            lastCreateId = id;
            if (failCreates) {
                throw new RedisConnectionFailureException("private Redis error");
            }
            records.put(id, job);
            created++;
        }

        @Override
        <T> Optional<Job<T>> find(String prefix, UUID id, Class<T> payloadType) {
            if (failReads) {
                throw new RedisConnectionFailureException("private Redis error");
            }
            return Optional.ofNullable((Job<T>) records.get(id));
        }

        @Override
        <T> void update(String prefix, UUID id, Job<T> job) {
            if (failUpdates) {
                throw new IllegalStateException("private Redis error");
            }
            records.computeIfPresent(id, (key, previous) -> job);
            updated.countDown();
        }

        @Override
        void delete(String prefix, UUID id) {
            if (failDeletes) {
                throw new IllegalStateException("private Redis error");
            }
            records.remove(id);
        }
    }

    private JiraAppQuestionServiceImpl service(Duration timeout) {
        return new JiraAppQuestionServiceImpl(
                workspaces,
                tenantScope,
                projects,
                askers,
                answers,
                jobs,
                executor,
                completionExecutor,
                timeout,
                (future, deadline) -> {
                    assertThat(deadline).isEqualTo(timeout);
                    pending.set(future);
                });
    }
}
