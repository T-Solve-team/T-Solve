package vn.tsolve.tracker.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.lang.reflect.Method;
import java.lang.reflect.RecordComponent;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.jobrunr.jobs.mappers.JobMapper;
import org.jobrunr.scheduling.JobRequestScheduler;
import org.jobrunr.storage.InMemoryStorageProvider;
import org.jobrunr.utils.mapper.jackson.JacksonJsonMapper;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.transaction.annotation.Transactional;
import vn.tsolve.common.tenant.ThreadLocalTenantContext;
import vn.tsolve.common.workspace.WorkingHours;
import vn.tsolve.tracker.client.TicketTrackerClient;
import vn.tsolve.tracker.dto.AutoClose;
import vn.tsolve.tracker.dto.CountdownDispatchRequest;
import vn.tsolve.tracker.dto.CountdownJobRequest;
import vn.tsolve.tracker.dto.IssueOutcome;
import vn.tsolve.tracker.dto.JiraAccount;
import vn.tsolve.tracker.dto.TrackerIssueState;
import vn.tsolve.tracker.entity.SuggestionResult;
import vn.tsolve.tracker.repository.CountdownPauseRepository;
import vn.tsolve.tracker.repository.SuggestionResultRepository;
import vn.tsolve.tracker.service.CountdownService;
import vn.tsolve.tracker.service.JiraServiceAccount;
import vn.tsolve.worker.service.impl.TenantExecutionServiceImpl;
import vn.tsolve.worker.support.FixedWorkerTenantService;

class CountdownJobHandlerTest {

    private static final Instant NOW = Instant.parse("2026-12-14T02:00:00Z");
    private static final UUID PROJECT_ID = UUID.fromString("5b0e7a1c-3f2d-4e8b-9c11-2a7d4f6e8b01");
    private static final UUID SUGGESTION_1 = UUID.fromString("0c9f3e52-6a41-4d7b-8e2f-91b3c5d7a640");
    private static final UUID SUGGESTION_2 = UUID.fromString("1d8e4f63-7b52-4e8c-9f3a-a2c4d6e8b751");
    private static final JiraAccount JIRA_ACCOUNT =
            new JiraAccount("https://acme.atlassian.net", "1324a887-45db-1bf4-1e99-ef0ff456d421", "secret-token");
    private static final TrackerIssueState OPEN_ISSUE =
            new TrackerIssueState("indeterminate", "Medium", null, "rep-1", "ITSUP", "software");

    private final UUID workspace = UUID.randomUUID();
    private final UUID otherWorkspace = UUID.randomUUID();
    private final UUID suspended = UUID.randomUUID();
    private final FixedWorkerTenantService tenants = new FixedWorkerTenantService(
            Set.of(workspace, otherWorkspace), Set.of(suspended), new ThreadLocalTenantContext(id -> true));
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final CountdownService countdown = mock(CountdownService.class);
    private final CountdownJobHandler handler =
            new CountdownJobHandler(tenants, new TenantExecutionServiceImpl(tenants), countdown, clock);

    @Test
    void runsTickInWorkspaceTenantWithClockInstant_AC_018_1_AC_018_2() {
        doAnswer(call -> {
                    assertThat(tenants.currentWorkspaceId()).contains(workspace);
                    return null;
                })
                .when(countdown)
                .tick(NOW);

        handler.run(new CountdownJobRequest(workspace));

        verify(countdown).tick(NOW);
        assertThat(tenants.currentWorkspaceId()).isEmpty();
    }

    @Test
    void skipsSuspendedAndUnknownWorkspacesWithoutRunningTick_AC_018_6() {
        handler.run(new CountdownJobRequest(suspended));
        handler.run(new CountdownJobRequest(UUID.randomUUID()));
        handler.run(new CountdownJobRequest(null));

        verifyNoInteractions(countdown);
        assertThat(tenants.currentWorkspaceId()).isEmpty();
    }

    @Test
    void isolatesFailingWorkspaceLogsOnlyWorkspaceIdAndExceptionClassAndRunsOthers_AC_021_7_E103() {
        Logger logger = (Logger) LoggerFactory.getLogger(CountdownJobHandler.class);
        var events = new ListAppender<ILoggingEvent>();
        events.start();
        logger.addAppender(events);
        try {
            List<UUID> ranIn = new ArrayList<>();
            doAnswer(call -> {
                        UUID bound = tenants.currentWorkspaceId().orElseThrow();
                        if (bound.equals(workspace)) {
                            throw new IllegalStateException("private summary for reporter@acme.test");
                        }
                        ranIn.add(bound);
                        return null;
                    })
                    .when(countdown)
                    .tick(NOW);

            handler.run(new CountdownJobRequest(workspace));
            handler.run(new CountdownJobRequest(otherWorkspace));

            assertThat(ranIn).containsExactly(otherWorkspace);
            assertThat(tenants.currentWorkspaceId()).isEmpty();
            assertThat(events.list).singleElement().satisfies(event -> {
                assertThat(event.getFormattedMessage())
                        .contains(workspace.toString(), IllegalStateException.class.getName())
                        .doesNotContain("private summary")
                        .doesNotContain("reporter@acme.test");
                assertThat(event.getThrowableProxy()).isNull();
            });
        } finally {
            logger.detachAppender(events);
            events.stop();
        }
    }

    @Test
    void continuesTickForRemainingIssuesWhenOneIssueFails_AC_021_7_E103() {
        SuggestionResultRepository suggestionRepo = mock(SuggestionResultRepository.class);
        CountdownPauseRepository pauseRepo = mock(CountdownPauseRepository.class);
        JiraServiceAccount serviceAccount = mock(JiraServiceAccount.class);
        TicketTrackerClient jira = mock(TicketTrackerClient.class);
        IssueAssistPorts ports = mock(IssueAssistPorts.class);
        CountdownStopCheck stopCheck = mock(CountdownStopCheck.class);
        CountdownReminderStep reminderStep = mock(CountdownReminderStep.class);
        CountdownCloseStep closeStep = mock(CountdownCloseStep.class);
        WorkingHours workingHours = mock(WorkingHours.class);

        SuggestionResult row1 = dueRow(SUGGESTION_1, "ITSUP-1");
        SuggestionResult row2 = dueRow(SUGGESTION_2, "ITSUP-2");
        AutoClose autoClose = new AutoClose(true, 8, 16);
        Instant claimedUntil = NOW.plus(Duration.ofMinutes(12));

        when(ports.workingHours()).thenReturn(Optional.of(workingHours));
        when(ports.isWorkspaceSuspended()).thenReturn(false);
        when(serviceAccount.current()).thenReturn(Optional.of(JIRA_ACCOUNT));
        when(pauseRepo.findBySingletonTrue()).thenReturn(Optional.empty());
        when(suggestionRepo.findPendingCountdowns(any(Pageable.class))).thenReturn(List.of());
        when(suggestionRepo.findDueCountdowns(NOW, PageRequest.of(0, 50))).thenReturn(List.of(row1, row2));
        when(suggestionRepo.claimCountdown(SUGGESTION_1, "REMINDER_DUE", NOW, claimedUntil))
                .thenReturn(1);
        when(suggestionRepo.claimCountdown(SUGGESTION_2, "REMINDER_DUE", NOW, claimedUntil))
                .thenReturn(1);
        when(ports.autoClose(PROJECT_ID)).thenReturn(autoClose);
        when(jira.issueState(JIRA_ACCOUNT, "ITSUP-1")).thenReturn(OPEN_ISSUE);
        when(jira.issueState(JIRA_ACCOUNT, "ITSUP-2")).thenReturn(OPEN_ISSUE);
        when(stopCheck.check(row1, OPEN_ISSUE, JIRA_ACCOUNT, NOW)).thenReturn(false);
        when(stopCheck.check(row2, OPEN_ISSUE, JIRA_ACCOUNT, NOW)).thenReturn(false);
        doThrow(new IllegalStateException("Secret summary for user@acme.test"))
                .when(reminderStep)
                .run(row1, OPEN_ISSUE, JIRA_ACCOUNT, autoClose, workingHours, NOW);

        CountdownServiceImpl realCountdown = new CountdownServiceImpl(
                suggestionRepo,
                pauseRepo,
                serviceAccount,
                jira,
                ports,
                stopCheck,
                reminderStep,
                closeStep,
                new CountdownTransactions(),
                clock);
        CountdownJobHandler realHandler =
                new CountdownJobHandler(tenants, new TenantExecutionServiceImpl(tenants), realCountdown, clock);

        Logger logger = (Logger) LoggerFactory.getLogger(CountdownServiceImpl.class);
        var events = new ListAppender<ILoggingEvent>();
        events.start();
        logger.addAppender(events);
        try {
            realHandler.run(new CountdownJobRequest(workspace));

            verify(suggestionRepo).recordAttemptAndHoldUntil(eq(SUGGESTION_1), eq(NOW.plus(Duration.ofMinutes(15))));
            verify(suggestionRepo, never()).releaseClaim(SUGGESTION_1);
            verify(reminderStep).run(row2, OPEN_ISSUE, JIRA_ACCOUNT, autoClose, workingHours, NOW);
            assertThat(tenants.currentWorkspaceId()).isEmpty();
            assertThat(events.list).singleElement().satisfies(event -> {
                assertThat(event.getFormattedMessage())
                        .contains("ITSUP-1", IllegalStateException.class.getSimpleName())
                        .doesNotContain("Secret summary")
                        .doesNotContain("user@acme.test")
                        .doesNotContain("secret-token");
                assertThat(event.getThrowableProxy()).isNull();
            });
        } finally {
            logger.detachAppender(events);
            events.stop();
        }
    }

    @Test
    void payloadsCarryOnlyWorkspaceIdAndRoundTripWithZeroRetries_AC_021_7() {
        assertThat(CountdownJobRequest.class.getRecordComponents())
                .extracting(RecordComponent::getName)
                .containsExactly("workspaceId");
        assertThat(CountdownJobRequest.class.getRecordComponents())
                .extracting(RecordComponent::getType)
                .containsExactly(UUID.class);
        assertThat(CountdownDispatchRequest.class.getRecordComponents()).isEmpty();

        try (var storage = new InMemoryStorageProvider()) {
            var mapper = new JobMapper(new JacksonJsonMapper());
            storage.setJobMapper(mapper);
            var scheduler = new JobRequestScheduler(storage);

            var jobId = scheduler.enqueue(new CountdownJobRequest(workspace));
            var job = mapper.deserializeJob(mapper.serializeJob(storage.getJobById(jobId.asUUID())));

            assertThat(job.getAmountOfRetries()).isZero();
            assertThat(job.getJobName()).isEqualTo("tracker countdown");
            var deserialized = (CountdownJobRequest) job.getJobDetails().getJobParameterValues()[0];
            assertThat(deserialized).isEqualTo(new CountdownJobRequest(workspace));
        }
    }

    @Test
    void isNotTransactionalSoTickRunsOutsideDatabaseTransactions_AC_018_1() throws Exception {
        Method run = CountdownJobHandler.class.getMethod("run", CountdownJobRequest.class);

        assertThat(CountdownJobHandler.class.isAnnotationPresent(Transactional.class))
                .isFalse();
        assertThat(run.isAnnotationPresent(Transactional.class)).isFalse();
    }

    private static SuggestionResult dueRow(UUID id, String issueKey) {
        SuggestionResult row = mock(SuggestionResult.class);
        when(row.getId()).thenReturn(id);
        when(row.getProjectId()).thenReturn(PROJECT_ID);
        when(row.getJiraIssueKey()).thenReturn(issueKey);
        when(row.getOutcome()).thenReturn(IssueOutcome.WAITING_FOR_REPORTER);
        when(row.getCountdownState()).thenReturn("REMINDER_DUE");
        return row;
    }
}
