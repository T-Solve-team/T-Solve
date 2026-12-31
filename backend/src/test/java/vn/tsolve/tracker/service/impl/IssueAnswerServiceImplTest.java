package vn.tsolve.tracker.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import vn.tsolve.tracker.client.TicketTrackerClient;
import vn.tsolve.tracker.dto.ActorType;
import vn.tsolve.tracker.dto.AnswerKind;
import vn.tsolve.tracker.dto.DoneTransition;
import vn.tsolve.tracker.dto.DoneTransition.Problem;
import vn.tsolve.tracker.dto.HandoverResult;
import vn.tsolve.tracker.dto.IssueAnswerPreview;
import vn.tsolve.tracker.dto.IssueAnswerView;
import vn.tsolve.tracker.dto.IssueNotice;
import vn.tsolve.tracker.dto.IssueOutcome;
import vn.tsolve.tracker.dto.JiraAccount;
import vn.tsolve.tracker.dto.TimelineEvent;
import vn.tsolve.tracker.dto.TimelineEventType;
import vn.tsolve.tracker.dto.TrackerIssueState;
import vn.tsolve.tracker.entity.IssueAnswerToken;
import vn.tsolve.tracker.entity.SuggestionResult;
import vn.tsolve.tracker.event.IssueClosedEvent;
import vn.tsolve.tracker.exception.IssueAnswerException;
import vn.tsolve.tracker.exception.JiraRejectedException;
import vn.tsolve.tracker.exception.JiraUnavailableException;
import vn.tsolve.tracker.repository.IssueAssistEventRepository;
import vn.tsolve.tracker.repository.SuggestionResultRepository;
import vn.tsolve.tracker.service.IssueAssistNotifier;
import vn.tsolve.tracker.service.IssueAssistRecorder;
import vn.tsolve.tracker.service.IssueHandover;
import vn.tsolve.tracker.service.JiraServiceAccount;

@ExtendWith({MockitoExtension.class, OutputCaptureExtension.class})
@MockitoSettings(strictness = Strictness.LENIENT)
class IssueAnswerServiceImplTest {

    private static final String CLOSING_NOTE =
            "The reporter confirmed that this issue is solved. Please close it in Jira."
                    + " T-Solve did not close it: the workflow has no way to Done from this status.";
    private static final UUID SUGGESTION_ID = UUID.fromString("0c9f3e52-6a41-4d7b-8e2f-91b3c5d7a640");
    private static final UUID PROJECT = UUID.fromString("5b0e7a1c-3f2d-4e8b-9c11-2a7d4f6e8b01");
    private static final UUID BEST_TICKET = UUID.fromString("3a7c1e90-5b2d-4f6a-8c13-9e0d2b4f6a71");
    private static final UUID PM = UUID.fromString("bbbbbbbb-cccc-dddd-eeee-ffffffffffff");
    private static final String KEY = "ITSUP-1";
    private static final String REPORTER = "acc-reporter";
    private static final String TOKEN = "t".repeat(43);
    private static final JiraAccount ACCOUNT =
            new JiraAccount("https://acme.atlassian.net", "1324a887-45db-1bf4-1e99-ef0ff456d421", "secret-token");

    @Mock
    private AnswerTokens tokens;

    @Mock
    private SuggestionResultRepository repository;

    @Mock
    private JiraServiceAccount serviceAccount;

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
    private ApplicationEventPublisher events;

    @Mock
    private AnswerFollowUpQueue followUps;

    @Mock
    private IssueAssistEventRepository eventRepository;

    private SuggestionResult row;

    @BeforeEach
    void setUp() {
        row = waiting(null);
        given(row.hasSuggestion()).willReturn(true);
        given(row.hasComment()).willReturn(true);
        given(repository.findByJiraIssueKey(KEY)).willReturn(Optional.of(row));
        given(repository.lockForAnswer(SUGGESTION_ID)).willReturn(Optional.of(row));
        given(repository.recordAnswer(eq(SUGGESTION_ID), anyString(), any())).willReturn(1);
        given(repository.findById(SUGGESTION_ID)).willReturn(Optional.of(row));
        given(serviceAccount.current()).willReturn(Optional.of(ACCOUNT));
        given(jira.issueState(ACCOUNT, KEY)).willReturn(state("indeterminate"));
        given(tokens.claim(any(), any())).willReturn(true);
        given(jira.doneTransition(ACCOUNT, KEY)).willReturn(DoneTransition.of("31"));
        given(repository.markSolvedAutomatically(eq(SUGGESTION_ID), any())).willReturn(1);
        given(ports.projectManagers(PROJECT)).willReturn(Set.of(PM));
        given(handover.handOver(any(), any(), any(), any()))
                .willReturn(new HandoverResult(HandoverResult.Status.KEPT_ASSIGNEE, PM, null));
    }

    @Test
    void AC_010_3_nonReporterGets403Msg08BeforeSuggestionLookup() {
        assertThatThrownBy(() -> service().answerFromPanel(KEY, "another", AnswerKind.SOLVED))
                .isInstanceOfSatisfying(IssueAnswerException.class, error -> {
                    assertThat(error.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
                    assertThat(error.getCode()).isEqualTo("MSG08");
                });
        verifyNoInteractions(repository, tokens, recorder, handover, events);
    }

    @Test
    void AC_010_4_noResultNoSolutionOrEarlierAnswerConflictsWithoutWriting() {
        SuggestionResult missing = waiting(null);
        given(repository.findByJiraIssueKey(KEY)).willReturn(Optional.empty(), Optional.of(missing), Optional.of(row));
        given(row.getReporterAnswer()).willReturn("YES", "NO");
        for (int i = 0; i < 4; i++) {
            assertPanelConflict();
        }
        verify(repository, never()).recordAnswer(any(), any(), any());
        verifyNoInteractions(tokens, recorder, handover, events);
    }

    @Test
    void AC_010_4_tokenWonWhilePanelWasReadingJira() {
        given(repository.lockForAnswer(SUGGESTION_ID)).willReturn(Optional.empty());
        assertPanelConflict();
        verify(repository, never()).recordAnswer(any(), anyString(), any());
        verifyNoInteractions(tokens, recorder, handover, events);
    }

    @Test
    void AC_010_4_losingPanelSubmissionDoesNotRepeatActions() {
        given(repository.recordAnswer(eq(SUGGESTION_ID), anyString(), any())).willReturn(0);
        assertPanelConflict();
        verifyNoInteractions(tokens, recorder, handover, events);
    }

    @Test
    void AC_010_5_onlyCurrentReporterSeesQuestionForUnansweredPostedComment() {
        given(row.hasComment()).willReturn(false, true);
        assertThat(service().canAnswerFromPanel(KEY, REPORTER)).isFalse();
        given(row.getReporterAnswer()).willReturn("NO", null, null);
        assertThat(service().canAnswerFromPanel(KEY, REPORTER)).isFalse();
        verifyNoInteractions(jira);
        assertThat(service().canAnswerFromPanel(KEY, "another")).isFalse();
        assertThat(service().canAnswerFromPanel(KEY, REPORTER)).isTrue();
        given(jira.issueState(ACCOUNT, KEY)).willThrow(new JiraUnavailableException(503));
        assertThat(service().canAnswerFromPanel(KEY, REPORTER)).isFalse();
        verifyNoInteractions(tokens, recorder);
    }

    @Test
    void AC_010_6_AC_017_1_panelSolvedExpiresBothTokensClosesAndPublishes() {
        panelAnswer(AnswerKind.SOLVED);
        verify(jira).transition(ACCOUNT, KEY, "31");
        verify(repository).markSolvedAutomatically(eq(SUGGESTION_ID), any());
        verify(events).publishEvent(new IssueClosedEvent(KEY, IssueOutcome.SOLVED_AUTOMATICALLY, BEST_TICKET));
        assertThat(recordedEvents())
                .extracting(TimelineEvent::type)
                .containsExactly(TimelineEventType.ANSWERED, TimelineEventType.CLOSED);
        verifyNoInteractions(handover);
    }

    @Test
    void AC_010_6_AC_017_6_panelSolvedKeepsAnswerAndNotifiesManagersWhenDoneFails() {
        given(jira.doneTransition(ACCOUNT, KEY)).willReturn(DoneTransition.none(Problem.NO_DONE_TRANSITION));
        panelAnswer(AnswerKind.SOLVED);
        assertThat(recordedEvents())
                .extracting(TimelineEvent::reason)
                .containsExactly("SOLVED", "SOLVED_NO_DONE_TRANSITION");
        verify(handover).handOver(KEY, IssueOutcome.SOLVED_AUTOMATICALLY, "SOLVED_CLOSE_FAILED", CLOSING_NOTE);
        verify(notifier).actionFailed(any(), eq(Set.of(PM)), anyString(), anyString());
        verifyNoInteractions(events);
    }

    @Test
    void AC_010_7_AC_017_2_panelNotSolvedExpiresBothTokensAndHandsOver() {
        panelAnswer(AnswerKind.NOT_SOLVED);
        verify(handover).handOver(KEY, IssueOutcome.HANDED_TO_PERSON, "REPORTER_NOT_SOLVED");
        verify(jira, never()).transition(any(), any(), any());
        verifyNoInteractions(events);
    }

    private void panelAnswer(AnswerKind kind) {
        SuggestionResult answered = waiting(kind.storedAnswer());
        given(repository.findById(SUGGESTION_ID)).willReturn(Optional.of(answered));
        service().answerFromPanel(KEY, REPORTER, kind);
        Instant at = recordedEvents().getFirst().at();
        verify(repository).recordAnswer(SUGGESTION_ID, kind.storedAnswer(), at);
        verify(tokens).expireAll(SUGGESTION_ID, at);
        verify(tokens, never()).claim(any(), any());
    }

    private void assertPanelConflict() {
        assertThatThrownBy(() -> service().answerFromPanel(KEY, REPORTER, AnswerKind.NOT_SOLVED))
                .isInstanceOfSatisfying(IssueAnswerException.class, error -> {
                    assertThat(error.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(error.getCode()).isEqualTo("MSG06");
                });
    }

    @Test
    void solvedClosesTheIssueAndPublishesIssueClosedLoggingNoToken_AC_017_1_AC_017_5(CapturedOutput output) {
        IssueAnswerToken token = token(AnswerKind.SOLVED, null, null);
        answeredAfterClaim(AnswerKind.SOLVED);

        IssueAnswerView view = service().answer(TOKEN);

        assertThat(view).isEqualTo(new IssueAnswerView(KEY, "VPN drops", AnswerKind.SOLVED, true, false, true));
        verify(tokens).claim(eq(token), any());
        verify(repository).recordAnswer(eq(SUGGESTION_ID), eq("YES"), any());
        verify(jira).transition(ACCOUNT, KEY, "31");
        verify(repository).markSolvedAutomatically(eq(SUGGESTION_ID), any());
        verify(events).publishEvent(new IssueClosedEvent(KEY, IssueOutcome.SOLVED_AUTOMATICALLY, BEST_TICKET));
        assertThat(recordedEvents())
                .extracting(TimelineEvent::type)
                .containsExactly(TimelineEventType.ANSWERED, TimelineEventType.CLOSED);
        assertThat(recordedEvents().get(0).actorType()).isEqualTo(ActorType.REPORTER);
        verifyNoInteractions(handover);
        assertThat(output).contains(KEY).doesNotContain(TOKEN);
    }

    @Test
    void notSolvedHandsTheIssueToAResolver_AC_017_2() {
        token(AnswerKind.NOT_SOLVED, null, null);
        answeredAfterClaim(AnswerKind.NOT_SOLVED);

        IssueAnswerView view = service().answer(TOKEN);

        assertThat(view).isEqualTo(new IssueAnswerView(KEY, "VPN drops", AnswerKind.NOT_SOLVED, true, true, false));
        verify(repository).recordAnswer(eq(SUGGESTION_ID), eq("NO"), any());
        verify(handover).handOver(KEY, IssueOutcome.HANDED_TO_PERSON, "REPORTER_NOT_SOLVED");
        verify(jira, never()).transition(any(), any(), any());
        verifyNoInteractions(events);
    }

    @Test
    void openingALinkRecordsNothingAndReadsNoJira_AC_017_3() {
        IssueAnswerToken token = token(AnswerKind.SOLVED, null, null);

        assertThat(service().preview(TOKEN))
                .isEqualTo(new IssueAnswerPreview(KEY, "VPN drops", AnswerKind.SOLVED, true, false));

        verify(tokens, never()).claim(eq(token), any());
        verify(repository, never()).recordAnswer(any(), any(), any());
        verifyNoInteractions(jira, recorder, handover, events, followUps);
    }

    @Test
    void anUnknownOrMalformedTokenIs404_AC_017_4_E114_E115() {
        given(tokens.find(TOKEN)).willReturn(Optional.empty());

        assertThatThrownBy(() -> service().preview(TOKEN)).isInstanceOf(IssueAnswerException.class);

        assertThatThrownBy(() -> service().answer(TOKEN))
                .isInstanceOf(IssueAnswerException.class)
                .hasMessageNotContaining(TOKEN);
        verifyNoInteractions(jira, recorder, handover);
    }

    @ParameterizedTest
    @CsvSource({
        "NOT_SOLVED, true,  , true",
        "SOLVED,     true,  , false",
        "NOT_SOLVED, false, , false",
        "NOT_SOLVED, true, 2026-12-14T08:30:00Z, false"
    })
    void aUsedOrExpiredTokenShowsTheEarlierAnswerAndRecordsNothing_AC_017_4(
            AnswerKind kind, boolean used, Instant reasonAt, boolean reasonAllowed) {
        Instant at = Instant.parse("2026-12-14T08:00:00Z");
        token(kind, used ? at : null, used ? null : at);
        SuggestionResult handed = waiting("NO");
        given(handed.getOutcome()).willReturn(IssueOutcome.HANDED_TO_PERSON);
        given(handed.getReasonAt()).willReturn(reasonAt);
        given(repository.findById(SUGGESTION_ID)).willReturn(Optional.of(handed));

        IssueAnswerView view = service().answer(TOKEN);

        assertThat(view)
                .isEqualTo(new IssueAnswerView(KEY, "VPN drops", AnswerKind.NOT_SOLVED, false, reasonAllowed, false));
        assertThat(service().preview(TOKEN))
                .isEqualTo(new IssueAnswerPreview(KEY, "VPN drops", AnswerKind.NOT_SOLVED, false, reasonAllowed));
        verifyNoInteractions(jira, recorder, handover);
        verify(tokens, never()).claim(any(), any());
    }

    @Test
    void anIssueThatNoLongerWaitsOrIsClosedInJiraRecordsNothingAndExpiresTheTokens_TR3_E110() {
        token(AnswerKind.SOLVED, null, null);
        SuggestionResult closed = waiting(null);
        given(closed.getOutcome()).willReturn(IssueOutcome.CLOSED_NO_RESPONSE);
        given(repository.findById(SUGGESTION_ID)).willReturn(Optional.of(closed));

        IssueAnswerView noLongerWaiting = service().answer(TOKEN);

        assertThat(noLongerWaiting.recorded()).isFalse();
        assertThat(noLongerWaiting.answer()).isNull();
        verify(tokens, never()).claim(any(), any());

        // The Issue is closed in Jira: the tokens expire.
        given(repository.findById(SUGGESTION_ID)).willReturn(Optional.of(row));
        given(jira.issueState(ACCOUNT, KEY)).willReturn(state("done"));

        IssueAnswerView view = service().answer(TOKEN);

        assertThat(view.recorded()).isFalse();
        verify(tokens).expireAll(eq(SUGGESTION_ID), any());
        verify(tokens, never()).claim(any(), any());
        verifyNoInteractions(recorder);
    }

    @Test
    void jiraUnreadableBeforeRecordingIs503AndRecordsNothing_E111() {
        token(AnswerKind.SOLVED, null, null);
        given(jira.issueState(ACCOUNT, KEY))
                .willThrow(new JiraUnavailableException(503))
                .willThrow(new JiraRejectedException(403));

        assertThatThrownBy(() -> service().answer(TOKEN)).isInstanceOf(IssueAnswerException.class);
        assertThatThrownBy(() -> service().answer(TOKEN)).isInstanceOf(IssueAnswerException.class);
        given(serviceAccount.current()).willReturn(Optional.empty());
        assertThatThrownBy(() -> service().answer(TOKEN)).isInstanceOf(IssueAnswerException.class);

        verify(tokens, never()).claim(any(), any());
        verifyNoInteractions(recorder, handover);
    }

    @Test
    void AC_010_4_AC_017_4_lostAnswerWriteDoesNotRunFollowUp_BUG_518() {
        token(AnswerKind.SOLVED, null, null);
        given(repository.recordAnswer(eq(SUGGESTION_ID), anyString(), any())).willReturn(0);
        SuggestionResult winner = waiting("NO");
        given(repository.findById(SUGGESTION_ID)).willReturn(Optional.of(row), Optional.of(winner));

        IssueAnswerView view = service().answer(TOKEN);

        assertThat(view.recorded()).isFalse();
        assertThat(view.answer()).isEqualTo(AnswerKind.NOT_SOLVED);
        verifyNoInteractions(recorder, handover, events);
    }

    @Test
    void theSecondTabGetsTheEarlierAnswer_E109() {
        token(AnswerKind.NOT_SOLVED, null, null);
        given(tokens.claim(any(), any())).willReturn(false);
        SuggestionResult answered = waiting("YES");
        given(repository.findById(SUGGESTION_ID)).willReturn(Optional.of(row), Optional.of(answered));

        IssueAnswerView view = service().answer(TOKEN);

        assertThat(view).isEqualTo(new IssueAnswerView(KEY, "VPN drops", AnswerKind.SOLVED, false, false, false));
        verify(repository, never()).recordAnswer(any(), anyString(), any());
        verifyNoInteractions(recorder, handover);
    }

    @Test
    void anIssueACountdownStepClosedWhileTheAnswerCameInCountsAsSolved_BUG_503() {
        token(AnswerKind.SOLVED, null, null);
        answeredAfterClaim(AnswerKind.SOLVED);
        given(jira.issueState(ACCOUNT, KEY)).willReturn(state("indeterminate"), state("done"));
        given(jira.doneTransition(ACCOUNT, KEY)).willReturn(DoneTransition.none(Problem.NO_DONE_TRANSITION));

        assertThat(service().answer(TOKEN).recorded()).isTrue();

        verify(repository).markSolvedAutomatically(eq(SUGGESTION_ID), any());
        verify(jira, never()).transition(any(), any(), any());
        verifyNoInteractions(handover, notifier);
    }

    @Test
    void noDoneTransitionKeepsTheAnswerHandsOverAndTellsTheManagers_AC_017_6() {
        token(AnswerKind.SOLVED, null, null);
        answeredAfterClaim(AnswerKind.SOLVED);
        given(jira.doneTransition(ACCOUNT, KEY)).willReturn(DoneTransition.none(Problem.NO_DONE_TRANSITION));

        IssueAnswerView view = service().answer(TOKEN);

        assertThat(view.recorded()).isTrue();
        assertThat(view.closed()).isFalse();
        assertThat(recordedEvents())
                .extracting(TimelineEvent::type)
                .containsExactly(TimelineEventType.ANSWERED, TimelineEventType.ACTION_FAILED);
        assertThat(recordedEvents().get(1).reason()).isEqualTo("SOLVED_NO_DONE_TRANSITION");
        verify(handover).handOver(KEY, IssueOutcome.SOLVED_AUTOMATICALLY, "SOLVED_CLOSE_FAILED", CLOSING_NOTE);
        verify(notifier).actionFailed(any(), eq(Set.of(PM)), anyString(), anyString());
        verify(repository, never()).markSolvedAutomatically(any(), any());
        verifyNoInteractions(events);
    }

    @ParameterizedTest
    @EnumSource(Problem.class)
    void aSolvedIssueTSolveMayNotCloseIsLeftToAPerson_AC_017_7_AC_017_8_BUG_832(Problem problem) {
        token(AnswerKind.SOLVED, null, null);
        answeredAfterClaim(AnswerKind.SOLVED);
        given(jira.doneTransition(ACCOUNT, KEY)).willReturn(DoneTransition.none(problem));

        assertThat(service().answer(TOKEN).closed()).isFalse();

        verify(jira, never()).transition(any(), any(), any());
        verify(jira, never()).addComment(any(), any(), any(), anyBoolean());
        verify(handover)
                .handOver(
                        KEY,
                        IssueOutcome.SOLVED_AUTOMATICALLY,
                        "SOLVED_CLOSE_FAILED",
                        IssueAssistReasons.closingNote("SOLVED_" + problem.name()));
        verifyNoInteractions(events);
    }

    @Test
    void anAssigneeWithoutAnAccountIsToldOnTheIssueOnce_AC_017_9() {
        token(AnswerKind.SOLVED, null, null);
        answeredAfterClaim(AnswerKind.SOLVED);
        given(jira.doneTransition(ACCOUNT, KEY)).willReturn(DoneTransition.none(Problem.NO_DONE_TRANSITION));
        given(handover.handOver(any(), any(), any(), any()))
                .willReturn(new HandoverResult(HandoverResult.Status.KEPT_ASSIGNEE, null, "ASSIGNEE_NOT_IN_TSOLVE"));
        given(jira.addComment(any(), any(), any(), anyBoolean())).willThrow(new JiraRejectedException(403));

        assertThat(service().answer(TOKEN).recorded()).isTrue();

        verify(jira).addComment(ACCOUNT, KEY, List.of("T-Solve: " + CLOSING_NOTE), false);
        verify(notifier).actionFailed(any(), eq(Set.of(PM)), anyString(), anyString());
        verifyNoInteractions(followUps);
    }

    @Test
    void aRefusedTransitionOrNoJiraConnectionIsHandledTheSameWay_AC_017_6() {
        token(AnswerKind.SOLVED, null, null);
        SuggestionResult answered = waiting("YES");
        given(answered.getIssueSummary()).willReturn(" ", (String) null);
        given(repository.findById(SUGGESTION_ID)).willReturn(Optional.of(row), Optional.of(answered));
        willThrow(new JiraRejectedException(403)).given(jira).transition(ACCOUNT, KEY, "31");

        service().answer(TOKEN);
        given(serviceAccount.current()).willReturn(Optional.empty());
        service().finish(SUGGESTION_ID);

        verify(handover, times(2))
                .handOver(eq(KEY), eq(IssueOutcome.SOLVED_AUTOMATICALLY), eq("SOLVED_CLOSE_FAILED"), anyString());
        ArgumentCaptor<IssueNotice> notice = ArgumentCaptor.forClass(IssueNotice.class);
        verify(notifier, times(2)).actionFailed(notice.capture(), eq(Set.of(PM)), anyString(), anyString());
        assertThat(notice.getValue()).isEqualTo(new IssueNotice(KEY, KEY, "ITSUP"));
        assertThat(recordedEvents())
                .extracting(TimelineEvent::reason)
                .contains("SOLVED_CLOSE_REFUSED", "JIRA_NOT_CONNECTED");
    }

    @Test
    void jiraUnavailableAfterTheClaimQueuesTheFollowUpAndStillThanks_E112() {
        token(AnswerKind.SOLVED, null, null);
        answeredAfterClaim(AnswerKind.SOLVED);
        willThrow(new JiraUnavailableException(503)).given(jira).transition(ACCOUNT, KEY, "31");

        IssueAnswerView view = service().answer(TOKEN);

        assertThat(view.recorded()).isTrue();
        assertThat(view.closed()).isFalse();
        verify(followUps).enqueue(SUGGESTION_ID, KEY);
        verifyNoInteractions(handover, events);
    }

    @Test
    void theFollowUpFinishesOnlyAnIssueStillWaitingWithAnAnswer_E112() {
        SuggestionResult handed = waiting("NO");
        given(handed.getOutcome()).willReturn(IssueOutcome.HANDED_TO_PERSON);
        SuggestionResult unanswered = waiting(null);
        SuggestionResult closedMeanwhile = waiting("YES");
        given(repository.findById(SUGGESTION_ID))
                .willReturn(
                        Optional.empty(), Optional.of(handed), Optional.of(unanswered), Optional.of(closedMeanwhile));
        given(repository.markSolvedAutomatically(eq(SUGGESTION_ID), any())).willReturn(0);

        for (int run = 0; run < 4; run++) {
            service().finish(SUGGESTION_ID);
        }

        verify(jira).transition(ACCOUNT, KEY, "31");
        verifyNoInteractions(handover, recorder, events);
    }

    private IssueAnswerToken token(AnswerKind kind, Instant usedAt, Instant expiredAt) {
        IssueAnswerToken token = mock(IssueAnswerToken.class);
        given(token.getSuggestionId()).willReturn(SUGGESTION_ID);
        given(token.getKind()).willReturn(kind);
        given(token.getUsedAt()).willReturn(usedAt);
        given(token.getExpiredAt()).willReturn(expiredAt);
        given(token.isUnused()).willReturn(usedAt == null && expiredAt == null);
        given(tokens.find(TOKEN)).willReturn(Optional.of(token));
        return token;
    }

    // After the claim, finish reads the row again with the answer stored.
    private void answeredAfterClaim(AnswerKind kind) {
        SuggestionResult answered = waiting(kind.storedAnswer());
        SuggestionResult closed = waiting(kind.storedAnswer());
        given(closed.getClosedAt()).willReturn(Instant.parse("2027-01-01T08:00:00Z"));
        AtomicBoolean marked = new AtomicBoolean();
        given(repository.markSolvedAutomatically(eq(SUGGESTION_ID), any())).willAnswer(call -> {
            marked.set(true);
            return 1;
        });
        AtomicInteger reads = new AtomicInteger();
        given(repository.findById(SUGGESTION_ID)).willAnswer(call -> {
            if (reads.getAndIncrement() == 0) {
                return Optional.of(row);
            }
            return Optional.of(marked.get() ? closed : answered);
        });
    }

    private List<TimelineEvent> recordedEvents() {
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<TimelineEvent>> events = ArgumentCaptor.forClass(List.class);
        verify(recorder, atLeastOnce()).record(eq(KEY), any(), any(), events.capture());
        return events.getAllValues().stream().flatMap(List::stream).toList();
    }

    private static SuggestionResult waiting(String reporterAnswer) {
        SuggestionResult result = mock(SuggestionResult.class);
        given(result.getId()).willReturn(SUGGESTION_ID);
        given(result.getProjectId()).willReturn(PROJECT);
        given(result.getJiraIssueKey()).willReturn(KEY);
        given(result.getIssueSummary()).willReturn("VPN drops");
        given(result.getOutcome()).willReturn(IssueOutcome.WAITING_FOR_REPORTER);
        given(result.getReporterAnswer()).willReturn(reporterAnswer);
        given(result.getBestTicketId()).willReturn(BEST_TICKET);
        return result;
    }

    private static TrackerIssueState state(String category) {
        return new TrackerIssueState(category, "Medium", null, "acc-reporter", "ITSUP", "software");
    }

    private IssueAnswerServiceImpl service() {
        return new IssueAnswerServiceImpl(
                tokens,
                repository,
                serviceAccount,
                jira,
                handover,
                recorder,
                notifier,
                ports,
                new CountdownTransactions(),
                events,
                followUps,
                eventRepository);
    }
}
