package vn.tsolve.tracker.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.lang.reflect.Method;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.transaction.annotation.Transactional;
import vn.tsolve.common.workspace.WorkingHours;
import vn.tsolve.identity.service.JiraAccountLinkLookup;
import vn.tsolve.tracker.client.TicketTrackerClient;
import vn.tsolve.tracker.dto.ActorType;
import vn.tsolve.tracker.dto.AutoClose;
import vn.tsolve.tracker.dto.DoneTransition;
import vn.tsolve.tracker.dto.DoneTransition.Problem;
import vn.tsolve.tracker.dto.HandoverResult;
import vn.tsolve.tracker.dto.IssueNotice;
import vn.tsolve.tracker.dto.IssueOutcome;
import vn.tsolve.tracker.dto.JiraAccount;
import vn.tsolve.tracker.dto.TimelineEvent;
import vn.tsolve.tracker.dto.TimelineEventType;
import vn.tsolve.tracker.dto.TrackerIssueState;
import vn.tsolve.tracker.entity.SuggestionResult;
import vn.tsolve.tracker.event.IssueClosedEvent;
import vn.tsolve.tracker.exception.JiraRejectedException;
import vn.tsolve.tracker.exception.JiraUnavailableException;
import vn.tsolve.tracker.repository.CountdownPauseRepository;
import vn.tsolve.tracker.repository.IssueAssistEventRepository;
import vn.tsolve.tracker.repository.SuggestionResultRepository;
import vn.tsolve.tracker.service.IssueAssistNotifier;
import vn.tsolve.tracker.service.IssueAssistRecorder;
import vn.tsolve.tracker.service.IssueHandover;
import vn.tsolve.tracker.service.JiraServiceAccount;

@ExtendWith({MockitoExtension.class, OutputCaptureExtension.class})
class CountdownCloseTest {

    private static final UUID SUGGESTION_ID = UUID.fromString("0c9f3e52-6a41-4d7b-8e2f-91b3c5d7a640");
    private static final UUID PROJECT_ID = UUID.fromString("5b0e7a1c-3f2d-4e8b-9c11-2a7d4f6e8b01");
    private static final UUID BEST_TICKET_ID = UUID.fromString("3a2b1c4d-5e6f-4789-8abc-def012345678");
    private static final UUID RESOLVER_ID = UUID.fromString("11111111-2222-3333-4444-555555555555");
    private static final UUID PM_ID = UUID.fromString("22222222-3333-4444-5555-666666666666");
    private static final String ISSUE_KEY = "ITSUP-42";
    private static final String ISSUE_SUMMARY = "VPN drops every hour";
    private static final String TRANSITION_DONE_ID = "31";
    private static final String REPORTER_JIRA_ID = "jira-reporter-1";
    private static final JiraAccount JIRA_ACCOUNT =
            new JiraAccount("https://acme.atlassian.net", "1324a887-45db-1bf4-1e99-ef0ff456d421", "secret-token");
    private static final TrackerIssueState OPEN_MEDIUM_ISSUE =
            new TrackerIssueState("indeterminate", "Medium", null, REPORTER_JIRA_ID, "ITSUP", "software");
    private static final Instant COMMENTED_AT = Instant.parse("2026-12-14T02:00:00Z");
    private static final Instant NOW = Instant.parse("2026-12-16T02:00:00Z");

    @Mock
    private TicketTrackerClient jira;

    @Mock
    private IssueHandover handover;

    @Mock
    private IssueAssistRecorder recorder;

    @Mock
    private IssueAssistNotifier notifier;

    @Mock
    private IssueAssistPorts ports;

    @Mock
    private SuggestionResultRepository suggestionResultRepository;

    @Mock
    private ApplicationEventPublisher events;

    @Test
    void transitionsOpenIssueRecordsOutcomeAndEventAndPublishesIssueClosedInTransaction_AC_018_2() {
        SuggestionResult row = closeDueRow(0, BEST_TICKET_ID);
        TrackingTransactions trackingTransactions = new TrackingTransactions();
        AtomicBoolean jiraCalledInTx = new AtomicBoolean(false);
        AtomicBoolean publishCalledInTx = new AtomicBoolean(false);

        given(jira.doneTransition(JIRA_ACCOUNT, ISSUE_KEY)).willAnswer(inv -> {
            jiraCalledInTx.set(trackingTransactions.inTransaction());
            return DoneTransition.of(TRANSITION_DONE_ID);
        });
        doAnswer(inv -> {
                    if (trackingTransactions.inTransaction()) {
                        jiraCalledInTx.set(true);
                    }
                    return null;
                })
                .when(jira)
                .transition(JIRA_ACCOUNT, ISSUE_KEY, TRANSITION_DONE_ID);
        given(suggestionResultRepository.markClosedNoResponse(SUGGESTION_ID, NOW))
                .willReturn(1);
        doAnswer(inv -> {
                    publishCalledInTx.set(trackingTransactions.inTransaction());
                    return null;
                })
                .when(events)
                .publishEvent(any(IssueClosedEvent.class));

        closeStep(trackingTransactions).run(row, OPEN_MEDIUM_ISSUE, JIRA_ACCOUNT, NOW);

        assertThat(jiraCalledInTx.get()).isFalse();
        assertThat(publishCalledInTx.get()).isTrue();
        assertThat(trackingTransactions.txCount()).isEqualTo(1);

        InOrder order = inOrder(jira, suggestionResultRepository, recorder, events);
        order.verify(jira).doneTransition(JIRA_ACCOUNT, ISSUE_KEY);
        order.verify(jira).transition(JIRA_ACCOUNT, ISSUE_KEY, TRANSITION_DONE_ID);
        order.verify(suggestionResultRepository).markClosedNoResponse(SUGGESTION_ID, NOW);
        order.verify(recorder)
                .record(
                        ISSUE_KEY,
                        null,
                        null,
                        List.of(new TimelineEvent(
                                TimelineEventType.CLOSED_NO_RESPONSE,
                                NOW,
                                ActorType.SYSTEM,
                                null,
                                null,
                                null,
                                null,
                                null,
                                "closed-no-response")));
        order.verify(events)
                .publishEvent(new IssueClosedEvent(ISSUE_KEY, IssueOutcome.CLOSED_NO_RESPONSE, BEST_TICKET_ID));
        verifyNoInteractions(handover, notifier, ports);
    }

    @Test
    void publishesIssueClosedWithNullBestTicketIdAndPreservesFinishedStateThroughRecorder_AC_018_2() {
        SuggestionResult row = closeDueRow(0, null);
        IssueAssistEventRepository eventRepository = mock(IssueAssistEventRepository.class);
        IssueAssistRecorderImpl realRecorder = new IssueAssistRecorderImpl(suggestionResultRepository, eventRepository);

        given(jira.doneTransition(JIRA_ACCOUNT, ISSUE_KEY)).willReturn(DoneTransition.of(TRANSITION_DONE_ID));
        given(suggestionResultRepository.markClosedNoResponse(SUGGESTION_ID, NOW))
                .willReturn(1);
        given(suggestionResultRepository.findByJiraIssueKey(ISSUE_KEY)).willReturn(Optional.of(row));
        given(eventRepository.insertIfAbsent(
                        SUGGESTION_ID,
                        "CLOSED_NO_RESPONSE",
                        NOW,
                        "SYSTEM",
                        null,
                        null,
                        null,
                        null,
                        null,
                        "closed-no-response"))
                .willReturn(1);

        CountdownCloseStep step = new CountdownCloseStep(
                jira,
                handover,
                realRecorder,
                notifier,
                ports,
                suggestionResultRepository,
                new CountdownTransactions(),
                events);
        step.run(row, OPEN_MEDIUM_ISSUE, JIRA_ACCOUNT, NOW);

        verify(suggestionResultRepository).markClosedNoResponse(SUGGESTION_ID, NOW);
        verify(suggestionResultRepository, never()).updateOutcome(any(), any());
        verify(suggestionResultRepository, never()).stopRunningCountdown(any());
        verify(events).publishEvent(new IssueClosedEvent(ISSUE_KEY, IssueOutcome.CLOSED_NO_RESPONSE, null));
        verifyNoInteractions(handover, notifier);
    }

    @Test
    void closesOpenIssueAfterYThroughTick_AC_018_2() {
        SuggestionResult row = closeDueRow(0, BEST_TICKET_ID);
        CountdownServiceImpl countdown = tickService(row, OPEN_MEDIUM_ISSUE);
        given(jira.commentAuthorsSince(JIRA_ACCOUNT, ISSUE_KEY, COMMENTED_AT)).willReturn(List.of());
        given(jira.assigneeChangesSince(JIRA_ACCOUNT, ISSUE_KEY, COMMENTED_AT)).willReturn(List.of());
        given(jira.doneTransition(JIRA_ACCOUNT, ISSUE_KEY)).willReturn(DoneTransition.of(TRANSITION_DONE_ID));
        given(suggestionResultRepository.markClosedNoResponse(SUGGESTION_ID, NOW))
                .willReturn(1);

        countdown.tick(NOW);

        InOrder order = inOrder(jira, suggestionResultRepository, recorder, events);
        order.verify(jira).issueState(JIRA_ACCOUNT, ISSUE_KEY);
        order.verify(jira).doneTransition(JIRA_ACCOUNT, ISSUE_KEY);
        order.verify(jira).transition(JIRA_ACCOUNT, ISSUE_KEY, TRANSITION_DONE_ID);
        order.verify(suggestionResultRepository).markClosedNoResponse(SUGGESTION_ID, NOW);
        order.verify(recorder)
                .record(
                        ISSUE_KEY,
                        null,
                        null,
                        List.of(new TimelineEvent(
                                TimelineEventType.CLOSED_NO_RESPONSE,
                                NOW,
                                ActorType.SYSTEM,
                                null,
                                null,
                                null,
                                null,
                                null,
                                "closed-no-response")));
        order.verify(events)
                .publishEvent(new IssueClosedEvent(ISSUE_KEY, IssueOutcome.CLOSED_NO_RESPONSE, BEST_TICKET_ID));
    }

    @Test
    void doesNotTransitionWhenStillOpenCheckSeesIssueAlreadyDone_AC_018_2() {
        SuggestionResult row = closeDueRow(0, BEST_TICKET_ID);
        TrackerIssueState doneIssue =
                new TrackerIssueState("done", "Medium", null, REPORTER_JIRA_ID, "ITSUP", "software");
        CountdownServiceImpl countdown = tickService(row, doneIssue);
        given(suggestionResultRepository.stopRunningCountdown(SUGGESTION_ID)).willReturn(1);

        countdown.tick(NOW);

        verify(suggestionResultRepository).stopRunningCountdown(SUGGESTION_ID);
        verify(recorder)
                .record(
                        ISSUE_KEY,
                        null,
                        null,
                        List.of(new TimelineEvent(
                                TimelineEventType.COUNTDOWN_STOPPED,
                                NOW,
                                ActorType.SYSTEM,
                                null,
                                null,
                                null,
                                "ISSUE_NOT_OPEN",
                                null,
                                "countdown-stopped:ISSUE_NOT_OPEN")));
        verify(jira, never()).doneTransition(any(), any());
        verify(jira, never()).transition(any(), any(), any());
        verify(suggestionResultRepository, never()).markClosedNoResponse(any(), any());
        verifyNoInteractions(events, handover, notifier);
    }

    @Test
    void doesNotTransitionWhenStillOpenCheckSeesUrgentPriority_AC_018_2() {
        SuggestionResult row = closeDueRow(0, BEST_TICKET_ID);
        TrackerIssueState urgentIssue =
                new TrackerIssueState("indeterminate", "Highest", null, REPORTER_JIRA_ID, "ITSUP", "software");
        CountdownServiceImpl countdown = tickService(row, urgentIssue);
        given(jira.commentAuthorsSince(JIRA_ACCOUNT, ISSUE_KEY, COMMENTED_AT)).willReturn(List.of());
        given(jira.assigneeChangesSince(JIRA_ACCOUNT, ISSUE_KEY, COMMENTED_AT)).willReturn(List.of());
        given(suggestionResultRepository.stopRunningCountdown(SUGGESTION_ID)).willReturn(1);

        countdown.tick(NOW);

        verify(suggestionResultRepository).stopRunningCountdown(SUGGESTION_ID);
        verify(recorder)
                .record(
                        ISSUE_KEY,
                        null,
                        null,
                        List.of(new TimelineEvent(
                                TimelineEventType.COUNTDOWN_STOPPED,
                                NOW,
                                ActorType.SYSTEM,
                                null,
                                null,
                                null,
                                "PRIORITY_URGENT",
                                null,
                                "countdown-stopped:PRIORITY_URGENT")));
        verify(jira, never()).doneTransition(any(), any());
        verify(jira, never()).transition(any(), any(), any());
        verify(suggestionResultRepository, never()).markClosedNoResponse(any(), any());
        verifyNoInteractions(events, handover, notifier);
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {
                "NO_TRANSITION   | NO_DONE_TRANSITION | Closing for no response failed: the workflow has no transition to Done.",
                "NO_TRANSITION   | SEVERAL_DONE_TRANSITIONS | Closing for no response failed: the workflow has more than one way to Done.",
                "NO_TRANSITION   | DONE_NEEDS_FIELD | Closing for no response failed: the change to Done has a required field.",
                "NO_TRANSITION   | DONE_MEANS_CANCELLED | Closing for no response failed: the only way to Done means cancelled.",
                "TRANSITION_403  | CLOSE_REFUSED_403  | Closing for no response failed: Jira refused the transition (HTTP 403).",
                "READ_403        | CLOSE_REFUSED_403  | Closing for no response failed: Jira refused the transition (HTTP 403)."
            })
    void handsOverAndTellsProjectManagersWhenTSolveMayNotCloseOrJiraRefuses_AC_018_8_AC_017_7_row_94(
            String failure, String reason, String text) {
        SuggestionResult row = closeDueRow(0, BEST_TICKET_ID);
        if ("NO_TRANSITION".equals(failure)) {
            given(jira.doneTransition(JIRA_ACCOUNT, ISSUE_KEY))
                    .willReturn(DoneTransition.none(Problem.valueOf(reason)));
        } else if ("TRANSITION_403".equals(failure)) {
            given(jira.doneTransition(JIRA_ACCOUNT, ISSUE_KEY)).willReturn(DoneTransition.of(TRANSITION_DONE_ID));
            doThrow(new JiraRejectedException(403)).when(jira).transition(JIRA_ACCOUNT, ISSUE_KEY, TRANSITION_DONE_ID);
        } else {
            doThrow(new JiraRejectedException(403)).when(jira).doneTransition(JIRA_ACCOUNT, ISSUE_KEY);
        }
        given(handover.handOver(ISSUE_KEY, IssueOutcome.HANDED_TO_PERSON, "CLOSE_FAILED"))
                .willReturn(new HandoverResult(HandoverResult.Status.ASSIGNED_DEFAULT, RESOLVER_ID, null));
        given(ports.projectManagers(PROJECT_ID)).willReturn(Set.of(PM_ID));

        closeStep().run(row, OPEN_MEDIUM_ISSUE, JIRA_ACCOUNT, NOW);

        if (!"TRANSITION_403".equals(failure)) {
            verify(jira, never()).transition(any(), any(), any());
        }
        verify(suggestionResultRepository, never()).markClosedNoResponse(any(), any());
        verify(suggestionResultRepository, never()).stopRunningCountdown(any());
        verifyNoInteractions(events);

        InOrder order = inOrder(recorder, handover, notifier);
        order.verify(recorder)
                .record(
                        ISSUE_KEY,
                        null,
                        null,
                        List.of(new TimelineEvent(
                                TimelineEventType.ACTION_FAILED,
                                NOW,
                                ActorType.SYSTEM,
                                null,
                                null,
                                null,
                                reason,
                                null,
                                "close-failed:" + reason)));
        order.verify(handover).handOver(ISSUE_KEY, IssueOutcome.HANDED_TO_PERSON, "CLOSE_FAILED");
        order.verify(notifier)
                .actionFailed(
                        new IssueNotice(ISSUE_KEY, ISSUE_SUMMARY, "ITSUP"),
                        Set.of(PM_ID),
                        text,
                        "failed:" + SUGGESTION_ID + ":" + reason + ":CLOSE_FAILED");
    }

    @Test
    void retriesFirstTwo503TicksAndHandsOverOnThirdTick_AC_018_8_row_95() {
        Instant tick1 = NOW;
        Instant tick2 = NOW.plus(Duration.ofMinutes(15));
        Instant tick3 = NOW.plus(Duration.ofMinutes(30));
        AtomicInteger attempts = new AtomicInteger(0);

        SuggestionResult row = mock(SuggestionResult.class);
        lenient().when(row.getId()).thenReturn(SUGGESTION_ID);
        lenient().when(row.getProjectId()).thenReturn(PROJECT_ID);
        lenient().when(row.getJiraIssueKey()).thenReturn(ISSUE_KEY);
        lenient().when(row.getIssueSummary()).thenReturn(ISSUE_SUMMARY);
        lenient().when(row.getOutcome()).thenReturn(IssueOutcome.WAITING_FOR_REPORTER);
        lenient().when(row.getCountdownState()).thenReturn("CLOSE_DUE");
        lenient().when(row.getCountdownFrom()).thenReturn(COMMENTED_AT);
        lenient().when(row.getCountdownDueAt()).thenReturn(NOW);
        lenient().when(row.getBestTicketId()).thenReturn(BEST_TICKET_ID);
        lenient().when(row.getCountdownAttempts()).thenAnswer(inv -> attempts.get());

        CountdownServiceImpl countdown = tickService(row, OPEN_MEDIUM_ISSUE);
        given(jira.commentAuthorsSince(JIRA_ACCOUNT, ISSUE_KEY, COMMENTED_AT)).willReturn(List.of());
        given(jira.assigneeChangesSince(JIRA_ACCOUNT, ISSUE_KEY, COMMENTED_AT)).willReturn(List.of());
        given(jira.doneTransition(JIRA_ACCOUNT, ISSUE_KEY)).willReturn(DoneTransition.of(TRANSITION_DONE_ID));
        doThrow(new JiraUnavailableException(503)).when(jira).transition(JIRA_ACCOUNT, ISSUE_KEY, TRANSITION_DONE_ID);
        given(suggestionResultRepository.recordAttemptAndHoldUntil(eq(SUGGESTION_ID), any()))
                .willAnswer(inv -> {
                    attempts.incrementAndGet();
                    return 1;
                });

        // Tick 1: 1st 503 -> attempt incremented to 1, held back, still CLOSE_DUE.
        countdown.tick(tick1);
        assertThat(attempts.get()).isEqualTo(1);
        verifyNoInteractions(handover, recorder, notifier, events);

        // Tick 2: 2nd 503 -> attempt incremented to 2, held back, still CLOSE_DUE.
        countdown.tick(tick2);
        assertThat(attempts.get()).isEqualTo(2);
        verifyNoInteractions(handover, recorder, notifier, events);

        // Tick 3: 3rd 503 -> AC-018.8: record ACTION_FAILED CLOSE_UNAVAILABLE, hand over, tell PMs.
        given(handover.handOver(ISSUE_KEY, IssueOutcome.HANDED_TO_PERSON, "CLOSE_FAILED"))
                .willReturn(new HandoverResult(HandoverResult.Status.ASSIGNED_DEFAULT, RESOLVER_ID, null));
        given(ports.projectManagers(PROJECT_ID)).willReturn(Set.of(PM_ID));

        countdown.tick(tick3);

        verify(suggestionResultRepository)
                .recordAttemptAndHoldUntil(eq(SUGGESTION_ID), eq(tick1.plus(Duration.ofMinutes(15))));
        verify(suggestionResultRepository)
                .recordAttemptAndHoldUntil(eq(SUGGESTION_ID), eq(tick2.plus(Duration.ofMinutes(30))));
        verify(suggestionResultRepository, times(2)).recordAttemptAndHoldUntil(eq(SUGGESTION_ID), any());
        verify(suggestionResultRepository, never()).markClosedNoResponse(any(), any());
        verify(suggestionResultRepository, never()).stopRunningCountdown(any());
        verifyNoInteractions(events);

        InOrder order = inOrder(recorder, handover, notifier);
        order.verify(recorder)
                .record(
                        ISSUE_KEY,
                        null,
                        null,
                        List.of(new TimelineEvent(
                                TimelineEventType.ACTION_FAILED,
                                tick3,
                                ActorType.SYSTEM,
                                null,
                                null,
                                null,
                                "CLOSE_UNAVAILABLE",
                                null,
                                "close-failed:CLOSE_UNAVAILABLE")));
        order.verify(handover).handOver(ISSUE_KEY, IssueOutcome.HANDED_TO_PERSON, "CLOSE_FAILED");
        order.verify(notifier)
                .actionFailed(
                        new IssueNotice(ISSUE_KEY, ISSUE_SUMMARY, "ITSUP"),
                        Set.of(PM_ID),
                        "Closing for no response failed: Jira was unavailable after retries.",
                        "failed:" + SUGGESTION_ID + ":CLOSE_UNAVAILABLE:CLOSE_FAILED");
    }

    @Test
    void stopsCountdownOnlyThroughRecorderOutcomeChangeOnCloseFailure_AC_018_8() {
        SuggestionResult row = closeDueRow(0, BEST_TICKET_ID);
        IssueAssistEventRepository eventRepository = mock(IssueAssistEventRepository.class);
        IssueAssistRecorderImpl realRecorder = new IssueAssistRecorderImpl(suggestionResultRepository, eventRepository);

        given(jira.doneTransition(JIRA_ACCOUNT, ISSUE_KEY)).willReturn(DoneTransition.none(Problem.NO_DONE_TRANSITION));
        given(suggestionResultRepository.findByJiraIssueKey(ISSUE_KEY)).willReturn(Optional.of(row));
        given(eventRepository.insertIfAbsent(
                        SUGGESTION_ID,
                        "HANDED_OVER",
                        NOW,
                        "SYSTEM",
                        null,
                        RESOLVER_ID,
                        null,
                        null,
                        null,
                        "handover:CLOSE_FAILED"))
                .willReturn(1);
        given(eventRepository.insertIfAbsent(
                        SUGGESTION_ID,
                        "ACTION_FAILED",
                        NOW,
                        "SYSTEM",
                        null,
                        null,
                        null,
                        "NO_DONE_TRANSITION",
                        null,
                        "close-failed:NO_DONE_TRANSITION"))
                .willReturn(1);
        given(ports.projectManagers(PROJECT_ID)).willReturn(Set.of(PM_ID));
        doAnswer(inv -> {
                    realRecorder.record(
                            ISSUE_KEY,
                            IssueOutcome.HANDED_TO_PERSON,
                            RESOLVER_ID,
                            List.of(new TimelineEvent(
                                    TimelineEventType.HANDED_OVER,
                                    NOW,
                                    ActorType.SYSTEM,
                                    null,
                                    RESOLVER_ID,
                                    null,
                                    null,
                                    null,
                                    "handover:CLOSE_FAILED")));
                    return new HandoverResult(HandoverResult.Status.ASSIGNED_DEFAULT, RESOLVER_ID, null);
                })
                .when(handover)
                .handOver(ISSUE_KEY, IssueOutcome.HANDED_TO_PERSON, "CLOSE_FAILED");

        CountdownCloseStep step = new CountdownCloseStep(
                jira,
                handover,
                realRecorder,
                notifier,
                ports,
                suggestionResultRepository,
                new CountdownTransactions(),
                events);
        step.run(row, OPEN_MEDIUM_ISSUE, JIRA_ACCOUNT, NOW);

        InOrder order = inOrder(eventRepository, handover, suggestionResultRepository, notifier);
        order.verify(eventRepository)
                .insertIfAbsent(
                        SUGGESTION_ID,
                        "ACTION_FAILED",
                        NOW,
                        "SYSTEM",
                        null,
                        null,
                        null,
                        "NO_DONE_TRANSITION",
                        null,
                        "close-failed:NO_DONE_TRANSITION");
        order.verify(handover).handOver(ISSUE_KEY, IssueOutcome.HANDED_TO_PERSON, "CLOSE_FAILED");
        order.verify(suggestionResultRepository).updateOutcome(SUGGESTION_ID, IssueOutcome.HANDED_TO_PERSON);
        order.verify(suggestionResultRepository).stopRunningCountdown(SUGGESTION_ID);
        order.verify(notifier)
                .actionFailed(
                        new IssueNotice(ISSUE_KEY, ISSUE_SUMMARY, "ITSUP"),
                        Set.of(PM_ID),
                        "Closing for no response failed: the workflow has no transition to Done.",
                        "failed:" + SUGGESTION_ID + ":NO_DONE_TRANSITION:CLOSE_FAILED");
        verify(suggestionResultRepository, times(1)).stopRunningCountdown(SUGGESTION_ID);
    }

    @Test
    void leavesRowCloseDueAndRetriesNextTickWhenHandoverMeetsJira503_AC_018_8_row_105() {
        Instant tick1 = NOW;
        Instant tick2 = NOW.plus(Duration.ofMinutes(15));
        AtomicInteger attempts = new AtomicInteger(2);

        SuggestionResult row = mock(SuggestionResult.class);
        lenient().when(row.getId()).thenReturn(SUGGESTION_ID);
        lenient().when(row.getProjectId()).thenReturn(PROJECT_ID);
        lenient().when(row.getJiraIssueKey()).thenReturn(ISSUE_KEY);
        lenient().when(row.getIssueSummary()).thenReturn(ISSUE_SUMMARY);
        lenient().when(row.getOutcome()).thenReturn(IssueOutcome.WAITING_FOR_REPORTER);
        lenient().when(row.getCountdownState()).thenReturn("CLOSE_DUE");
        lenient().when(row.getCountdownFrom()).thenReturn(COMMENTED_AT);
        lenient().when(row.getCountdownDueAt()).thenReturn(NOW);
        lenient().when(row.getBestTicketId()).thenReturn(BEST_TICKET_ID);
        lenient().when(row.getCountdownAttempts()).thenAnswer(inv -> attempts.get());

        CountdownServiceImpl countdown = tickService(row, OPEN_MEDIUM_ISSUE);
        given(jira.commentAuthorsSince(JIRA_ACCOUNT, ISSUE_KEY, COMMENTED_AT)).willReturn(List.of());
        given(jira.assigneeChangesSince(JIRA_ACCOUNT, ISSUE_KEY, COMMENTED_AT)).willReturn(List.of());
        given(jira.doneTransition(JIRA_ACCOUNT, ISSUE_KEY)).willReturn(DoneTransition.of(TRANSITION_DONE_ID));
        doThrow(new JiraUnavailableException(503)).when(jira).transition(JIRA_ACCOUNT, ISSUE_KEY, TRANSITION_DONE_ID);
        doThrow(new JiraUnavailableException(503))
                .when(handover)
                .handOver(ISSUE_KEY, IssueOutcome.HANDED_TO_PERSON, "CLOSE_FAILED");
        Instant retryAt = tick1.plus(Duration.ofMinutes(45));
        given(suggestionResultRepository.recordAttemptAndHoldUntil(SUGGESTION_ID, retryAt))
                .willAnswer(inv -> {
                    attempts.incrementAndGet();
                    return 1;
                });

        // Tick 1 (3rd attempt): transition 503 -> ACTION_FAILED recorded, handOver 503 -> row held still CLOSE_DUE.
        countdown.tick(tick1);

        verify(recorder)
                .record(
                        ISSUE_KEY,
                        null,
                        null,
                        List.of(new TimelineEvent(
                                TimelineEventType.ACTION_FAILED,
                                tick1,
                                ActorType.SYSTEM,
                                null,
                                null,
                                null,
                                "CLOSE_UNAVAILABLE",
                                null,
                                "close-failed:CLOSE_UNAVAILABLE")));
        verify(handover).handOver(ISSUE_KEY, IssueOutcome.HANDED_TO_PERSON, "CLOSE_FAILED");
        verify(suggestionResultRepository).recordAttemptAndHoldUntil(eq(SUGGESTION_ID), eq(retryAt));
        verify(suggestionResultRepository, never()).stopRunningCountdown(any());
        verify(suggestionResultRepository, never()).markClosedNoResponse(any(), any());
        verifyNoInteractions(notifier, events);

        // Tick 2: Jira recovers -> transition is tried once more and closes normally.
        doNothing().when(jira).transition(JIRA_ACCOUNT, ISSUE_KEY, TRANSITION_DONE_ID);
        given(suggestionResultRepository.markClosedNoResponse(SUGGESTION_ID, tick2))
                .willReturn(1);

        countdown.tick(tick2);

        verify(suggestionResultRepository).markClosedNoResponse(SUGGESTION_ID, tick2);
        verify(recorder)
                .record(
                        ISSUE_KEY,
                        null,
                        null,
                        List.of(new TimelineEvent(
                                TimelineEventType.CLOSED_NO_RESPONSE,
                                tick2,
                                ActorType.SYSTEM,
                                null,
                                null,
                                null,
                                null,
                                null,
                                "closed-no-response")));
        verify(events).publishEvent(new IssueClosedEvent(ISSUE_KEY, IssueOutcome.CLOSED_NO_RESPONSE, BEST_TICKET_ID));
        verifyNoInteractions(notifier);
    }

    @Test
    void recordsActionFailedBeforeHandingOver_BUG_456() {
        SuggestionResult row = closeDueRow(0, BEST_TICKET_ID);
        given(jira.doneTransition(JIRA_ACCOUNT, ISSUE_KEY)).willReturn(DoneTransition.none(Problem.NO_DONE_TRANSITION));
        given(handover.handOver(ISSUE_KEY, IssueOutcome.HANDED_TO_PERSON, "CLOSE_FAILED"))
                .willReturn(new HandoverResult(HandoverResult.Status.ASSIGNED_DEFAULT, RESOLVER_ID, null));
        given(ports.projectManagers(PROJECT_ID)).willReturn(Set.of(PM_ID));

        closeStep().run(row, OPEN_MEDIUM_ISSUE, JIRA_ACCOUNT, NOW);

        InOrder order = inOrder(recorder, handover, notifier);
        order.verify(recorder)
                .record(
                        ISSUE_KEY,
                        null,
                        null,
                        List.of(new TimelineEvent(
                                TimelineEventType.ACTION_FAILED,
                                NOW,
                                ActorType.SYSTEM,
                                null,
                                null,
                                null,
                                "NO_DONE_TRANSITION",
                                null,
                                "close-failed:NO_DONE_TRANSITION")));
        order.verify(handover).handOver(ISSUE_KEY, IssueOutcome.HANDED_TO_PERSON, "CLOSE_FAILED");
        order.verify(notifier)
                .actionFailed(
                        new IssueNotice(ISSUE_KEY, ISSUE_SUMMARY, "ITSUP"),
                        Set.of(PM_ID),
                        "Closing for no response failed: the workflow has no transition to Done.",
                        "failed:" + SUGGESTION_ID + ":NO_DONE_TRANSITION:CLOSE_FAILED");
    }

    @Test
    void keepsActionFailedWhenHandOverIsUnavailable_BUG_456() {
        SuggestionResult row = closeDueRow(0, BEST_TICKET_ID);
        given(jira.doneTransition(JIRA_ACCOUNT, ISSUE_KEY)).willReturn(DoneTransition.none(Problem.NO_DONE_TRANSITION));
        doThrow(new JiraUnavailableException(503))
                .when(handover)
                .handOver(ISSUE_KEY, IssueOutcome.HANDED_TO_PERSON, "CLOSE_FAILED");

        assertThatThrownBy(() -> closeStep().run(row, OPEN_MEDIUM_ISSUE, JIRA_ACCOUNT, NOW))
                .isInstanceOfSatisfying(JiraUnavailableException.class, e -> assertThat(e.getStatus())
                        .isEqualTo(503));

        verify(recorder)
                .record(
                        ISSUE_KEY,
                        null,
                        null,
                        List.of(new TimelineEvent(
                                TimelineEventType.ACTION_FAILED,
                                NOW,
                                ActorType.SYSTEM,
                                null,
                                null,
                                null,
                                "NO_DONE_TRANSITION",
                                null,
                                "close-failed:NO_DONE_TRANSITION")));
        verifyNoInteractions(notifier, events);
    }

    @Test
    void doesNotOverwriteOutcomeOrRecordEventWhenReporterAnsweredSolvedMeanwhile_AC_018_2_row_93() {
        SuggestionResult row = closeDueRow(0, BEST_TICKET_ID);
        given(jira.doneTransition(JIRA_ACCOUNT, ISSUE_KEY)).willReturn(DoneTransition.of(TRANSITION_DONE_ID));
        given(suggestionResultRepository.markClosedNoResponse(SUGGESTION_ID, NOW))
                .willReturn(0);

        closeStep().run(row, OPEN_MEDIUM_ISSUE, JIRA_ACCOUNT, NOW);

        verify(jira).transition(JIRA_ACCOUNT, ISSUE_KEY, TRANSITION_DONE_ID);
        verify(suggestionResultRepository).markClosedNoResponse(SUGGESTION_ID, NOW);
        verify(suggestionResultRepository, never()).updateOutcome(any(), any());
        verifyNoInteractions(recorder, events, handover, notifier);
    }

    @Test
    void propagatesJira401SoTickPausesWorkspaceInsteadOfHandingOver_AC_018_6() {
        SuggestionResult row = closeDueRow(0, BEST_TICKET_ID);
        given(jira.doneTransition(JIRA_ACCOUNT, ISSUE_KEY)).willReturn(DoneTransition.of(TRANSITION_DONE_ID));
        doThrow(new JiraRejectedException(401)).when(jira).transition(JIRA_ACCOUNT, ISSUE_KEY, TRANSITION_DONE_ID);

        assertThatThrownBy(() -> closeStep().run(row, OPEN_MEDIUM_ISSUE, JIRA_ACCOUNT, NOW))
                .isInstanceOfSatisfying(JiraRejectedException.class, e -> assertThat(e.getStatus())
                        .isEqualTo(401));

        verifyNoInteractions(handover, recorder, notifier, events, suggestionResultRepository);
    }

    @Test
    void logsOnlyIssueKeyReasonAttemptAndStatusNeverSummaryOrToken_AC_021_7(CapturedOutput output) {
        SuggestionResult row = closeDueRow(2, BEST_TICKET_ID);
        lenient().when(row.getIssueSummary()).thenReturn("Confidential payroll outage for alice@acme.test");
        given(jira.doneTransition(JIRA_ACCOUNT, ISSUE_KEY)).willReturn(DoneTransition.of(TRANSITION_DONE_ID));
        doThrow(new JiraUnavailableException(503)).when(jira).transition(JIRA_ACCOUNT, ISSUE_KEY, TRANSITION_DONE_ID);
        given(handover.handOver(ISSUE_KEY, IssueOutcome.HANDED_TO_PERSON, "CLOSE_FAILED"))
                .willReturn(new HandoverResult(HandoverResult.Status.ASSIGNED_DEFAULT, RESOLVER_ID, null));
        given(ports.projectManagers(PROJECT_ID)).willReturn(Set.of(PM_ID));

        closeStep().run(row, OPEN_MEDIUM_ISSUE, JIRA_ACCOUNT, NOW);

        assertThat(output)
                .contains(ISSUE_KEY)
                .contains("CLOSE_UNAVAILABLE")
                .contains("503")
                .doesNotContain("Confidential payroll outage")
                .doesNotContain("alice@acme.test")
                .doesNotContain("secret-token")
                .doesNotContain(REPORTER_JIRA_ID);
    }

    @Test
    void isNotTransactionalSoJiraCallsRunOutsideDatabaseTransactions_AC_018_2() throws Exception {
        Method run = CountdownCloseStep.class.getDeclaredMethod(
                "run", SuggestionResult.class, TrackerIssueState.class, JiraAccount.class, Instant.class);

        assertThat(CountdownCloseStep.class.isAnnotationPresent(Transactional.class))
                .isFalse();
        assertThat(run.isAnnotationPresent(Transactional.class)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2, 3, 4, 5})
    void rejectsAMissingArgumentWithoutTouchingJira_AC_018_2(int missing) {
        SuggestionResult row = closeDueRow(0, BEST_TICKET_ID);
        SuggestionResult noKey = closeDueRow(0, BEST_TICKET_ID);
        SuggestionResult blankKey = closeDueRow(0, BEST_TICKET_ID);
        lenient().when(noKey.getJiraIssueKey()).thenReturn(null);
        lenient().when(blankKey.getJiraIssueKey()).thenReturn("  ");

        assertThatThrownBy(() -> closeStep()
                        .run(
                                missing == 0 ? null : missing == 1 ? noKey : missing == 2 ? blankKey : row,
                                missing == 3 ? null : OPEN_MEDIUM_ISSUE,
                                missing == 4 ? null : JIRA_ACCOUNT,
                                missing == 5 ? null : NOW))
                .isInstanceOf(IllegalArgumentException.class);

        verifyNoInteractions(jira, handover, recorder, notifier, events, suggestionResultRepository);
    }

    static Stream<Arguments> doneTransitionReadFailures() {
        return Stream.of(
                Arguments.of(new JiraRejectedException(401), 0, null),
                Arguments.of(new JiraUnavailableException(503), 0, null),
                Arguments.of(new JiraUnavailableException(0), 2, "CLOSE_UNAVAILABLE"),
                Arguments.of(new JiraRejectedException(0), 0, "CLOSE_REFUSED"));
    }

    @ParameterizedTest
    @MethodSource("doneTransitionReadFailures")
    void retriesOrHandsOverWhenTheDoneTransitionCannotBeRead_AC_018_6_AC_018_8(
            RuntimeException failure, int attempts, String handedOverReason) {
        SuggestionResult row = closeDueRow(attempts, BEST_TICKET_ID);
        doThrow(failure).when(jira).doneTransition(JIRA_ACCOUNT, ISSUE_KEY);

        if (handedOverReason == null) {
            assertThatThrownBy(() -> closeStep().run(row, OPEN_MEDIUM_ISSUE, JIRA_ACCOUNT, NOW))
                    .isSameAs(failure);
            verifyNoInteractions(handover, recorder, notifier, events, suggestionResultRepository);
            return;
        }
        closeStep().run(row, OPEN_MEDIUM_ISSUE, JIRA_ACCOUNT, NOW);

        verify(handover).handOver(ISSUE_KEY, IssueOutcome.HANDED_TO_PERSON, "CLOSE_FAILED");
        verify(notifier)
                .actionFailed(
                        any(),
                        any(),
                        eq(IssueAssistReasons.text(handedOverReason)),
                        eq("failed:" + SUGGESTION_ID + ":" + handedOverReason + ":CLOSE_FAILED"));
        verify(jira, never()).transition(any(), any(), any());
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            nullValues = "NULL",
            value = {
                "NULL        | ITSUP | ITSUP-42 | ITSUP-42    | ITSUP",
                "'  '        | NULL  | ITSUP-42 | ITSUP-42    | ITSUP",
                "Printer jam | ' '   | ITSUP-42 | Printer jam | ITSUP",
                "Printer jam | NULL  | NODASH   | Printer jam | NULL"
            })
    void namesTheIssueByTitleAndProjectWhenTellingManagersTheCloseFailed_AC_018_8(
            String summary, String projectKey, String issueKey, String title, String project) {
        SuggestionResult row = closeDueRow(0, BEST_TICKET_ID);
        lenient().when(row.getJiraIssueKey()).thenReturn(issueKey);
        lenient().when(row.getIssueSummary()).thenReturn(summary);
        TrackerIssueState state = new TrackerIssueState("indeterminate", "Medium", null, null, projectKey, "software");
        given(jira.doneTransition(JIRA_ACCOUNT, issueKey)).willReturn(DoneTransition.none(Problem.NO_DONE_TRANSITION));

        closeStep().run(row, state, JIRA_ACCOUNT, NOW);

        verify(notifier).actionFailed(eq(new IssueNotice(issueKey, title, project)), any(), any(), any());
    }

    private SuggestionResult closeDueRow(int attempts, UUID bestTicketId) {
        SuggestionResult row = mock(SuggestionResult.class);
        lenient().when(row.getId()).thenReturn(SUGGESTION_ID);
        lenient().when(row.getProjectId()).thenReturn(PROJECT_ID);
        lenient().when(row.getJiraIssueKey()).thenReturn(ISSUE_KEY);
        lenient().when(row.getIssueSummary()).thenReturn(ISSUE_SUMMARY);
        lenient().when(row.getOutcome()).thenReturn(IssueOutcome.WAITING_FOR_REPORTER);
        lenient().when(row.getCountdownState()).thenReturn("CLOSE_DUE");
        lenient().when(row.getCountdownFrom()).thenReturn(COMMENTED_AT);
        lenient().when(row.getCountdownDueAt()).thenReturn(NOW);
        lenient().when(row.getCountdownAttempts()).thenReturn(attempts);
        lenient().when(row.getBestTicketId()).thenReturn(bestTicketId);
        return row;
    }

    private CountdownCloseStep closeStep() {
        return closeStep(new CountdownTransactions());
    }

    private CountdownCloseStep closeStep(CountdownTransactions transactions) {
        return new CountdownCloseStep(
                jira, handover, recorder, notifier, ports, suggestionResultRepository, transactions, events);
    }

    private CountdownServiceImpl tickService(SuggestionResult row, TrackerIssueState state) {
        CountdownPauseRepository pauseRepository = mock(CountdownPauseRepository.class);
        JiraServiceAccount serviceAccount = mock(JiraServiceAccount.class);
        JiraAccountLinkLookup jiraAccountLinks = mock(JiraAccountLinkLookup.class);
        CountdownReminderStep reminderStep = mock(CountdownReminderStep.class);
        WorkingHours workingHours = mock(WorkingHours.class);
        CountdownTransactions transactions = new CountdownTransactions();
        CountdownStopCheck stopCheck = new CountdownStopCheck(
                jira, jiraAccountLinks, ports, handover, recorder, suggestionResultRepository, transactions);

        given(ports.workingHours()).willReturn(Optional.of(workingHours));
        given(ports.isWorkspaceSuspended()).willReturn(false);
        given(ports.autoClose(PROJECT_ID)).willReturn(new AutoClose(true, 8, 16));
        given(serviceAccount.current()).willReturn(Optional.of(JIRA_ACCOUNT));
        given(pauseRepository.findBySingletonTrue()).willReturn(Optional.empty());
        given(suggestionResultRepository.findPendingCountdowns(any(Pageable.class)))
                .willReturn(List.of());
        given(suggestionResultRepository.findDueCountdowns(any(), eq(PageRequest.of(0, 50))))
                .willReturn(List.of(row));
        given(suggestionResultRepository.claimCountdown(eq(SUGGESTION_ID), eq("CLOSE_DUE"), any(), any()))
                .willReturn(1);
        given(jira.issueState(JIRA_ACCOUNT, ISSUE_KEY)).willReturn(state);

        return new CountdownServiceImpl(
                suggestionResultRepository,
                pauseRepository,
                serviceAccount,
                jira,
                ports,
                stopCheck,
                reminderStep,
                closeStep(transactions),
                transactions,
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private static final class TrackingTransactions extends CountdownTransactions {

        private final AtomicBoolean active = new AtomicBoolean(false);
        private final AtomicInteger count = new AtomicInteger(0);

        @Override
        public void run(Runnable action) {
            count.incrementAndGet();
            active.set(true);
            try {
                action.run();
            } finally {
                active.set(false);
            }
        }

        boolean inTransaction() {
            return active.get();
        }

        int txCount() {
            return count.get();
        }
    }
}
