package vn.tsolve.tracker.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willReturn;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.context.ApplicationEventPublisher;
import vn.tsolve.tracker.client.TicketTrackerClient;
import vn.tsolve.tracker.dto.IssueOutcome;
import vn.tsolve.tracker.dto.JiraAccount;
import vn.tsolve.tracker.dto.TimelineEvent;
import vn.tsolve.tracker.dto.TimelineEventType;
import vn.tsolve.tracker.dto.TrackerIssueState;
import vn.tsolve.tracker.entity.IssueAssistEvent;
import vn.tsolve.tracker.entity.SuggestionResult;
import vn.tsolve.tracker.event.IssueClosedEvent;
import vn.tsolve.tracker.event.IssueReopenedEvent;
import vn.tsolve.tracker.exception.JiraRejectedException;
import vn.tsolve.tracker.exception.JiraUnavailableException;
import vn.tsolve.tracker.repository.IssueAssistEventRepository;
import vn.tsolve.tracker.repository.SuggestionResultRepository;
import vn.tsolve.tracker.service.IssueAssistRecorder;
import vn.tsolve.tracker.service.IssueHandover;
import vn.tsolve.tracker.service.JiraServiceAccount;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class IssueStatusChangesImplTest {

    private static final UUID SUGGESTION_ID = UUID.fromString("0c9f3e52-6a41-4d7b-8e2f-91b3c5d7a640");
    private static final String KEY = "ITSUP-1";
    private static final Instant CLOSED_AT = Instant.parse("2026-12-10T09:00:00Z");
    private static final String REOPEN_KEY = "reopened:" + CLOSED_AT;

    @Mock
    private SuggestionResultRepository repository;

    @Mock
    private AnswerTokens tokens;

    @Mock
    private IssueHandover handover;

    @Mock
    private IssueAssistRecorder recorder;

    @Mock
    private ApplicationEventPublisher events;

    @Mock
    private AnswerFollowUpQueue followUps;

    @Mock
    private IssueAssistEventRepository eventRepository;

    @Mock
    private JiraServiceAccount serviceAccount;

    @Mock
    private TicketTrackerClient jira;

    @BeforeEach
    void reopenRecordedOnceAsked() {
        IssueAssistEvent reopened = mock(IssueAssistEvent.class);
        given(reopened.getDedupeKey()).willReturn(REOPEN_KEY);
        given(eventRepository.findBySuggestionIdOrderByOccurredAtAscIdAsc(SUGGESTION_ID))
                .willReturn(List.of(reopened));
    }

    @Test
    void recordsAReopenWithinZDaysOfASolvedCloseAsAWrongSuggestion_AC_019_2_AC_019_3() {
        stored(IssueOutcome.SOLVED_AUTOMATICALLY, "YES");

        changes(7).movedOutOfDone(KEY, CLOSED_AT.plus(7, ChronoUnit.DAYS));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<TimelineEvent>> recorded = ArgumentCaptor.forClass(List.class);
        verify(recorder).record(eq(KEY), eq(null), eq(null), recorded.capture());
        assertThat(recorded.getValue()).singleElement().satisfies(event -> {
            assertThat(event.type()).isEqualTo(TimelineEventType.REOPENED);
            assertThat(event.dedupeKey()).isEqualTo(REOPEN_KEY);
        });
        verify(handover).handOver(KEY, IssueOutcome.REOPENED, "REOPENED_IN_JIRA");
        verify(events).publishEvent(new IssueReopenedEvent(KEY, true));
        verifyNoMoreInteractions(events);
        verifyNoInteractions(tokens);
    }

    @Test
    void aReopenAfterNoResponseIsNotAWrongSuggestion_AC_019_3() {
        stored(IssueOutcome.CLOSED_NO_RESPONSE, null);

        changes(7).movedOutOfDone(KEY, CLOSED_AT.plus(1, ChronoUnit.DAYS));

        verify(events).publishEvent(new IssueReopenedEvent(KEY, false));
        verifyNoMoreInteractions(events);
    }

    @Test
    void recordsNothingAfterZDays_AC_019_6_E123() {
        stored(IssueOutcome.SOLVED_AUTOMATICALLY, "YES");

        changes(7).movedOutOfDone(KEY, CLOSED_AT.plus(7, ChronoUnit.DAYS).plusSeconds(1));

        verifyNoInteractions(recorder, handover);
        verify(events).publishEvent(new IssueReopenedEvent(KEY, false));
        verifyNoMoreInteractions(events);
    }

    @Test
    void recordsNothingForAnIssueNotClosedByTsolveOrAlreadyReopened_AC_019_6_E124() {
        for (IssueOutcome outcome :
                List.of(IssueOutcome.WAITING_FOR_REPORTER, IssueOutcome.HANDED_TO_PERSON, IssueOutcome.REOPENED)) {
            stored(outcome, null);
            changes(7).movedOutOfDone(KEY, CLOSED_AT.plusSeconds(60));
        }

        changes(7).movedOutOfDone("ITSUP-404", CLOSED_AT.plusSeconds(60));

        verifyNoInteractions(recorder, handover);
        verify(events, times(3)).publishEvent(new IssueReopenedEvent(KEY, false));
        verify(events).publishEvent(new IssueReopenedEvent("ITSUP-404", false));
        verifyNoMoreInteractions(events);
    }

    @Test
    void queuesTheFollowUpWhenTheHandOverCannotReachJira_E125() {
        stored(IssueOutcome.SOLVED_AUTOMATICALLY, "YES");
        willThrow(new JiraUnavailableException(503)).given(handover).handOver(any(), any(), any());

        assertThatCode(() -> changes(7).movedOutOfDone(KEY, CLOSED_AT.plusSeconds(60)))
                .doesNotThrowAnyException();

        verify(followUps).enqueue(SUGGESTION_ID, KEY);
        verifyNoInteractions(events);
    }

    @Test
    void publishesReopenedWhenTheReopenCannotBeRecorded_AC_019_8_BUG_557() {
        stored(IssueOutcome.SOLVED_AUTOMATICALLY, "YES");
        willThrow(new IllegalStateException("database down")).given(recorder).record(any(), any(), any(), any());

        assertThatCode(() -> changes(7).movedOutOfDone(KEY, CLOSED_AT.plusSeconds(60)))
                .doesNotThrowAnyException();

        verify(events).publishEvent(new IssueReopenedEvent(KEY, false));
        verifyNoMoreInteractions(events);
        verifyNoInteractions(handover, followUps);
    }

    @Test
    void theFollowUpPublishesAfterAnyFailedHandOver_AC_019_9_BUG_557() {
        stored(IssueOutcome.SOLVED_AUTOMATICALLY, "YES");
        willThrow(new IllegalStateException("database down"))
                .willReturn(null)
                .given(handover)
                .handOver(any(), any(), any());

        assertThatCode(() -> changes(7).movedOutOfDone(KEY, CLOSED_AT.plusSeconds(60)))
                .doesNotThrowAnyException();

        verify(followUps).enqueue(SUGGESTION_ID, KEY);
        verifyNoInteractions(events);

        changes(7).finishReopen(SUGGESTION_ID);

        verify(events).publishEvent(new IssueReopenedEvent(KEY, true));
        verifyNoMoreInteractions(events);
    }

    @Test
    void publishesWhenTheHandOverFailsAfterItsOutcomeIsStored_AC_019_9_BUG_557() {
        stored(IssueOutcome.SOLVED_AUTOMATICALLY, "YES");
        given(handover.handOver(any(), any(), any())).willAnswer(call -> {
            stored(IssueOutcome.REOPENED, "YES");
            throw new IllegalStateException("members not readable");
        });

        changes(7).movedOutOfDone(KEY, CLOSED_AT.plusSeconds(60));

        verify(events).publishEvent(new IssueReopenedEvent(KEY, true));
        verifyNoMoreInteractions(events);
        verifyNoInteractions(followUps);
    }

    @Test
    void theFollowUpFinishesOnlyARecordedReopenOfAnIssueStillClosed_E125() {
        stored(IssueOutcome.SOLVED_AUTOMATICALLY, "YES");
        given(eventRepository.findBySuggestionIdOrderByOccurredAtAscIdAsc(SUGGESTION_ID))
                .willReturn(List.of());
        changes(7).finishReopen(SUGGESTION_ID);
        changes(7).finishReopen(UUID.fromString("7e21a4b8-0d5c-4f39-a6e1-c48b2d9f0e17"));
        stored(IssueOutcome.REOPENED, "YES");
        changes(7).finishReopen(SUGGESTION_ID);

        verifyNoInteractions(handover, events);
    }

    @Test
    void aLateReopenOfAnIssueDoneAgainEndsClosed_AC_019_2_AC_019_7_BUG_556() {
        stored(IssueOutcome.SOLVED_AUTOMATICALLY, "YES");
        JiraAccount account = mock(JiraAccount.class);
        given(serviceAccount.current()).willReturn(Optional.of(account));
        given(jira.issueState(account, KEY)).willReturn(new TrackerIssueState("done", null, null, null, null, null));

        changes(7).finishReopen(SUGGESTION_ID);

        verify(handover).handOver(KEY, IssueOutcome.REOPENED, "REOPENED_IN_JIRA");
        InOrder ordered = inOrder(events);
        ordered.verify(events).publishEvent(new IssueReopenedEvent(KEY, true));
        ordered.verify(events).publishEvent(new IssueClosedEvent(KEY, IssueOutcome.CLOSED_IN_JIRA, null));
        verifyNoMoreInteractions(events);
    }

    @Test
    void aReopenOfAnIssueStillOpenPublishesOnlyReopened_AC_019_2_BUG_556() {
        stored(IssueOutcome.SOLVED_AUTOMATICALLY, "YES");
        JiraAccount account = mock(JiraAccount.class);
        given(serviceAccount.current()).willReturn(Optional.of(account));
        given(jira.issueState(account, KEY))
                .willReturn(new TrackerIssueState("indeterminate", null, null, null, null, null));

        changes(7).finishReopen(SUGGESTION_ID);

        verify(handover).handOver(KEY, IssueOutcome.REOPENED, "REOPENED_IN_JIRA");
        verify(events).publishEvent(new IssueReopenedEvent(KEY, true));
        verifyNoMoreInteractions(events);
    }

    @Test
    void readsJiraBeforeTheHandOverSoAnUnavailableJiraIsRetried_E125_BUG_556() {
        stored(IssueOutcome.SOLVED_AUTOMATICALLY, "YES");
        JiraAccount account = mock(JiraAccount.class);
        given(serviceAccount.current()).willReturn(Optional.of(account));
        JiraUnavailableException unavailable = new JiraUnavailableException(503);
        given(jira.issueState(account, KEY)).willThrow(unavailable);

        assertThatThrownBy(() -> changes(7).finishReopen(SUGGESTION_ID)).isSameAs(unavailable);

        verifyNoInteractions(handover, events);
    }

    @Test
    void handsOverWhenJiraRefusesTheStatusRead_BUG_556() {
        stored(IssueOutcome.SOLVED_AUTOMATICALLY, "YES");
        JiraAccount account = mock(JiraAccount.class);
        given(serviceAccount.current()).willReturn(Optional.of(account));
        given(jira.issueState(account, KEY)).willThrow(new JiraRejectedException(403));

        changes(7).finishReopen(SUGGESTION_ID);

        verify(handover).handOver(KEY, IssueOutcome.REOPENED, "REOPENED_IN_JIRA");
        verify(events).publishEvent(new IssueReopenedEvent(KEY, true));
        verifyNoMoreInteractions(events);
    }

    @Test
    void expiresTheAnswerLinksAndPublishesWhenTheIssueMovesIntoDone_TR3_AC_019_7() {
        stored(IssueOutcome.WAITING_FOR_REPORTER, null);
        Instant at = Instant.parse("2026-12-14T10:00:00Z");

        changes(7).movedIntoDone(KEY, at);

        verify(tokens).expireAll(SUGGESTION_ID, at);
        verifyNoInteractions(recorder, handover);
        verify(events).publishEvent(new IssueClosedEvent(KEY, IssueOutcome.CLOSED_IN_JIRA, null));
        verifyNoMoreInteractions(events);
    }

    @Test
    void aSolvedIssueAPersonClosesCountsForTheSolutionOnce_AC_017_10() {
        SuggestionResult row = stored(IssueOutcome.SOLVED_AUTOMATICALLY, "YES");
        UUID ticket = UUID.fromString("5b0f7a52-93c1-4a5e-8f43-1f0f6f5a7c21");
        given(row.getClosedAt()).willReturn(null);
        given(row.getBestTicketId()).willReturn(ticket);
        given(repository.markSolvedIssueClosed(SUGGESTION_ID, CLOSED_AT)).willReturn(1, 0);

        changes(7).movedIntoDone(KEY, CLOSED_AT);
        verify(events).publishEvent(new IssueClosedEvent(KEY, IssueOutcome.SOLVED_AUTOMATICALLY, ticket));

        changes(7).movedIntoDone(KEY, CLOSED_AT);
        verify(events).publishEvent(new IssueClosedEvent(KEY, IssueOutcome.CLOSED_IN_JIRA, null));
        verifyNoMoreInteractions(events);
    }

    @Test
    void aSolvedIssueNobodyHasClosedYetIsNotReopened_AC_017_10() {
        SuggestionResult row = stored(IssueOutcome.SOLVED_AUTOMATICALLY, "YES");
        given(row.getClosedAt()).willReturn(null);

        changes(7).movedOutOfDone(KEY, CLOSED_AT);

        verifyNoInteractions(recorder, handover, followUps);
        verify(events).publishEvent(new IssueReopenedEvent(KEY, false));
    }

    @Test
    void publishesWhenTheIssueMovesIntoDoneWithoutASuggestion_AC_019_7() {
        changes(7).movedIntoDone(KEY, CLOSED_AT);

        verifyNoInteractions(tokens, recorder, handover);
        verify(events).publishEvent(new IssueClosedEvent(KEY, IssueOutcome.CLOSED_IN_JIRA, null));
        verifyNoMoreInteractions(events);
    }

    @Test
    void publishesWhenAnswerLinkExpiryFails_AC_019_7_E127() {
        stored(IssueOutcome.WAITING_FOR_REPORTER, null);
        given(tokens.expireAll(SUGGESTION_ID, CLOSED_AT)).willThrow(new IllegalStateException("database down"));

        assertThatCode(() -> changes(7).movedIntoDone(KEY, CLOSED_AT)).doesNotThrowAnyException();

        verifyNoInteractions(recorder, handover);
        verify(events).publishEvent(new IssueClosedEvent(KEY, IssueOutcome.CLOSED_IN_JIRA, null));
        verifyNoMoreInteractions(events);
    }

    @Test
    void neverThrowsIntoTheWebhook_E125_AC_019_8_BUG_557() {
        given(repository.findByJiraIssueKey(KEY)).willThrow(new IllegalStateException("database down"));

        assertThatCode(() -> changes(7).movedOutOfDone(KEY, CLOSED_AT)).doesNotThrowAnyException();
        verify(events).publishEvent(new IssueReopenedEvent(KEY, false));
        verifyNoInteractions(recorder, handover, followUps);
        assertThatCode(() -> changes(7).movedIntoDone(KEY, CLOSED_AT)).doesNotThrowAnyException();
        verify(events).publishEvent(new IssueClosedEvent(KEY, IssueOutcome.CLOSED_IN_JIRA, null));

        willReturn(Optional.empty()).given(repository).findByJiraIssueKey(KEY);
        willThrow(new IllegalStateException("publisher down")).given(events).publishEvent(any(Object.class));

        assertThatCode(() -> changes(7).movedIntoDone(KEY, CLOSED_AT)).doesNotThrowAnyException();
        assertThatCode(() -> changes(7).movedOutOfDone(KEY, CLOSED_AT)).doesNotThrowAnyException();

        stored(IssueOutcome.SOLVED_AUTOMATICALLY, "YES");
        assertThatCode(() -> changes(7).movedOutOfDone(KEY, CLOSED_AT)).doesNotThrowAnyException();

        verify(events, times(2)).publishEvent(new IssueClosedEvent(KEY, IssueOutcome.CLOSED_IN_JIRA, null));
        verify(events, times(2)).publishEvent(new IssueReopenedEvent(KEY, false));
        verify(events).publishEvent(new IssueReopenedEvent(KEY, true));
        verifyNoMoreInteractions(events);
    }

    @Test
    void refusesANegativeWindow_AC_019_2() {
        assertThatThrownBy(() -> changes(-1)).isInstanceOf(IllegalStateException.class);
        verify(repository, never()).findByJiraIssueKey(any());
    }

    private SuggestionResult stored(IssueOutcome outcome, String reporterAnswer) {
        SuggestionResult row = mock(SuggestionResult.class);
        given(row.getId()).willReturn(SUGGESTION_ID);
        given(row.getJiraIssueKey()).willReturn(KEY);
        given(row.getOutcome()).willReturn(outcome);
        given(row.getClosedAt()).willReturn(CLOSED_AT);
        given(row.getReporterAnswer()).willReturn(reporterAnswer);
        given(repository.findByJiraIssueKey(KEY)).willReturn(Optional.of(row));
        given(repository.findById(SUGGESTION_ID)).willReturn(Optional.of(row));
        return row;
    }

    private IssueStatusChangesImpl changes(int reopenDays) {
        return new IssueStatusChangesImpl(
                repository,
                tokens,
                handover,
                recorder,
                new CountdownTransactions(),
                events,
                followUps,
                eventRepository,
                serviceAccount,
                jira,
                reopenDays);
    }
}
