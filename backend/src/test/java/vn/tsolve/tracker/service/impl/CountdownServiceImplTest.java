package vn.tsolve.tracker.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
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
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.data.domain.PageRequest;
import org.springframework.transaction.annotation.Transactional;
import vn.tsolve.common.workspace.WorkingHours;
import vn.tsolve.common.workspace.WorkingHoursSettings;
import vn.tsolve.tracker.client.TicketTrackerClient;
import vn.tsolve.tracker.dto.AutoClose;
import vn.tsolve.tracker.dto.IssueOutcome;
import vn.tsolve.tracker.dto.JiraAccount;
import vn.tsolve.tracker.dto.TrackerIssueState;
import vn.tsolve.tracker.entity.CountdownPause;
import vn.tsolve.tracker.entity.SuggestionResult;
import vn.tsolve.tracker.exception.JiraRejectedException;
import vn.tsolve.tracker.exception.JiraUnavailableException;
import vn.tsolve.tracker.repository.CountdownPauseRepository;
import vn.tsolve.tracker.repository.SuggestionResultRepository;
import vn.tsolve.tracker.repository.SuggestionResultRepository.PendingCountdown;
import vn.tsolve.tracker.repository.SuggestionResultRepository.RunningCountdown;
import vn.tsolve.tracker.service.JiraServiceAccount;
import vn.tsolve.workspace.hours.WorkingTimeCalculator;

@ExtendWith({MockitoExtension.class, OutputCaptureExtension.class})
class CountdownServiceImplTest {

    private static final UUID PROJECT_ID = UUID.fromString("5b0e7a1c-3f2d-4e8b-9c11-2a7d4f6e8b01");
    private static final UUID SUGGESTION_1 = UUID.fromString("0c9f3e52-6a41-4d7b-8e2f-91b3c5d7a640");
    private static final UUID SUGGESTION_2 = UUID.fromString("1d8e4f63-7b52-4e8c-9f3a-a2c4d6e8b751");
    private static final JiraAccount JIRA_ACCOUNT =
            new JiraAccount("https://acme.atlassian.net", "1324a887-45db-1bf4-1e99-ef0ff456d421", "secret-token");
    private static final TrackerIssueState OPEN_ISSUE =
            new TrackerIssueState("indeterminate", "Medium", null, "rep-1", "ITSUP", "software");
    private static final WorkingHours DEFAULT_WORKING_HOURS = fakeWorkingHours(WorkingHoursSettings.DEFAULT);
    // Monday 2026-12-14 09:00 Asia/Ho_Chi_Minh = 2026-12-14T02:00:00Z.
    private static final Instant MON_09 = Instant.parse("2026-12-14T02:00:00Z");
    private static final Clock FIXED_CLOCK = Clock.fixed(MON_09, ZoneOffset.UTC);
    private static final PageRequest PENDING_PAGE = PageRequest.of(0, CountdownServiceImpl.PENDING_PAGE_SIZE);

    @Mock
    private SuggestionResultRepository suggestionResultRepository;

    @Mock
    private CountdownPauseRepository pauseRepository;

    @Mock
    private JiraServiceAccount serviceAccount;

    @Mock
    private TicketTrackerClient jira;

    @Mock
    private IssueAssistPorts ports;

    @Mock
    private CountdownStopCheck stopCheck;

    @Mock
    private CountdownReminderStep reminderStep;

    @Mock
    private CountdownCloseStep closeStep;

    @Test
    void leavesPendingWhenAutoCloseOffAndStartsItFromCommentTimeWhenTurnedOnLater_AC_018_3_row_89() {
        givenActiveWorkspaceWithWorkingHours();
        // Comment posted Mon 09:00 (+07:00); AutoClose turned on Wed 09:00 (+07:00).
        Instant commentedAt = MON_09;
        Instant wednesday09 = Instant.parse("2026-12-16T02:00:00Z");
        Instant expectedDue = DEFAULT_WORKING_HOURS.plus(commentedAt, Duration.ofHours(8));
        PendingCountdown pending = pendingRow(SUGGESTION_1, "ITSUP-1", IssueOutcome.WAITING_FOR_REPORTER, commentedAt);
        given(suggestionResultRepository.findPendingCountdowns(PENDING_PAGE)).willReturn(List.of(pending));
        given(suggestionResultRepository.findDueCountdowns(any(), eq(PageRequest.of(0, 50))))
                .willReturn(List.of());
        given(ports.autoClose(PROJECT_ID)).willReturn(new AutoClose(false, 8, 16), new AutoClose(true, 8, 16));

        CountdownServiceImpl countdown = service();
        countdown.tick(MON_09);
        verify(suggestionResultRepository, never()).startCountdown(any(), any());
        verifyNoInteractions(jira, stopCheck, reminderStep, closeStep);

        countdown.tick(wednesday09);
        verify(suggestionResultRepository).startCountdown(SUGGESTION_1, expectedDue);
    }

    @Test
    void looksForTheReportersCommentWhetherAutomaticClosingIsOnOrOff_AC_018_4() {
        givenActiveWorkspaceWithWorkingHours();
        UUID projectOff = UUID.fromString("5b0e7a1c-3f2d-4e8b-9c11-2a7d4f6e8b02");
        SuggestionResult off = countdownRow(
                SUGGESTION_1, projectOff, "ITOFF-1", IssueOutcome.WAITING_FOR_REPORTER, "PENDING", MON_09, null);
        Instant dueSoon = MON_09.plus(Duration.ofMinutes(10));
        SuggestionResult on = countdownRow(
                SUGGESTION_2, "ITSUP-2", IssueOutcome.WAITING_FOR_REPORTER, "REMINDER_DUE", MON_09, dueSoon);
        given(suggestionResultRepository.findCommentChecks(MON_09, PageRequest.of(0, 50)))
                .willReturn(List.of(off, on));
        // The look at a row never outlasts its own due step.
        given(suggestionResultRepository.claimCommentCheck(SUGGESTION_1, MON_09, MON_09.plus(Duration.ofMinutes(25))))
                .willReturn(1);
        given(suggestionResultRepository.claimCommentCheck(SUGGESTION_2, MON_09, dueSoon))
                .willReturn(1);
        given(jira.issueState(eq(JIRA_ACCOUNT), any())).willReturn(OPEN_ISSUE);
        given(ports.autoClose(projectOff)).willReturn(new AutoClose(false, 8, 16));
        given(ports.autoClose(PROJECT_ID)).willReturn(new AutoClose(true, 8, 16));

        service().tick(MON_09);

        verify(stopCheck).checkReporterComment(off, OPEN_ISSUE, JIRA_ACCOUNT, MON_09);
        verify(stopCheck).check(on, OPEN_ISSUE, JIRA_ACCOUNT, MON_09);
        verifyNoInteractions(reminderStep, closeStep);
    }

    @Test
    void stillLooksWhenClosingWasSwitchedOffAfterTheStepCameDue_AC_018_4() {
        givenActiveWorkspaceWithWorkingHours();
        UUID projectOff = UUID.fromString("5b0e7a1c-3f2d-4e8b-9c11-2a7d4f6e8b02");
        Instant overdue = MON_09.minus(Duration.ofHours(3));
        SuggestionResult off = countdownRow(
                SUGGESTION_1, projectOff, "ITOFF-1", IssueOutcome.WAITING_FOR_REPORTER, "CLOSE_DUE", MON_09, overdue);
        SuggestionResult on =
                countdownRow(SUGGESTION_2, "ITSUP-2", IssueOutcome.WAITING_FOR_REPORTER, "CLOSE_DUE", MON_09, overdue);
        given(suggestionResultRepository.findCommentChecks(any(), any())).willReturn(List.of(on, off));
        given(suggestionResultRepository.claimCommentCheck(SUGGESTION_1, MON_09, MON_09.plus(Duration.ofMinutes(25))))
                .willReturn(1);
        given(jira.issueState(JIRA_ACCOUNT, "ITOFF-1")).willReturn(OPEN_ISSUE);
        given(ports.autoClose(projectOff)).willReturn(new AutoClose(false, 8, 16));
        given(ports.autoClose(PROJECT_ID)).willReturn(new AutoClose(true, 8, 16));

        service().tick(MON_09);

        verify(stopCheck).checkReporterComment(off, OPEN_ISSUE, JIRA_ACCOUNT, MON_09);
        // Closing is on: the due step owns this row.
        verify(suggestionResultRepository, never()).claimCommentCheck(eq(SUGGESTION_2), any(), any());
    }

    @Test
    void looksAtNoCommentsWhileTheClosingSettingCannotBeRead_AC_018_4() {
        givenActiveWorkspaceWithWorkingHours();
        SuggestionResult row = dueRow(1, "CLOSE_DUE");
        given(suggestionResultRepository.findDueCountdowns(any(), any())).willReturn(List.of(row));
        given(suggestionResultRepository.findCommentChecks(any(), any())).willReturn(List.of(row));
        given(ports.autoClose(PROJECT_ID)).willThrow(new IllegalStateException("settings unavailable"));

        service().tick(MON_09);

        verify(suggestionResultRepository, never()).claimCommentCheck(any(), any(), any());
        verifyNoInteractions(jira, stopCheck);
    }

    @Test
    void oneFailedCommentCheckDoesNotStopTheOthersAndAnotherTicksRowIsSkipped_AC_018_4() {
        givenActiveWorkspaceWithWorkingHours();
        List<SuggestionResult> rows = List.of(dueRow(1, "PENDING"), dueRow(2, "PENDING"), dueRow(3, "PENDING"));
        given(suggestionResultRepository.findCommentChecks(any(), any())).willReturn(rows);
        given(suggestionResultRepository.claimCommentCheck(any(), any(), any())).willReturn(1, 0, 1);
        given(jira.issueState(JIRA_ACCOUNT, "ITSUP-1")).willThrow(new JiraRejectedException(404));
        given(jira.issueState(JIRA_ACCOUNT, "ITSUP-3")).willReturn(OPEN_ISSUE);
        given(ports.autoClose(PROJECT_ID)).willReturn(new AutoClose(false, 8, 16));

        service().tick(MON_09);

        verify(stopCheck).checkReporterComment(rows.get(2), OPEN_ISSUE, JIRA_ACCOUNT, MON_09);
        verify(jira, never()).issueState(JIRA_ACCOUNT, "ITSUP-2");
    }

    @Test
    void pausesWhenJiraRefusesTheCredentialsDuringACommentCheck_AC_018_4_AC_018_6() {
        givenActiveWorkspaceWithWorkingHours();
        List<SuggestionResult> rows = List.of(dueRow(1, "PENDING"), dueRow(2, "PENDING"));
        given(ports.autoClose(PROJECT_ID)).willReturn(new AutoClose(false, 8, 16));
        given(suggestionResultRepository.findCommentChecks(any(), any())).willReturn(rows);
        given(suggestionResultRepository.claimCommentCheck(any(), any(), any())).willReturn(1);
        given(jira.issueState(JIRA_ACCOUNT, "ITSUP-1")).willThrow(new JiraRejectedException(401));
        CountdownPause pause = CountdownPause.unpaused();
        given(pauseRepository.findBySingletonTrueForUpdate()).willReturn(Optional.of(pause));

        service().tick(MON_09);

        assertThat(pause.getJiraLostAt()).isEqualTo(MON_09);
        verify(jira, never()).issueState(JIRA_ACCOUNT, "ITSUP-2");
        verifyNoInteractions(stopCheck);
    }

    @Test
    void scansPendingCountdownsAcrossMultiplePagesByIdCursor_AC_018_3() {
        givenActiveWorkspaceWithWorkingHours();
        List<PendingCountdown> firstPage = new ArrayList<>();
        for (int i = 0; i < CountdownServiceImpl.PENDING_PAGE_SIZE; i++) {
            UUID id = new UUID(0L, i + 1L);
            firstPage.add(pendingRow(id, "ITSUP-" + (i + 1), IssueOutcome.WAITING_FOR_REPORTER, MON_09));
        }
        UUID lastOfFirstPage = firstPage.get(firstPage.size() - 1).getId();
        UUID secondPageId1 = new UUID(0L, CountdownServiceImpl.PENDING_PAGE_SIZE + 1L);
        UUID secondPageId2 = new UUID(0L, CountdownServiceImpl.PENDING_PAGE_SIZE + 2L);
        List<PendingCountdown> secondPage = List.of(
                pendingRow(secondPageId1, "ITSUP-201", IssueOutcome.WAITING_FOR_REPORTER, MON_09),
                pendingRow(secondPageId2, "ITSUP-202", IssueOutcome.WAITING_FOR_REPORTER, MON_09));
        Instant expectedDue = DEFAULT_WORKING_HOURS.plus(MON_09, Duration.ofHours(8));

        given(suggestionResultRepository.findPendingCountdowns(PENDING_PAGE)).willReturn(firstPage);
        given(suggestionResultRepository.findPendingCountdownsAfter(lastOfFirstPage, PENDING_PAGE))
                .willReturn(secondPage);
        given(suggestionResultRepository.findDueCountdowns(MON_09, PageRequest.of(0, 50)))
                .willReturn(List.of());
        given(ports.autoClose(PROJECT_ID)).willReturn(new AutoClose(true, 8, 16));

        service().tick(MON_09);

        verify(suggestionResultRepository).findPendingCountdowns(PENDING_PAGE);
        verify(suggestionResultRepository).findPendingCountdownsAfter(lastOfFirstPage, PENDING_PAGE);
        verify(suggestionResultRepository, times(CountdownServiceImpl.PENDING_PAGE_SIZE + 2))
                .startCountdown(any(), eq(expectedDue));
        verify(suggestionResultRepository).startCountdown(secondPageId2, expectedDue);
    }

    @Test
    void countsReminderDueAcrossWeekendInWorkspaceTimeZone_AC_018_7_row_92() {
        givenActiveWorkspaceWithWorkingHours();
        // Friday 2026-12-11 16:00 Asia/Ho_Chi_Minh (+07:00) = 2026-12-11T09:00:00Z.
        Instant friday16 = Instant.parse("2026-12-11T09:00:00Z");
        // Monday 2026-12-14 15:00 Asia/Ho_Chi_Minh (+07:00) = 2026-12-14T08:00:00Z.
        Instant monday15 = Instant.parse("2026-12-14T08:00:00Z");
        PendingCountdown pending = pendingRow(SUGGESTION_1, "ITSUP-1", IssueOutcome.WAITING_FOR_REPORTER, friday16);
        given(suggestionResultRepository.findPendingCountdowns(PENDING_PAGE)).willReturn(List.of(pending));
        given(suggestionResultRepository.findDueCountdowns(friday16, PageRequest.of(0, 50)))
                .willReturn(List.of());
        given(ports.autoClose(PROJECT_ID)).willReturn(new AutoClose(true, 8, 16));

        service().tick(friday16);

        verify(suggestionResultRepository).startCountdown(SUGGESTION_1, monday15);
    }

    @Test
    void startsAndAdvancesNothingWhenWorkingHoursBeanAbsent_AC_018_7_row_106(CapturedOutput output) {
        given(ports.workingHours()).willReturn(Optional.empty());

        service().tick(MON_09);

        assertThat(output).contains("Working hours not available");
        verifyNoInteractions(
                suggestionResultRepository, pauseRepository, serviceAccount, jira, stopCheck, reminderStep, closeStep);
    }

    @Test
    void pausesAndDoesNothingWhenWorkspaceIsSuspended_AC_018_6_row_90() {
        given(ports.workingHours()).willReturn(Optional.of(DEFAULT_WORKING_HOURS));
        given(ports.isWorkspaceSuspended()).willReturn(true);
        given(pauseRepository.findBySingletonTrueForUpdate()).willReturn(Optional.of(CountdownPause.unpaused()));

        service().tick(MON_09);

        ArgumentCaptor<CountdownPause> saved = ArgumentCaptor.forClass(CountdownPause.class);
        verify(pauseRepository).insertSingletonIfMissing();
        verify(pauseRepository).save(saved.capture());
        assertThat(saved.getValue().getSuspendedAt()).isEqualTo(MON_09);
        assertThat(saved.getValue().getJiraLostAt()).isNull();
        assertThat(saved.getValue().getPausedSince()).isEqualTo(MON_09);
        verifyNoInteractions(serviceAccount, jira, suggestionResultRepository, stopCheck, reminderStep, closeStep);
    }

    @Test
    void recordsJiraLostOnTheLockedRowAfterEnsuringIt_BUG_455() {
        CountdownPause lockedRow = CountdownPause.unpaused();
        given(ports.workingHours()).willReturn(Optional.of(DEFAULT_WORKING_HOURS));
        given(ports.isWorkspaceSuspended()).willReturn(false);
        given(serviceAccount.current()).willReturn(Optional.empty());
        given(pauseRepository.findBySingletonTrueForUpdate()).willReturn(Optional.of(lockedRow));

        service().tick(MON_09);

        InOrder order = inOrder(pauseRepository);
        order.verify(pauseRepository).insertSingletonIfMissing();
        order.verify(pauseRepository).findBySingletonTrueForUpdate();
        order.verify(pauseRepository).save(lockedRow);
        verify(pauseRepository, never()).findBySingletonTrue();
        assertThat(lockedRow.getJiraLostAt()).isEqualTo(MON_09);
        assertThat(lockedRow.getPausedSince()).isEqualTo(MON_09);
        verifyNoInteractions(jira, suggestionResultRepository, stopCheck, reminderStep, closeStep);
    }

    @Test
    void shiftsRunningDueTimesAndPendingFromByWorkingTimeAfterTwoDaySuspension_AC_018_6_row_90() {
        // Suspended Mon 09:00 -> reactivated Wed 09:00 (+07:00): 18 working hours (Mon 8h + Tue 9h + Wed 1h).
        Instant wednesday09 = Instant.parse("2026-12-16T02:00:00Z");
        Instant originalDue = Instant.parse("2026-12-14T04:00:00Z"); // Mon 11:00 (+07:00)
        Instant originalFrom = Instant.parse("2026-12-14T01:30:00Z"); // Mon 08:30 (+07:00)
        Duration expectedShift = DEFAULT_WORKING_HOURS.between(MON_09, wednesday09);
        Instant expectedShiftedDue = DEFAULT_WORKING_HOURS.plus(originalDue, expectedShift);
        Instant expectedShiftedFrom = DEFAULT_WORKING_HOURS.plus(originalFrom, expectedShift);

        CountdownPause pause = new CountdownPause(MON_09, null, MON_09);
        RunningCountdown reminderRow = runningRow(SUGGESTION_1, "REMINDER_DUE", MON_09, originalDue);
        RunningCountdown pendingRow = runningRow(SUGGESTION_2, "PENDING", originalFrom, null);

        given(ports.workingHours()).willReturn(Optional.of(DEFAULT_WORKING_HOURS));
        given(ports.isWorkspaceSuspended()).willReturn(false);
        given(serviceAccount.current()).willReturn(Optional.of(JIRA_ACCOUNT));
        given(pauseRepository.findBySingletonTrue()).willReturn(Optional.of(pause));
        given(pauseRepository.findBySingletonTrueForUpdate()).willReturn(Optional.of(pause));
        given(suggestionResultRepository.findRunningCountdowns()).willReturn(List.of(reminderRow, pendingRow));
        given(suggestionResultRepository.findPendingCountdowns(PENDING_PAGE)).willReturn(List.of());
        given(suggestionResultRepository.findDueCountdowns(wednesday09, PageRequest.of(0, 50)))
                .willReturn(List.of());

        service().tick(wednesday09);

        assertThat(expectedShift).isEqualTo(Duration.ofHours(18));
        assertThat(pause.getSuspendedAt()).isNull();
        assertThat(pause.getJiraLostAt()).isNull();
        assertThat(pause.getPausedSince()).isNull();
        verify(pauseRepository).findBySingletonTrueForUpdate();
        verify(pauseRepository).save(pause);
        verify(suggestionResultRepository).shiftDueAt(SUGGESTION_1, expectedShiftedDue);
        verify(suggestionResultRepository).shiftPendingFrom(SUGGESTION_2, expectedShiftedFrom);
        verifyNoInteractions(jira);
    }

    @Test
    void skipsShiftWhenAnotherTickAlreadyClearedPauseBeforeLock_AC_018_6() {
        Instant wednesday09 = Instant.parse("2026-12-16T02:00:00Z");
        CountdownPause seenBeforeLock = new CountdownPause(MON_09, null, MON_09);
        CountdownPause alreadyClearedUnderLock = CountdownPause.unpaused();

        given(ports.workingHours()).willReturn(Optional.of(DEFAULT_WORKING_HOURS));
        given(ports.isWorkspaceSuspended()).willReturn(false);
        given(serviceAccount.current()).willReturn(Optional.of(JIRA_ACCOUNT));
        given(pauseRepository.findBySingletonTrue()).willReturn(Optional.of(seenBeforeLock));
        given(pauseRepository.findBySingletonTrueForUpdate()).willReturn(Optional.of(alreadyClearedUnderLock));
        given(suggestionResultRepository.findPendingCountdowns(PENDING_PAGE)).willReturn(List.of());
        given(suggestionResultRepository.findDueCountdowns(wednesday09, PageRequest.of(0, 50)))
                .willReturn(List.of());

        service().tick(wednesday09);

        verify(pauseRepository).findBySingletonTrueForUpdate();
        verify(pauseRepository, never()).save(any());
        verify(suggestionResultRepository, never()).findRunningCountdowns();
        verify(suggestionResultRepository, never()).shiftDueAt(any(), any());
        verify(suggestionResultRepository, never()).shiftPendingFrom(any(), any());
    }

    @Test
    void shiftsOnceFromFirstCauseToLastClearWhenSuspendedAndJiraLostOverlap_AC_018_6_row_90() {
        Instant t1Suspended = Instant.parse("2026-12-14T02:00:00Z"); // Mon 09:00 (+07:00)
        Instant t2ReactivatedButNoJira = Instant.parse("2026-12-14T05:00:00Z"); // Mon 12:00 (+07:00)
        Instant t3JiraStill401 = Instant.parse("2026-12-14T07:00:00Z"); // Mon 14:00 (+07:00)
        Instant t4JiraRestored = Instant.parse("2026-12-15T02:00:00Z"); // Tue 09:00 (+07:00) -> 9h total working time
        Instant originalDue = Instant.parse("2026-12-14T04:00:00Z"); // Mon 11:00 (+07:00)
        Duration fullPause = DEFAULT_WORKING_HOURS.between(t1Suspended, t4JiraRestored);
        Instant expectedShiftedDue = DEFAULT_WORKING_HOURS.plus(originalDue, fullPause);

        AtomicReference<CountdownPause> storedPause = new AtomicReference<>();
        given(ports.workingHours()).willReturn(Optional.of(DEFAULT_WORKING_HOURS));
        given(pauseRepository.insertSingletonIfMissing()).willAnswer(inv -> {
            storedPause.compareAndSet(null, CountdownPause.unpaused());
            return 1;
        });
        given(pauseRepository.findBySingletonTrue()).willAnswer(inv -> Optional.ofNullable(storedPause.get()));
        given(pauseRepository.findBySingletonTrueForUpdate()).willAnswer(inv -> Optional.ofNullable(storedPause.get()));
        given(pauseRepository.save(any(CountdownPause.class))).willAnswer(inv -> {
            CountdownPause saved = inv.getArgument(0);
            storedPause.set(saved);
            return saved;
        });

        CountdownServiceImpl countdown = service();

        // T1: Workspace is suspended.
        given(ports.isWorkspaceSuspended()).willReturn(true);
        countdown.tick(t1Suspended);
        assertThat(storedPause.get().getSuspendedAt()).isEqualTo(t1Suspended);
        assertThat(storedPause.get().getPausedSince()).isEqualTo(t1Suspended);
        verify(suggestionResultRepository, never()).shiftDueAt(any(), any());

        // T2: Workspace reactivated while Jira account is missing -> jira_lost_at set, paused_since stays T1.
        given(ports.isWorkspaceSuspended()).willReturn(false);
        given(serviceAccount.current()).willReturn(Optional.empty());
        countdown.tick(t2ReactivatedButNoJira);
        assertThat(storedPause.get().getSuspendedAt()).isNull();
        assertThat(storedPause.get().getJiraLostAt()).isEqualTo(t2ReactivatedButNoJira);
        assertThat(storedPause.get().getPausedSince()).isEqualTo(t1Suspended);
        verify(suggestionResultRepository, never()).shiftDueAt(any(), any());

        // T3: Account returns, but /myself still rejects with 401 -> still paused, paused_since kept at T1, no shift.
        given(serviceAccount.current()).willReturn(Optional.of(JIRA_ACCOUNT));
        doThrow(new JiraRejectedException(401)).when(jira).selfAccountId(JIRA_ACCOUNT);
        countdown.tick(t3JiraStill401);
        assertThat(storedPause.get().getJiraLostAt()).isEqualTo(t2ReactivatedButNoJira);
        assertThat(storedPause.get().getPausedSince()).isEqualTo(t1Suspended);
        verify(suggestionResultRepository, never()).shiftDueAt(any(), any());

        // T4: /myself answers 2xx -> single shift from T1 to T4.
        RunningCountdown dueRow = runningRow(SUGGESTION_1, "REMINDER_DUE", t1Suspended, originalDue);
        doReturn("bot-account-id").when(jira).selfAccountId(JIRA_ACCOUNT);
        given(suggestionResultRepository.findRunningCountdowns()).willReturn(List.of(dueRow));
        given(suggestionResultRepository.findPendingCountdowns(PENDING_PAGE)).willReturn(List.of());
        given(suggestionResultRepository.findDueCountdowns(t4JiraRestored, PageRequest.of(0, 50)))
                .willReturn(List.of());

        countdown.tick(t4JiraRestored);

        assertThat(storedPause.get().isPaused()).isFalse();
        verify(suggestionResultRepository, times(1)).shiftDueAt(SUGGESTION_1, expectedShiftedDue);
    }

    @Test
    void keepsFirstPausedSinceWhenJiraLostFirstThenWorkspaceSuspended_AC_018_6_row_90() {
        Instant t1JiraLost = Instant.parse("2026-12-14T02:00:00Z"); // Mon 09:00 (+07:00)
        Instant t2Suspended = Instant.parse("2026-12-14T04:00:00Z"); // Mon 11:00 (+07:00)
        Instant t3BothRestored = Instant.parse("2026-12-14T06:00:00Z"); // Mon 13:00 (+07:00) -> 4h total
        Instant originalDue = Instant.parse("2026-12-14T05:00:00Z");
        Instant expectedShiftedDue = DEFAULT_WORKING_HOURS.plus(originalDue, Duration.ofHours(4));

        AtomicReference<CountdownPause> storedPause = new AtomicReference<>();
        given(ports.workingHours()).willReturn(Optional.of(DEFAULT_WORKING_HOURS));
        given(pauseRepository.insertSingletonIfMissing()).willAnswer(inv -> {
            storedPause.compareAndSet(null, CountdownPause.unpaused());
            return 1;
        });
        given(pauseRepository.findBySingletonTrue()).willAnswer(inv -> Optional.ofNullable(storedPause.get()));
        given(pauseRepository.findBySingletonTrueForUpdate()).willAnswer(inv -> Optional.ofNullable(storedPause.get()));
        given(pauseRepository.save(any(CountdownPause.class))).willAnswer(inv -> {
            CountdownPause saved = inv.getArgument(0);
            storedPause.set(saved);
            return saved;
        });

        CountdownServiceImpl countdown = service();

        // T1: Jira account missing -> jira_lost_at = T1, paused_since = T1.
        given(ports.isWorkspaceSuspended()).willReturn(false);
        given(serviceAccount.current()).willReturn(Optional.empty());
        countdown.tick(t1JiraLost);
        assertThat(storedPause.get().getJiraLostAt()).isEqualTo(t1JiraLost);
        assertThat(storedPause.get().getPausedSince()).isEqualTo(t1JiraLost);

        // T2: Workspace also suspended -> suspended_at = T2, paused_since remains T1, no shift.
        given(ports.isWorkspaceSuspended()).willReturn(true);
        countdown.tick(t2Suspended);
        assertThat(storedPause.get().getSuspendedAt()).isEqualTo(t2Suspended);
        assertThat(storedPause.get().getJiraLostAt()).isEqualTo(t1JiraLost);
        assertThat(storedPause.get().getPausedSince()).isEqualTo(t1JiraLost);
        verify(suggestionResultRepository, never()).shiftDueAt(any(), any());

        // T3: Workspace active and Jira /myself answers 2xx -> single shift from T1 to T3.
        RunningCountdown dueRow = runningRow(SUGGESTION_1, "REMINDER_DUE", t1JiraLost, originalDue);
        given(ports.isWorkspaceSuspended()).willReturn(false);
        given(serviceAccount.current()).willReturn(Optional.of(JIRA_ACCOUNT));
        given(jira.selfAccountId(JIRA_ACCOUNT)).willReturn("bot-account-id");
        given(suggestionResultRepository.findRunningCountdowns()).willReturn(List.of(dueRow));
        given(suggestionResultRepository.findPendingCountdowns(PENDING_PAGE)).willReturn(List.of());
        given(suggestionResultRepository.findDueCountdowns(t3BothRestored, PageRequest.of(0, 50)))
                .willReturn(List.of());

        countdown.tick(t3BothRestored);

        assertThat(storedPause.get().isPaused()).isFalse();
        verify(suggestionResultRepository, times(1)).shiftDueAt(SUGGESTION_1, expectedShiftedDue);
    }

    @Test
    void pausesWhenNoJiraAccountAndShiftsWhenMyselfSucceeds_AC_018_6_row_91() {
        Instant t1Lost = MON_09;
        Instant t2Back = Instant.parse("2026-12-14T05:00:00Z"); // +3 working hours
        Instant originalDue = Instant.parse("2026-12-14T04:00:00Z");
        Instant expectedShiftedDue = DEFAULT_WORKING_HOURS.plus(originalDue, Duration.ofHours(3));

        AtomicReference<CountdownPause> storedPause = new AtomicReference<>();
        given(ports.workingHours()).willReturn(Optional.of(DEFAULT_WORKING_HOURS));
        given(ports.isWorkspaceSuspended()).willReturn(false);
        given(pauseRepository.insertSingletonIfMissing()).willAnswer(inv -> {
            storedPause.compareAndSet(null, CountdownPause.unpaused());
            return 1;
        });
        given(pauseRepository.findBySingletonTrue()).willAnswer(inv -> Optional.ofNullable(storedPause.get()));
        given(pauseRepository.findBySingletonTrueForUpdate()).willAnswer(inv -> Optional.ofNullable(storedPause.get()));
        given(pauseRepository.save(any(CountdownPause.class))).willAnswer(inv -> {
            CountdownPause saved = inv.getArgument(0);
            storedPause.set(saved);
            return saved;
        });

        CountdownServiceImpl countdown = service();

        given(serviceAccount.current()).willReturn(Optional.empty());
        countdown.tick(t1Lost);
        assertThat(storedPause.get().getJiraLostAt()).isEqualTo(t1Lost);
        assertThat(storedPause.get().getPausedSince()).isEqualTo(t1Lost);
        verifyNoInteractions(jira, suggestionResultRepository);

        RunningCountdown runningRow = runningRow(SUGGESTION_1, "CLOSE_DUE", t1Lost, originalDue);
        given(serviceAccount.current()).willReturn(Optional.of(JIRA_ACCOUNT));
        given(jira.selfAccountId(JIRA_ACCOUNT)).willReturn("bot-account-id");
        given(suggestionResultRepository.findRunningCountdowns()).willReturn(List.of(runningRow));
        given(suggestionResultRepository.findPendingCountdowns(PENDING_PAGE)).willReturn(List.of());
        given(suggestionResultRepository.findDueCountdowns(t2Back, PageRequest.of(0, 50)))
                .willReturn(List.of());

        countdown.tick(t2Back);

        assertThat(storedPause.get().isPaused()).isFalse();
        verify(jira).selfAccountId(JIRA_ACCOUNT);
        verify(suggestionResultRepository).shiftDueAt(SUGGESTION_1, expectedShiftedDue);
    }

    @Test
    void pausesAndEndsTickOnJira401AndShiftsWhenMyselfSucceeds_AC_018_6_row_91() {
        Instant t1 = MON_09;
        Instant t2 = Instant.parse("2026-12-14T04:00:00Z"); // +2 working hours
        Instant originalDue = Instant.parse("2026-12-14T01:30:00Z");
        Instant expectedShiftedDue = DEFAULT_WORKING_HOURS.plus(originalDue, Duration.ofHours(2));

        AtomicReference<CountdownPause> storedPause = new AtomicReference<>();
        given(ports.workingHours()).willReturn(Optional.of(DEFAULT_WORKING_HOURS));
        given(ports.isWorkspaceSuspended()).willReturn(false);
        given(serviceAccount.current()).willReturn(Optional.of(JIRA_ACCOUNT));
        given(pauseRepository.insertSingletonIfMissing()).willAnswer(inv -> {
            storedPause.compareAndSet(null, CountdownPause.unpaused());
            return 1;
        });
        given(pauseRepository.findBySingletonTrue()).willAnswer(inv -> Optional.ofNullable(storedPause.get()));
        given(pauseRepository.findBySingletonTrueForUpdate()).willAnswer(inv -> Optional.ofNullable(storedPause.get()));
        given(pauseRepository.save(any(CountdownPause.class))).willAnswer(inv -> {
            CountdownPause saved = inv.getArgument(0);
            storedPause.set(saved);
            return saved;
        });

        SuggestionResult row1 = countdownRow(
                SUGGESTION_1, "ITSUP-1", IssueOutcome.WAITING_FOR_REPORTER, "REMINDER_DUE", t1, originalDue);
        SuggestionResult row2 = countdownRow(
                SUGGESTION_2, "ITSUP-2", IssueOutcome.WAITING_FOR_REPORTER, "REMINDER_DUE", t1, originalDue);
        given(suggestionResultRepository.findPendingCountdowns(PENDING_PAGE)).willReturn(List.of());
        given(suggestionResultRepository.findDueCountdowns(t1, PageRequest.of(0, 50)))
                .willReturn(List.of(row1, row2));
        given(suggestionResultRepository.claimCountdown(
                        SUGGESTION_1, "REMINDER_DUE", t1, t1.plus(Duration.ofMinutes(12))))
                .willReturn(1);
        given(ports.autoClose(PROJECT_ID)).willReturn(new AutoClose(true, 8, 16));
        doThrow(new JiraRejectedException(401)).when(jira).issueState(JIRA_ACCOUNT, "ITSUP-1");

        CountdownServiceImpl countdown = service();
        countdown.tick(t1);

        // Row 1 released, jira_lost_at recorded, row 2 never claimed.
        verify(suggestionResultRepository).releaseClaim(SUGGESTION_1);
        verify(suggestionResultRepository, never()).recordAttemptAndHoldUntil(eq(SUGGESTION_1), any());
        verify(suggestionResultRepository, never()).claimCountdown(eq(SUGGESTION_2), any(), any(), any());
        assertThat(storedPause.get().getJiraLostAt()).isEqualTo(t1);
        assertThat(storedPause.get().getPausedSince()).isEqualTo(t1);

        // Next tick: /myself answers 2xx -> clears pause and shifts running rows.
        RunningCountdown runningRow = runningRow(SUGGESTION_1, "REMINDER_DUE", t1, originalDue);
        given(jira.selfAccountId(JIRA_ACCOUNT)).willReturn("bot-account-id");
        given(suggestionResultRepository.findRunningCountdowns()).willReturn(List.of(runningRow));
        given(suggestionResultRepository.findDueCountdowns(t2, PageRequest.of(0, 50)))
                .willReturn(List.of());

        countdown.tick(t2);

        assertThat(storedPause.get().isPaused()).isFalse();
        verify(suggestionResultRepository).shiftDueAt(SUGGESTION_1, expectedShiftedDue);
    }

    @Test
    void doesNotShiftWhenWorkerDownAnHourWithNoPauseCause_AC_018_6_row_107() {
        givenActiveWorkspaceWithWorkingHours();
        Instant oneHourLater = MON_09.plus(Duration.ofHours(1));
        SuggestionResult dueRow = countdownRow(
                SUGGESTION_1, "ITSUP-1", IssueOutcome.WAITING_FOR_REPORTER, "REMINDER_DUE", MON_09, MON_09);
        given(suggestionResultRepository.findPendingCountdowns(PENDING_PAGE)).willReturn(List.of());
        given(suggestionResultRepository.findDueCountdowns(oneHourLater, PageRequest.of(0, 50)))
                .willReturn(List.of(dueRow));
        given(suggestionResultRepository.claimCountdown(
                        SUGGESTION_1, "REMINDER_DUE", oneHourLater, oneHourLater.plus(Duration.ofMinutes(12))))
                .willReturn(1);
        given(ports.autoClose(PROJECT_ID)).willReturn(new AutoClose(true, 8, 16));
        given(jira.issueState(JIRA_ACCOUNT, "ITSUP-1")).willReturn(OPEN_ISSUE);
        given(stopCheck.check(dueRow, OPEN_ISSUE, JIRA_ACCOUNT, oneHourLater)).willReturn(false);

        service().tick(oneHourLater);

        verify(suggestionResultRepository, never()).shiftDueAt(any(), any());
        verify(suggestionResultRepository, never()).shiftPendingFrom(any(), any());
        verify(pauseRepository, never()).save(any());
        verify(reminderStep)
                .run(dueRow, OPEN_ISSUE, JIRA_ACCOUNT, new AutoClose(true, 8, 16), DEFAULT_WORKING_HOURS, oneHourLater);
    }

    @Test
    void skipsDueRowWhenAnotherTickAlreadyClaimedIt_row_86() {
        givenActiveWorkspaceWithWorkingHours();
        SuggestionResult dueRow = countdownRow(
                SUGGESTION_1, "ITSUP-1", IssueOutcome.WAITING_FOR_REPORTER, "REMINDER_DUE", MON_09, MON_09);
        given(suggestionResultRepository.findPendingCountdowns(PENDING_PAGE)).willReturn(List.of());
        given(suggestionResultRepository.findDueCountdowns(MON_09, PageRequest.of(0, 50)))
                .willReturn(List.of(dueRow));
        given(ports.autoClose(PROJECT_ID)).willReturn(new AutoClose(true, 8, 16));
        given(suggestionResultRepository.claimCountdown(
                        SUGGESTION_1, "REMINDER_DUE", MON_09, MON_09.plus(Duration.ofMinutes(12))))
                .willReturn(0);

        service().tick(MON_09);

        verifyNoInteractions(jira, stopCheck, reminderStep, closeStep);
    }

    @Test
    void handlesAtMost50DueRowsPerTickLeavingRestForNextTick_row_86() {
        givenActiveWorkspaceWithWorkingHours();
        List<SuggestionResult> batch = new ArrayList<>();
        for (int i = 0; i < 50; i++) {
            UUID id = new UUID(0L, i + 1L);
            String key = "ITSUP-" + (i + 1);
            batch.add(countdownRow(id, key, IssueOutcome.WAITING_FOR_REPORTER, "REMINDER_DUE", MON_09, MON_09));
        }
        given(suggestionResultRepository.findPendingCountdowns(PENDING_PAGE)).willReturn(List.of());
        given(suggestionResultRepository.findDueCountdowns(MON_09, PageRequest.of(0, 50)))
                .willReturn(batch);
        given(suggestionResultRepository.claimCountdown(
                        any(), eq("REMINDER_DUE"), eq(MON_09), eq(MON_09.plus(Duration.ofMinutes(12)))))
                .willReturn(1);
        given(ports.autoClose(PROJECT_ID)).willReturn(new AutoClose(true, 8, 16));
        given(jira.issueState(eq(JIRA_ACCOUNT), any())).willReturn(OPEN_ISSUE);
        given(stopCheck.check(any(), eq(OPEN_ISSUE), eq(JIRA_ACCOUNT), eq(MON_09)))
                .willReturn(false);

        service().tick(MON_09);

        verify(suggestionResultRepository).findDueCountdowns(MON_09, PageRequest.of(0, 50));
        verify(suggestionResultRepository, never()).findDueCountdownsAfter(any(), any(), any(), any());
        verify(suggestionResultRepository, times(50))
                .claimCountdown(any(), eq("REMINDER_DUE"), eq(MON_09), eq(MON_09.plus(Duration.ofMinutes(12))));
        verify(reminderStep, times(50))
                .run(
                        any(),
                        eq(OPEN_ISSUE),
                        eq(JIRA_ACCOUNT),
                        eq(new AutoClose(true, 8, 16)),
                        eq(DEFAULT_WORKING_HOURS),
                        eq(MON_09));
    }

    @Test
    void stopsTakingDueRowsWhenTenMinuteBudgetIsReached_row_86() {
        givenActiveWorkspaceWithWorkingHours();
        List<SuggestionResult> rows = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            UUID id = new UUID(0L, i + 1L);
            rows.add(countdownRow(
                    id, "ITSUP-" + (i + 1), IssueOutcome.WAITING_FOR_REPORTER, "CLOSE_DUE", MON_09, MON_09));
        }
        given(suggestionResultRepository.findPendingCountdowns(PENDING_PAGE)).willReturn(List.of());
        given(suggestionResultRepository.findDueCountdowns(MON_09, PageRequest.of(0, 50)))
                .willReturn(rows);
        given(suggestionResultRepository.claimCountdown(
                        any(), eq("CLOSE_DUE"), eq(MON_09), eq(MON_09.plus(Duration.ofMinutes(12)))))
                .willReturn(1);
        given(ports.autoClose(PROJECT_ID)).willReturn(new AutoClose(true, 8, 16));
        given(jira.issueState(eq(JIRA_ACCOUNT), any())).willReturn(OPEN_ISSUE);
        given(stopCheck.check(any(), eq(OPEN_ISSUE), eq(JIRA_ACCOUNT), eq(MON_09)))
                .willReturn(false);

        // Each close step advances the synthetic clock by 4 minutes: 3 steps take 12 min, so rows 4 and 5 are skipped.
        AtomicReference<Instant> currentClock = new AtomicReference<>(MON_09);
        Clock advancingClock = new MutableClock(currentClock);
        doAnswer(inv -> {
                    currentClock.updateAndGet(t -> t.plus(Duration.ofMinutes(4)));
                    return null;
                })
                .when(closeStep)
                .run(any(), any(), any(), any());

        service(advancingClock).tick(MON_09);

        verify(suggestionResultRepository, times(3))
                .claimCountdown(any(), eq("CLOSE_DUE"), eq(MON_09), eq(MON_09.plus(Duration.ofMinutes(12))));
        verify(closeStep, times(3)).run(any(), eq(OPEN_ISSUE), eq(JIRA_ACCOUNT), eq(MON_09));
    }

    @Test
    void takesNoStepForRowsAnsweredStaleAutoCloseOffOrStoppedByTheStopCheck_AC_018_3_AC_018_4_AC_018_5_row_86() {
        UUID offProject = UUID.fromString("9a9a9a9a-0000-4000-8000-000000000009");
        SuggestionResult answered = countdownRow(
                new UUID(0L, 1), "ITSUP-1", IssueOutcome.SOLVED_AUTOMATICALLY, "REMINDER_DUE", MON_09, MON_09);
        SuggestionResult stale = dueRow(2, "REMINDER_DUE");
        SuggestionResult autoCloseOff = countdownRow(
                new UUID(0L, 3),
                offProject,
                "ITSUP-3",
                IssueOutcome.WAITING_FOR_REPORTER,
                "REMINDER_DUE",
                MON_09,
                MON_09);
        SuggestionResult stoppedByCheck = dueRow(4, "REMINDER_DUE");
        givenDueRows(List.of(answered, stale, autoCloseOff, stoppedByCheck));
        PendingCountdown answeredPending =
                pendingRow(SUGGESTION_1, "ITSUP-9", IssueOutcome.SOLVED_AUTOMATICALLY, MON_09);
        given(suggestionResultRepository.findPendingCountdowns(PENDING_PAGE)).willReturn(List.of(answeredPending));
        given(ports.autoClose(offProject)).willReturn(new AutoClose(false, 8, 16));
        // Another tick answered or shifted the row between the select and the claim.
        given(suggestionResultRepository.claimCountdown(eq(stale.getId()), any(), any(), any()))
                .willReturn(0);
        given(stopCheck.check(eq(stoppedByCheck), any(), any(), any())).willReturn(true);

        service().tick(MON_09);

        verify(suggestionResultRepository).stopRunningCountdown(answered.getId());
        verify(suggestionResultRepository).stopRunningCountdown(SUGGESTION_1);
        verify(suggestionResultRepository, never()).startCountdown(any(), any());
        verify(suggestionResultRepository, never()).claimCountdown(eq(answered.getId()), any(), any(), any());
        verify(suggestionResultRepository, never()).claimCountdown(eq(autoCloseOff.getId()), any(), any(), any());
        verify(suggestionResultRepository, never()).releaseClaim(any());
        verify(jira, never()).issueState(JIRA_ACCOUNT, "ITSUP-1");
        verify(jira, never()).issueState(JIRA_ACCOUNT, "ITSUP-2");
        verify(jira, never()).issueState(JIRA_ACCOUNT, "ITSUP-3");
        InOrder order = inOrder(jira, stopCheck);
        order.verify(jira).issueState(JIRA_ACCOUNT, "ITSUP-4");
        order.verify(stopCheck).check(eq(stoppedByCheck), any(), any(), any());
        verifyNoInteractions(reminderStep, closeStep);
    }

    @Test
    void reachesOtherProjectsPastFiftyAutoCloseOffRows_BUG_457() {
        givenActiveWorkspaceWithWorkingHours();
        UUID enabledProject = UUID.fromString("6c1f8b2d-4a3e-4f9c-8d22-3b8e5a7f9c02");
        Instant earlierDue = MON_09.minusSeconds(60);
        List<SuggestionResult> firstPage = new ArrayList<>();
        for (int i = 0; i < CountdownServiceImpl.MAX_DUE_ROWS_PER_TICK; i++) {
            UUID id = new UUID(0L, i + 1L);
            firstPage.add(countdownRow(
                    id,
                    PROJECT_ID,
                    "OFF-" + (i + 1),
                    IssueOutcome.WAITING_FOR_REPORTER,
                    "REMINDER_DUE",
                    earlierDue,
                    earlierDue));
        }
        SuggestionResult lastOfFirstPage = firstPage.get(firstPage.size() - 1);
        SuggestionResult enabledRow = countdownRow(
                SUGGESTION_2,
                enabledProject,
                "ON-1",
                IssueOutcome.WAITING_FOR_REPORTER,
                "REMINDER_DUE",
                earlierDue,
                MON_09);
        AutoClose autoCloseOn = new AutoClose(true, 8, 16);

        given(suggestionResultRepository.findPendingCountdowns(PENDING_PAGE)).willReturn(List.of());
        given(suggestionResultRepository.findDueCountdowns(MON_09, PageRequest.of(0, 50)))
                .willReturn(firstPage);
        given(suggestionResultRepository.findDueCountdownsAfter(
                        MON_09, lastOfFirstPage.getCountdownDueAt(), lastOfFirstPage.getId(), PageRequest.of(0, 50)))
                .willReturn(List.of(enabledRow));
        given(ports.autoClose(PROJECT_ID)).willReturn(new AutoClose(false, 8, 16));
        given(ports.autoClose(enabledProject)).willReturn(autoCloseOn);
        given(suggestionResultRepository.claimCountdown(
                        SUGGESTION_2, "REMINDER_DUE", MON_09, MON_09.plus(Duration.ofMinutes(12))))
                .willReturn(1);
        given(jira.issueState(JIRA_ACCOUNT, "ON-1")).willReturn(OPEN_ISSUE);
        given(stopCheck.check(enabledRow, OPEN_ISSUE, JIRA_ACCOUNT, MON_09)).willReturn(false);

        service().tick(MON_09);

        verify(suggestionResultRepository)
                .findDueCountdownsAfter(
                        MON_09, lastOfFirstPage.getCountdownDueAt(), lastOfFirstPage.getId(), PageRequest.of(0, 50));
        verify(suggestionResultRepository, times(1)).claimCountdown(any(), any(), any(), any());
        verify(suggestionResultRepository)
                .claimCountdown(SUGGESTION_2, "REMINDER_DUE", MON_09, MON_09.plus(Duration.ofMinutes(12)));
        verify(suggestionResultRepository, never()).releaseClaim(any());
        verify(reminderStep).run(enabledRow, OPEN_ISSUE, JIRA_ACCOUNT, autoCloseOn, DEFAULT_WORKING_HOURS, MON_09);
        verify(ports, times(1)).autoClose(PROJECT_ID);
    }

    static Stream<Arguments> failingDueRows() {
        return Stream.of(
                // state, failing call (true = reading the issue, false = the step), failure
                Arguments.of("CLOSE_DUE", false, new JiraUnavailableException(503)),
                Arguments.of("CLOSE_DUE", true, new JiraUnavailableException(503)),
                Arguments.of("REMINDER_DUE", true, new JiraRejectedException(403)),
                Arguments.of("CLOSE_DUE", false, new IllegalStateException("Sensitive summary for user@acme.test")));
    }

    @ParameterizedTest
    @MethodSource("failingDueRows")
    void countsAnAttemptHoldsTheRowBackAndGoesOnWhenItsStepFails_AC_018_8_AC_021_7_BUG_457(
            String state, boolean failsReadingTheIssue, RuntimeException failure, CapturedOutput output) {
        SuggestionResult row1 = dueRow(1, state);
        SuggestionResult row2 = dueRow(2, state);
        givenDueRows(List.of(row1, row2));
        if (failsReadingTheIssue) {
            doThrow(failure).when(jira).issueState(JIRA_ACCOUNT, "ITSUP-1");
        } else if ("CLOSE_DUE".equals(state)) {
            doThrow(failure).when(closeStep).run(eq(row1), any(), any(), any());
        } else {
            doThrow(failure).when(reminderStep).run(eq(row1), any(), any(), any(), any(), any());
        }

        service().tick(MON_09);

        verify(suggestionResultRepository)
                .recordAttemptAndHoldUntil(eq(row1.getId()), eq(MON_09.plus(Duration.ofMinutes(15))));
        verify(suggestionResultRepository, never()).releaseClaim(any());
        verify(pauseRepository, never()).save(any());
        if ("CLOSE_DUE".equals(state)) {
            verify(closeStep).run(row2, OPEN_ISSUE, JIRA_ACCOUNT, MON_09);
        } else {
            verify(reminderStep)
                    .run(row2, OPEN_ISSUE, JIRA_ACCOUNT, new AutoClose(true, 8, 16), DEFAULT_WORKING_HOURS, MON_09);
        }
        assertThat(output)
                .contains("ITSUP-1")
                .doesNotContain("Sensitive summary")
                .doesNotContain("user@acme.test")
                .doesNotContain("secret-token");
    }

    @Test
    void holdsAFailingRowBackLongerEachAttempt_BUG_457() {
        givenActiveWorkspaceWithWorkingHours();
        SuggestionResult row1 = countdownRow(
                SUGGESTION_1, "ITSUP-1", IssueOutcome.WAITING_FOR_REPORTER, "REMINDER_DUE", MON_09, MON_09);
        SuggestionResult row2 = countdownRow(
                SUGGESTION_2, "ITSUP-2", IssueOutcome.WAITING_FOR_REPORTER, "REMINDER_DUE", MON_09, MON_09);
        given(row1.getCountdownAttempts()).willReturn(2);
        given(row2.getCountdownAttempts()).willReturn(20);
        given(suggestionResultRepository.findPendingCountdowns(PENDING_PAGE)).willReturn(List.of());
        given(suggestionResultRepository.findDueCountdowns(MON_09, PageRequest.of(0, 50)))
                .willReturn(List.of(row1, row2));
        given(ports.autoClose(PROJECT_ID)).willReturn(new AutoClose(true, 8, 16));
        given(suggestionResultRepository.claimCountdown(
                        any(), eq("REMINDER_DUE"), eq(MON_09), eq(MON_09.plus(Duration.ofMinutes(12)))))
                .willReturn(1);
        given(jira.issueState(eq(JIRA_ACCOUNT), any())).willReturn(OPEN_ISSUE);
        given(stopCheck.check(any(), eq(OPEN_ISSUE), eq(JIRA_ACCOUNT), eq(MON_09)))
                .willReturn(false);
        doThrow(new JiraUnavailableException(503))
                .when(reminderStep)
                .run(
                        any(),
                        eq(OPEN_ISSUE),
                        eq(JIRA_ACCOUNT),
                        eq(new AutoClose(true, 8, 16)),
                        eq(DEFAULT_WORKING_HOURS),
                        eq(MON_09));

        service().tick(MON_09);

        verify(suggestionResultRepository)
                .recordAttemptAndHoldUntil(eq(SUGGESTION_1), eq(MON_09.plus(Duration.ofMinutes(45))));
        verify(suggestionResultRepository)
                .recordAttemptAndHoldUntil(eq(SUGGESTION_2), eq(MON_09.plus(Duration.ofHours(4))));
    }

    @Test
    void cachesAFailedAutoCloseReadForTheRestOfTheTick_AC_018_3(CapturedOutput output) {
        givenActiveWorkspaceWithWorkingHours();
        UUID enabledProject = UUID.fromString("6c1f8b2d-4a3e-4f9c-8d22-3b8e5a7f9c02");
        SuggestionResult failing1 = countdownRow(
                SUGGESTION_1, PROJECT_ID, "BAD-1", IssueOutcome.WAITING_FOR_REPORTER, "REMINDER_DUE", MON_09, MON_09);
        SuggestionResult failing2 = countdownRow(
                new UUID(0L, 2L),
                PROJECT_ID,
                "BAD-2",
                IssueOutcome.WAITING_FOR_REPORTER,
                "REMINDER_DUE",
                MON_09,
                MON_09);
        SuggestionResult enabledRow = countdownRow(
                SUGGESTION_2,
                enabledProject,
                "ON-1",
                IssueOutcome.WAITING_FOR_REPORTER,
                "REMINDER_DUE",
                MON_09,
                MON_09);
        AutoClose autoCloseOn = new AutoClose(true, 8, 16);

        given(suggestionResultRepository.findPendingCountdowns(PENDING_PAGE)).willReturn(List.of());
        given(suggestionResultRepository.findDueCountdowns(MON_09, PageRequest.of(0, 50)))
                .willReturn(List.of(failing1, failing2, enabledRow));
        given(ports.autoClose(PROJECT_ID)).willThrow(new IllegalStateException("Project settings unavailable"));
        given(ports.autoClose(enabledProject)).willReturn(autoCloseOn);
        given(suggestionResultRepository.claimCountdown(
                        SUGGESTION_2, "REMINDER_DUE", MON_09, MON_09.plus(Duration.ofMinutes(12))))
                .willReturn(1);
        given(jira.issueState(JIRA_ACCOUNT, "ON-1")).willReturn(OPEN_ISSUE);
        given(stopCheck.check(enabledRow, OPEN_ISSUE, JIRA_ACCOUNT, MON_09)).willReturn(false);

        service().tick(MON_09);

        verify(ports, times(1)).autoClose(PROJECT_ID);
        verify(suggestionResultRepository, never()).claimCountdown(eq(SUGGESTION_1), any(), any(), any());
        verify(reminderStep).run(enabledRow, OPEN_ISSUE, JIRA_ACCOUNT, autoCloseOn, DEFAULT_WORKING_HOURS, MON_09);
        assertThat(output).contains("BAD-1").doesNotContain("BAD-2");
    }

    @Test
    void releasesWithoutCountingAttemptWhenStopCheckJiraUnavailable_AC_018_4_AC_018_8() {
        givenActiveWorkspaceWithWorkingHours();
        SuggestionResult row1 =
                countdownRow(SUGGESTION_1, "ITSUP-1", IssueOutcome.WAITING_FOR_REPORTER, "CLOSE_DUE", MON_09, MON_09);
        SuggestionResult row2 =
                countdownRow(SUGGESTION_2, "ITSUP-2", IssueOutcome.WAITING_FOR_REPORTER, "CLOSE_DUE", MON_09, MON_09);
        given(suggestionResultRepository.findPendingCountdowns(PENDING_PAGE)).willReturn(List.of());
        given(suggestionResultRepository.findDueCountdowns(MON_09, PageRequest.of(0, 50)))
                .willReturn(List.of(row1, row2));
        given(suggestionResultRepository.claimCountdown(
                        any(), eq("CLOSE_DUE"), eq(MON_09), eq(MON_09.plus(Duration.ofMinutes(12)))))
                .willReturn(1);
        given(ports.autoClose(PROJECT_ID)).willReturn(new AutoClose(true, 8, 16));
        given(jira.issueState(JIRA_ACCOUNT, "ITSUP-1")).willReturn(OPEN_ISSUE);
        given(jira.issueState(JIRA_ACCOUNT, "ITSUP-2")).willReturn(OPEN_ISSUE);
        doThrow(new JiraUnavailableException(503)).when(stopCheck).check(row1, OPEN_ISSUE, JIRA_ACCOUNT, MON_09);
        given(stopCheck.check(row2, OPEN_ISSUE, JIRA_ACCOUNT, MON_09)).willReturn(false);

        service().tick(MON_09);

        verify(suggestionResultRepository).releaseClaim(SUGGESTION_1);
        verify(suggestionResultRepository, never()).recordAttemptAndHoldUntil(eq(SUGGESTION_1), any());
        verify(closeStep, never()).run(row1, OPEN_ISSUE, JIRA_ACCOUNT, MON_09);
        verify(closeStep).run(row2, OPEN_ISSUE, JIRA_ACCOUNT, MON_09);
        verify(pauseRepository, never()).save(any());
    }

    @Test
    void rejectsNullTickTimeWithoutTouchingDependencies_AC_018_1() {
        assertThatThrownBy(() -> service().tick(null)).isInstanceOf(IllegalArgumentException.class);

        verifyNoInteractions(
                suggestionResultRepository,
                pauseRepository,
                serviceAccount,
                jira,
                ports,
                stopCheck,
                reminderStep,
                closeStep);
        // The public constructor (the one Spring uses) builds the same service on the system clock.
        CountdownServiceImpl wired = new CountdownServiceImpl(
                suggestionResultRepository,
                pauseRepository,
                serviceAccount,
                jira,
                ports,
                stopCheck,
                reminderStep,
                closeStep,
                new CountdownTransactions());
        assertThatThrownBy(() -> wired.tick(null)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void isNotTransactionalSoJiraCallsRunOutsideDatabaseTransactions_AC_018_1() throws Exception {
        Method tick = CountdownServiceImpl.class.getMethod("tick", Instant.class);

        assertThat(CountdownServiceImpl.class.isAnnotationPresent(Transactional.class))
                .isFalse();
        assertThat(tick.isAnnotationPresent(Transactional.class)).isFalse();
    }

    static Stream<Arguments> pauseCauseRecordings() {
        return Stream.of(
                // suspended workspace: locked row missing, already suspended, fresh
                Arguments.of(true, Optional.empty(), false),
                Arguments.of(true, Optional.of(new CountdownPause(MON_09, null, MON_09)), false),
                Arguments.of(true, Optional.of(CountdownPause.unpaused()), true),
                // Jira account missing: locked row missing, already lost, fresh, lost while suspended
                Arguments.of(false, Optional.empty(), false),
                Arguments.of(false, Optional.of(new CountdownPause(null, MON_09, MON_09)), false),
                Arguments.of(false, Optional.of(CountdownPause.unpaused()), true),
                Arguments.of(false, Optional.of(new CountdownPause(MON_09, MON_09, MON_09)), true));
    }

    @ParameterizedTest
    @MethodSource("pauseCauseRecordings")
    void recordsAPauseCauseOnlyWhenTheLockedRowChanges_AC_018_6(
            boolean suspended, Optional<CountdownPause> locked, boolean saved) {
        given(ports.workingHours()).willReturn(Optional.of(DEFAULT_WORKING_HOURS));
        given(ports.isWorkspaceSuspended()).willReturn(suspended);
        lenient().when(serviceAccount.current()).thenReturn(Optional.empty());
        given(pauseRepository.findBySingletonTrueForUpdate()).willReturn(locked);

        service().tick(MON_09);

        verify(pauseRepository, saved ? times(1) : never()).save(any());
        verifyNoInteractions(jira, suggestionResultRepository, stopCheck, reminderStep, closeStep);
    }

    static Stream<Arguments> unreachableJiraWhileSuspended() {
        return Stream.of(
                Arguments.of(
                        new JiraRejectedException(401), Optional.of(new CountdownPause(MON_09, MON_09, MON_09)), 1),
                Arguments.of(
                        new JiraUnavailableException(0), Optional.of(new CountdownPause(MON_09, MON_09, MON_09)), 1),
                Arguments.of(new JiraUnavailableException(503), Optional.<CountdownPause>empty(), 0),
                Arguments.of(new JiraRejectedException(403), Optional.of(new CountdownPause(null, MON_09, MON_09)), 0));
    }

    @ParameterizedTest
    @MethodSource("unreachableJiraWhileSuspended")
    void staysPausedAndClearsTheSuspensionCauseWhileJiraStaysUnreachable_AC_018_6(
            RuntimeException probeFailure, Optional<CountdownPause> locked, int saves) {
        given(ports.workingHours()).willReturn(Optional.of(DEFAULT_WORKING_HOURS));
        given(ports.isWorkspaceSuspended()).willReturn(false);
        given(serviceAccount.current()).willReturn(Optional.of(JIRA_ACCOUNT));
        given(pauseRepository.findBySingletonTrue())
                .willReturn(Optional.of(new CountdownPause(MON_09, MON_09, MON_09)));
        given(pauseRepository.findBySingletonTrueForUpdate()).willReturn(locked);
        doThrow(probeFailure).when(jira).selfAccountId(JIRA_ACCOUNT);

        service().tick(MON_09);

        verify(pauseRepository, times(saves)).save(any());
        locked.filter(pause -> saves > 0).ifPresent(pause -> {
            assertThat(pause.isSuspended()).isFalse();
            assertThat(pause.isJiraLost()).isTrue();
        });
        verify(suggestionResultRepository, never()).findPendingCountdowns(any());
    }

    static Stream<Arguments> resumesWithNothingToShift() {
        Instant saturday = Instant.parse("2026-12-12T03:00:00Z");
        Instant sunday = Instant.parse("2026-12-13T03:00:00Z");
        return Stream.of(
                Arguments.of(Optional.empty(), MON_09, MON_09, false),
                Arguments.of(Optional.of(new CountdownPause(MON_09, null, MON_09)), MON_09, MON_09, false),
                Arguments.of(Optional.of(new CountdownPause(saturday, null, saturday)), saturday, sunday, false),
                Arguments.of(
                        Optional.of(new CountdownPause(MON_09, null, MON_09)), MON_09, MON_09.plusSeconds(3600), true));
    }

    @ParameterizedTest
    @MethodSource("resumesWithNothingToShift")
    void resumesWithoutShiftingWhenNoWorkingTimeWasPaused_AC_018_6(
            Optional<CountdownPause> locked, Instant pausedSince, Instant tickAt, boolean unknownWorkingTime) {
        WorkingHours hours = DEFAULT_WORKING_HOURS;
        if (unknownWorkingTime) {
            hours = mock(WorkingHours.class);
            given(hours.between(any(), any())).willReturn(null);
        }
        given(ports.workingHours()).willReturn(Optional.of(hours));
        given(ports.isWorkspaceSuspended()).willReturn(false);
        given(serviceAccount.current()).willReturn(Optional.of(JIRA_ACCOUNT));
        given(pauseRepository.findBySingletonTrue())
                .willReturn(Optional.of(new CountdownPause(pausedSince, null, pausedSince)));
        given(pauseRepository.findBySingletonTrueForUpdate()).willReturn(locked);

        service().tick(tickAt);

        verify(suggestionResultRepository, never()).findRunningCountdowns();
        verify(suggestionResultRepository, never()).shiftDueAt(any(), any());
        verify(suggestionResultRepository, never()).shiftPendingFrom(any(), any());
        verify(pauseRepository, locked.isPresent() ? times(1) : never()).save(any());
    }

    @Test
    void shiftsNoRunningRowThatHasNoTimeToShift_AC_018_6() {
        Instant wednesday09 = Instant.parse("2026-12-16T02:00:00Z");
        CountdownPause pause = new CountdownPause(MON_09, null, MON_09);
        given(ports.workingHours()).willReturn(Optional.of(DEFAULT_WORKING_HOURS));
        given(ports.isWorkspaceSuspended()).willReturn(false);
        given(serviceAccount.current()).willReturn(Optional.of(JIRA_ACCOUNT));
        given(pauseRepository.findBySingletonTrue()).willReturn(Optional.of(pause));
        given(pauseRepository.findBySingletonTrueForUpdate()).willReturn(Optional.of(pause));
        given(suggestionResultRepository.findRunningCountdowns())
                .willReturn(List.of(
                        runningRow(SUGGESTION_1, "PENDING", null, null),
                        runningRow(SUGGESTION_2, "REMINDER_DUE", MON_09, null)));

        service().tick(wednesday09);

        verify(suggestionResultRepository, never()).shiftDueAt(any(), any());
        verify(suggestionResultRepository, never()).shiftPendingFrom(any(), any());
    }

    @Test
    void startsAPendingRowFromNowWhenItHasNoCommentTimeAndSkipsOneItCannotStart_AC_018_3() {
        givenActiveWorkspaceWithWorkingHours();
        given(pauseRepository.findBySingletonTrue()).willReturn(Optional.of(CountdownPause.unpaused()));
        PendingCountdown failing = pendingRow(SUGGESTION_1, "ITSUP-1", IssueOutcome.WAITING_FOR_REPORTER, null);
        PendingCountdown fromNow = pendingRow(SUGGESTION_2, "ITSUP-2", IssueOutcome.WAITING_FOR_REPORTER, null);
        given(suggestionResultRepository.findPendingCountdowns(PENDING_PAGE)).willReturn(List.of(failing, fromNow));
        given(ports.autoClose(PROJECT_ID)).willReturn(new AutoClose(true, 8, 16));
        Instant expectedDue = DEFAULT_WORKING_HOURS.plus(MON_09, Duration.ofHours(8));
        doThrow(new IllegalStateException("db down for user@acme.test"))
                .when(suggestionResultRepository)
                .startCountdown(SUGGESTION_1, expectedDue);

        service().tick(MON_09);

        verify(suggestionResultRepository).startCountdown(SUGGESTION_2, expectedDue);
        verify(pauseRepository, never()).findBySingletonTrueForUpdate();
    }

    @Test
    void keepsGoingWhenStoppingRecordingOrReleasingAFailingDueRowFails(CapturedOutput output) {
        UUID id1 = new UUID(0L, 1);
        UUID id2 = new UUID(0L, 2);
        UUID id3 = new UUID(0L, 3);
        SuggestionResult answered =
                countdownRow(id1, "ITSUP-1", IssueOutcome.SOLVED_AUTOMATICALLY, "REMINDER_DUE", MON_09, MON_09);
        SuggestionResult stopCheckDown = dueRow(2, "CLOSE_DUE");
        SuggestionResult stepDown = dueRow(3, "CLOSE_DUE");
        SuggestionResult neitherStep = dueRow(4, "PENDING");
        givenDueRows(List.of(answered, stopCheckDown, stepDown, neitherStep));
        doThrow(new IllegalStateException("db"))
                .when(suggestionResultRepository)
                .stopRunningCountdown(id1);
        doThrow(new JiraUnavailableException(0)).when(stopCheck).check(eq(stopCheckDown), any(), any(), any());
        doThrow(new IllegalStateException("db"))
                .when(suggestionResultRepository)
                .releaseClaim(id2);
        doThrow(new JiraUnavailableException(0)).when(closeStep).run(eq(stepDown), any(), any(), any());
        doThrow(new IllegalStateException("db"))
                .when(suggestionResultRepository)
                .recordAttemptAndHoldUntil(eq(id3), any());

        service().tick(MON_09);

        verify(closeStep).run(eq(stepDown), any(), any(), any());
        verifyNoInteractions(reminderStep);
        verify(suggestionResultRepository).claimCountdown(eq(new UUID(0L, 4)), eq("PENDING"), any(), any());
        assertThat(output)
                .contains("ITSUP-1", "ITSUP-2", "ITSUP-3", "IllegalStateException", "none")
                .doesNotContain("secret-token");
    }

    static Stream<Arguments> pauseRowsAtJira401() {
        return Stream.of(
                Arguments.of(false, Optional.of(CountdownPause.unpaused()), true),
                Arguments.of(true, Optional.of(CountdownPause.unpaused()), true),
                Arguments.of(false, Optional.<CountdownPause>empty(), false),
                Arguments.of(false, Optional.of(new CountdownPause(null, MON_09, MON_09)), false));
    }

    @ParameterizedTest
    @MethodSource("pauseRowsAtJira401")
    void pausesBeforeReleasingTheClaimAndEndsTheTickOnJira401_AC_018_6_BUG_457(
            boolean atStopCheck, Optional<CountdownPause> locked, boolean saved) {
        SuggestionResult row = dueRow(1, "REMINDER_DUE");
        SuggestionResult next = dueRow(2, "REMINDER_DUE");
        givenDueRows(List.of(row, next));
        if (atStopCheck) {
            doThrow(new JiraRejectedException(401)).when(stopCheck).check(eq(row), any(), any(), any());
        } else {
            doThrow(new JiraRejectedException(401)).when(jira).issueState(JIRA_ACCOUNT, "ITSUP-1");
        }
        given(pauseRepository.findBySingletonTrueForUpdate()).willReturn(locked);

        service().tick(MON_09);

        InOrder order = inOrder(pauseRepository, suggestionResultRepository);
        order.verify(pauseRepository).insertSingletonIfMissing();
        order.verify(pauseRepository).findBySingletonTrueForUpdate();
        if (saved) {
            order.verify(pauseRepository).save(locked.get());
            assertThat(locked.get().getJiraLostAt()).isEqualTo(MON_09);
            assertThat(locked.get().getPausedSince()).isEqualTo(MON_09);
        } else {
            verify(pauseRepository, never()).save(any());
        }
        order.verify(suggestionResultRepository).releaseClaim(row.getId());
        verify(suggestionResultRepository, never()).recordAttemptAndHoldUntil(eq(row.getId()), any());
        verify(suggestionResultRepository, never()).claimCountdown(eq(next.getId()), any(), any(), any());
        verifyNoInteractions(reminderStep, closeStep);
    }

    @Test
    void stopsAtFiftyHandledRowsEvenWhenTheyComeFromTwoPages_row_86() {
        List<SuggestionResult> first = new ArrayList<>();
        List<SuggestionResult> second = new ArrayList<>();
        for (int i = 1; i <= 50; i++) {
            first.add(dueRow(i, "CLOSE_DUE"));
            second.add(dueRow(100 + i, "CLOSE_DUE"));
        }
        givenDueRows(first);
        // The first ten rows of page one were claimed by another tick: 40 are handled, so the second page is read.
        for (int i = 1; i <= 10; i++) {
            given(suggestionResultRepository.claimCountdown(eq(first.get(i - 1).getId()), any(), any(), any()))
                    .willReturn(0);
        }
        given(suggestionResultRepository.findDueCountdownsAfter(any(), any(), any(), any()))
                .willReturn(second);

        service().tick(MON_09);

        verify(closeStep, times(50)).run(any(), any(), any(), any());
        verify(suggestionResultRepository, never())
                .claimCountdown(eq(second.get(10).getId()), any(), any(), any());
    }

    @Test
    void stopsReadingMorePagesWhenTheBudgetIsSpentOnTheLastRowOfAPage_row_86() {
        List<SuggestionResult> page = new ArrayList<>();
        for (int i = 1; i <= 50; i++) {
            page.add(dueRow(i, "CLOSE_DUE"));
        }
        givenDueRows(page);
        given(suggestionResultRepository.claimCountdown(eq(page.get(0).getId()), any(), any(), any()))
                .willReturn(0);
        AtomicReference<Instant> currentClock = new AtomicReference<>(MON_09);
        doAnswer(inv -> {
                    currentClock.set(MON_09.plus(Duration.ofMinutes(11)));
                    return null;
                })
                .when(closeStep)
                .run(eq(page.get(49)), any(), any(), any());

        service(new MutableClock(currentClock)).tick(MON_09);

        verify(suggestionResultRepository, never()).findDueCountdownsAfter(any(), any(), any(), any());
        verify(closeStep, times(49)).run(any(), any(), any(), any());
    }

    private void givenDueRows(List<SuggestionResult> rows) {
        givenActiveWorkspaceWithWorkingHours();
        given(suggestionResultRepository.findDueCountdowns(MON_09, PageRequest.of(0, 50)))
                .willReturn(rows);
        lenient().when(ports.autoClose(PROJECT_ID)).thenReturn(new AutoClose(true, 8, 16));
        lenient()
                .when(suggestionResultRepository.claimCountdown(any(), any(), any(), any()))
                .thenReturn(1);
        lenient().when(jira.issueState(eq(JIRA_ACCOUNT), any())).thenReturn(OPEN_ISSUE);
        lenient().when(stopCheck.check(any(), any(), any(), any())).thenReturn(false);
    }

    private SuggestionResult dueRow(int number, String state) {
        return countdownRow(
                new UUID(0L, number), "ITSUP-" + number, IssueOutcome.WAITING_FOR_REPORTER, state, MON_09, MON_09);
    }

    private void givenActiveWorkspaceWithWorkingHours() {
        given(ports.workingHours()).willReturn(Optional.of(DEFAULT_WORKING_HOURS));
        given(ports.isWorkspaceSuspended()).willReturn(false);
        given(serviceAccount.current()).willReturn(Optional.of(JIRA_ACCOUNT));
        given(pauseRepository.findBySingletonTrue()).willReturn(Optional.empty());
    }

    private PendingCountdown pendingRow(UUID id, String issueKey, IssueOutcome outcome, Instant from) {
        return new TestPendingCountdown(id, PROJECT_ID, issueKey, outcome, from);
    }

    private RunningCountdown runningRow(UUID id, String state, Instant from, Instant dueAt) {
        return new TestRunningCountdown(id, state, from, dueAt);
    }

    private SuggestionResult countdownRow(
            UUID id, String issueKey, IssueOutcome outcome, String state, Instant from, Instant dueAt) {
        return countdownRow(id, PROJECT_ID, issueKey, outcome, state, from, dueAt);
    }

    private SuggestionResult countdownRow(
            UUID id, UUID projectId, String issueKey, IssueOutcome outcome, String state, Instant from, Instant dueAt) {
        SuggestionResult row = mock(SuggestionResult.class);
        lenient().when(row.getId()).thenReturn(id);
        lenient().when(row.getProjectId()).thenReturn(projectId);
        lenient().when(row.getJiraIssueKey()).thenReturn(issueKey);
        lenient().when(row.getOutcome()).thenReturn(outcome);
        lenient().when(row.getCountdownState()).thenReturn(state);
        lenient().when(row.getCountdownFrom()).thenReturn(from);
        lenient().when(row.getCountdownDueAt()).thenReturn(dueAt);
        return row;
    }

    private record TestPendingCountdown(
            UUID getId, UUID getProjectId, String getJiraIssueKey, IssueOutcome getOutcome, Instant getCountdownFrom)
            implements PendingCountdown {}

    private record TestRunningCountdown(
            UUID getId, String getCountdownState, Instant getCountdownFrom, Instant getCountdownDueAt)
            implements RunningCountdown {}

    private CountdownServiceImpl service() {
        return service(FIXED_CLOCK);
    }

    private CountdownServiceImpl service(Clock clock) {
        return new CountdownServiceImpl(
                suggestionResultRepository,
                pauseRepository,
                serviceAccount,
                jira,
                ports,
                stopCheck,
                reminderStep,
                closeStep,
                new CountdownTransactions(),
                clock);
    }

    private static WorkingHours fakeWorkingHours(WorkingHoursSettings settings) {
        return new WorkingHours() {
            @Override
            public WorkingHoursSettings current() {
                return settings;
            }

            @Override
            public Instant plus(Instant from, Duration workingTime) {
                return WorkingTimeCalculator.plus(settings, from, workingTime);
            }

            @Override
            public Duration between(Instant from, Instant to) {
                return WorkingTimeCalculator.between(settings, from, to);
            }
        };
    }

    private static final class MutableClock extends Clock {

        private final AtomicReference<Instant> current;

        private MutableClock(AtomicReference<Instant> current) {
            this.current = current;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return current.get();
        }
    }
}
