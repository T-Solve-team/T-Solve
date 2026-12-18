package vn.tsolve.tracker.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import vn.tsolve.tracker.dto.ActorType;
import vn.tsolve.tracker.dto.IssueOutcome;
import vn.tsolve.tracker.dto.TimelineEvent;
import vn.tsolve.tracker.dto.TimelineEventType;
import vn.tsolve.tracker.entity.SuggestionResult;
import vn.tsolve.tracker.repository.IssueAssistEventRepository;
import vn.tsolve.tracker.repository.SuggestionResultRepository;

@ExtendWith({MockitoExtension.class, OutputCaptureExtension.class})
class IssueAssistRecorderImplTest {

    private static final UUID SUGGESTION_ID = UUID.fromString("0c9f3e52-6a41-4d7b-8e2f-91b3c5d7a640");
    private static final UUID RESOLVER_ID = UUID.fromString("11111111-2222-3333-4444-555555555555");
    private static final UUID PREVIOUS_RESOLVER_ID = UUID.fromString("66666666-7777-8888-9999-aaaaaaaaaaaa");
    private static final UUID PM_ID = UUID.fromString("bbbbbbbb-cccc-dddd-eeee-ffffffffffff");
    private static final Instant T1 = Instant.parse("2026-12-09T10:00:00Z");

    @Mock
    private SuggestionResultRepository suggestionResultRepository;

    @Mock
    private IssueAssistEventRepository eventRepository;

    @Test
    void recordsOutcomeResolverAndTimelineEvents_AC_021_6() {
        givenExistingIssue("ITSUP-1");
        TimelineEvent handedOver = new TimelineEvent(
                TimelineEventType.HANDED_OVER,
                T1,
                ActorType.SYSTEM,
                null,
                RESOLVER_ID,
                null,
                "BELOW_THRESHOLD",
                null,
                "handover:below-threshold");
        given(eventRepository.insertIfAbsent(
                        SUGGESTION_ID,
                        "HANDED_OVER",
                        T1,
                        "SYSTEM",
                        null,
                        RESOLVER_ID,
                        null,
                        "BELOW_THRESHOLD",
                        null,
                        "handover:below-threshold"))
                .willReturn(1);

        service().record("ITSUP-1", IssueOutcome.HANDED_TO_PERSON, RESOLVER_ID, List.of(handedOver));

        verify(suggestionResultRepository).updateOutcome(SUGGESTION_ID, IssueOutcome.HANDED_TO_PERSON);
        verify(suggestionResultRepository).updateResolver(SUGGESTION_ID, RESOLVER_ID);
        verify(suggestionResultRepository).stopRunningCountdown(SUGGESTION_ID);
        verify(suggestionResultRepository, never()).markCountdownPending(any(), any());
        verify(eventRepository)
                .insertIfAbsent(
                        SUGGESTION_ID,
                        "HANDED_OVER",
                        T1,
                        "SYSTEM",
                        null,
                        RESOLVER_ID,
                        null,
                        "BELOW_THRESHOLD",
                        null,
                        "handover:below-threshold");
    }

    @Test
    void keepsOutcomeAndResolverWhenNull_AC_021_6() {
        givenExistingIssue("ITSUP-1");
        TimelineEvent reassigned = new TimelineEvent(
                TimelineEventType.REASSIGNED,
                T1,
                ActorType.ACCOUNT,
                PM_ID,
                RESOLVER_ID,
                PREVIOUS_RESOLVER_ID,
                null,
                null,
                null);
        given(eventRepository.insertIfAbsent(
                        SUGGESTION_ID,
                        "REASSIGNED",
                        T1,
                        "ACCOUNT",
                        PM_ID,
                        RESOLVER_ID,
                        PREVIOUS_RESOLVER_ID,
                        null,
                        null,
                        null))
                .willReturn(1);

        service().record("ITSUP-1", null, null, List.of(reassigned));

        verify(suggestionResultRepository, never()).updateOutcome(any(), any());
        verify(suggestionResultRepository, never()).updateResolver(any(), any());
        verify(suggestionResultRepository, never()).stopRunningCountdown(any());
        verify(suggestionResultRepository, never()).markCountdownPending(any(), any());
    }

    @Test
    void throwsForUnknownIssueKey_AC_021_6() {
        given(suggestionResultRepository.findByJiraIssueKey("ITSUP-404")).willReturn(Optional.empty());

        assertThatThrownBy(() -> service().record("ITSUP-404", IssueOutcome.NO_SUGGESTION, null, List.of()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("ITSUP-404");

        verifyNoInteractions(eventRepository);
    }

    @Test
    void commentedEventSetsCountdownPendingFromEventTime_AC_021_6() {
        givenExistingIssue("ITSUP-1");
        TimelineEvent commented = new TimelineEvent(
                TimelineEventType.COMMENTED, T1, ActorType.SYSTEM, null, null, null, null, null, "commented");
        given(eventRepository.insertIfAbsent(
                        SUGGESTION_ID, "COMMENTED", T1, "SYSTEM", null, null, null, null, null, "commented"))
                .willReturn(1);

        service().record("ITSUP-1", IssueOutcome.WAITING_FOR_REPORTER, null, List.of(commented));

        verify(suggestionResultRepository).updateOutcome(SUGGESTION_ID, IssueOutcome.WAITING_FOR_REPORTER);
        verify(suggestionResultRepository).markCountdownPending(SUGGESTION_ID, T1);
        verify(suggestionResultRepository, never()).stopRunningCountdown(any());
    }

    @Test
    void handOverOutcomeStopsRunningCountdown_AC_021_6() {
        givenExistingIssue("ITSUP-1");
        TimelineEvent handedOver = new TimelineEvent(
                TimelineEventType.HANDED_OVER,
                T1,
                ActorType.SYSTEM,
                null,
                RESOLVER_ID,
                null,
                "REPORTER_COMMENTED",
                null,
                "handover:REPORTER_COMMENTED");
        given(eventRepository.insertIfAbsent(
                        SUGGESTION_ID,
                        "HANDED_OVER",
                        T1,
                        "SYSTEM",
                        null,
                        RESOLVER_ID,
                        null,
                        "REPORTER_COMMENTED",
                        null,
                        "handover:REPORTER_COMMENTED"))
                .willReturn(1);

        service().record("ITSUP-1", IssueOutcome.HANDED_TO_PERSON, RESOLVER_ID, List.of(handedOver));

        verify(suggestionResultRepository).stopRunningCountdown(SUGGESTION_ID);
    }

    @Test
    void duplicateLinkedEventMarksDuplicateDecisionConfirmed_AC_020_1() {
        givenExistingIssue("ITSUP-1");
        TimelineEvent duplicateLinked = new TimelineEvent(
                TimelineEventType.DUPLICATE_LINKED,
                T1,
                ActorType.SYSTEM,
                null,
                null,
                null,
                null,
                null,
                "duplicate-linked");
        given(eventRepository.insertIfAbsent(
                        SUGGESTION_ID,
                        "DUPLICATE_LINKED",
                        T1,
                        "SYSTEM",
                        null,
                        null,
                        null,
                        null,
                        null,
                        "duplicate-linked"))
                .willReturn(1);

        service().record("ITSUP-1", null, null, List.of(duplicateLinked));

        verify(suggestionResultRepository).markDuplicateConfirmed(SUGGESTION_ID);
        verify(suggestionResultRepository, never()).updateOutcome(any(), any());
        verify(suggestionResultRepository, never()).updateResolver(any(), any());
        verify(suggestionResultRepository, never()).markCountdownPending(any(), any());
        verify(suggestionResultRepository, never()).stopRunningCountdown(any());
    }

    @Test
    void repeatedDuplicateLinkedEventSkipsDuplicateDecisionUpdate_E81_AC_020_1() {
        givenExistingIssue("ITSUP-1");
        TimelineEvent duplicateLinked = new TimelineEvent(
                TimelineEventType.DUPLICATE_LINKED,
                T1,
                ActorType.SYSTEM,
                null,
                null,
                null,
                null,
                null,
                "duplicate-linked");
        given(eventRepository.insertIfAbsent(
                        SUGGESTION_ID,
                        "DUPLICATE_LINKED",
                        T1,
                        "SYSTEM",
                        null,
                        null,
                        null,
                        null,
                        null,
                        "duplicate-linked"))
                .willReturn(0);

        service().record("ITSUP-1", null, null, List.of(duplicateLinked));

        verify(suggestionResultRepository, never()).markDuplicateConfirmed(any());
        verify(suggestionResultRepository, never()).updateOutcome(any(), any());
        verify(suggestionResultRepository, never()).updateResolver(any(), any());
    }

    @Test
    void duplicateDismissedEventMarksDuplicateDecisionDismissedWithoutStartingCountdown_AC_020_2() {
        givenExistingIssue("ITSUP-1");
        TimelineEvent duplicateDismissed = new TimelineEvent(
                TimelineEventType.DUPLICATE_DISMISSED,
                T1,
                ActorType.SYSTEM,
                null,
                null,
                null,
                null,
                null,
                "duplicate-dismissed");
        given(eventRepository.insertIfAbsent(
                        SUGGESTION_ID,
                        "DUPLICATE_DISMISSED",
                        T1,
                        "SYSTEM",
                        null,
                        null,
                        null,
                        null,
                        null,
                        "duplicate-dismissed"))
                .willReturn(1);

        service().record("ITSUP-1", null, null, List.of(duplicateDismissed));

        verify(suggestionResultRepository).markDuplicateDismissed(SUGGESTION_ID);
        verify(suggestionResultRepository, never()).markDuplicateConfirmed(any());
        verify(suggestionResultRepository, never()).updateOutcome(any(), any());
        verify(suggestionResultRepository, never()).updateResolver(any(), any());
        verify(suggestionResultRepository, never()).markCountdownPending(any(), any());
        verify(suggestionResultRepository, never()).stopRunningCountdown(any());
    }

    @Test
    void repeatedDuplicateDismissedEventSkipsDuplicateDecisionUpdate_E84_AC_020_2() {
        givenExistingIssue("ITSUP-1");
        TimelineEvent duplicateDismissed = new TimelineEvent(
                TimelineEventType.DUPLICATE_DISMISSED,
                T1,
                ActorType.SYSTEM,
                null,
                null,
                null,
                null,
                null,
                "duplicate-dismissed");
        given(eventRepository.insertIfAbsent(
                        SUGGESTION_ID,
                        "DUPLICATE_DISMISSED",
                        T1,
                        "SYSTEM",
                        null,
                        null,
                        null,
                        null,
                        null,
                        "duplicate-dismissed"))
                .willReturn(0);

        service().record("ITSUP-1", null, null, List.of(duplicateDismissed));

        verify(suggestionResultRepository, never()).markDuplicateDismissed(any());
        verify(suggestionResultRepository, never()).updateOutcome(any(), any());
        verify(suggestionResultRepository, never()).updateResolver(any(), any());
    }

    @Test
    void repeatedDedupeKeySkipsDuplicateEvent_E69_AC_021_6() {
        givenExistingIssue("ITSUP-1");
        TimelineEvent commented = new TimelineEvent(
                TimelineEventType.COMMENTED, T1, ActorType.SYSTEM, null, null, null, null, null, "commented");
        given(eventRepository.insertIfAbsent(
                        SUGGESTION_ID, "COMMENTED", T1, "SYSTEM", null, null, null, null, null, "commented"))
                .willReturn(0);

        service().record("ITSUP-1", IssueOutcome.WAITING_FOR_REPORTER, null, List.of(commented));

        verify(suggestionResultRepository, never()).updateOutcome(any(), any());
        verify(suggestionResultRepository, never()).updateResolver(any(), any());
        verify(suggestionResultRepository, never()).markCountdownPending(any(), any());
        verify(suggestionResultRepository, never()).stopRunningCountdown(any());
    }

    @Test
    void replayedCallWithDifferentOutcomeAndResolverChangesNothing_E69_AC_021_6() {
        givenExistingIssue("ITSUP-1");
        TimelineEvent commented = new TimelineEvent(
                TimelineEventType.COMMENTED, T1, ActorType.SYSTEM, null, null, null, null, null, "commented");
        given(eventRepository.insertIfAbsent(
                        SUGGESTION_ID, "COMMENTED", T1, "SYSTEM", null, null, null, null, null, "commented"))
                .willReturn(0);

        service().record("ITSUP-1", IssueOutcome.SOLVED_AUTOMATICALLY, RESOLVER_ID, List.of(commented));

        verify(suggestionResultRepository, never()).updateOutcome(any(), any());
        verify(suggestionResultRepository, never()).updateResolver(any(), any());
        verify(suggestionResultRepository, never()).markCountdownPending(any(), any());
        verify(suggestionResultRepository, never()).stopRunningCountdown(any());
    }

    @Test
    void secondCommentedDoesNotRestartStoppedCountdown_AC_016_3() {
        SuggestionResult row = mock(SuggestionResult.class);
        given(row.getId()).willReturn(SUGGESTION_ID);
        given(row.getCountdownState()).willReturn("STOPPED");
        given(suggestionResultRepository.findByJiraIssueKey("ITSUP-1")).willReturn(Optional.of(row));
        TimelineEvent secondCommented = new TimelineEvent(
                TimelineEventType.COMMENTED, T1, ActorType.SYSTEM, null, null, null, null, null, "commented:2");
        given(eventRepository.insertIfAbsent(
                        SUGGESTION_ID, "COMMENTED", T1, "SYSTEM", null, null, null, null, null, "commented:2"))
                .willReturn(1);

        service().record("ITSUP-1", IssueOutcome.WAITING_FOR_REPORTER, null, List.of(secondCommented));

        verify(suggestionResultRepository, never()).markCountdownPending(any(), any());
    }

    @Test
    void refusesTextOnNonAnsweredEvent_E76_AC_021_7(CapturedOutput output) {
        String secret = "Private reporter comment with customer@acme.test";
        TimelineEvent invalid = new TimelineEvent(
                TimelineEventType.HANDED_OVER,
                T1,
                ActorType.SYSTEM,
                null,
                null,
                null,
                "REPORTER_COMMENTED",
                secret,
                null);

        assertThatThrownBy(() -> service().record("ITSUP-1", IssueOutcome.HANDED_TO_PERSON, null, List.of(invalid)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("ANSWERED")
                .hasMessageNotContaining(secret);

        verifyNoInteractions(suggestionResultRepository, eventRepository);
        assertThat(output).doesNotContain(secret).doesNotContain("customer@acme.test");
    }

    @Test
    void allowsTextOnAnsweredEventAndLogsOnlyIdsAndTypes_E76_AC_021_7(CapturedOutput output) {
        givenExistingIssue("ITSUP-1");
        String reporterNote = "Restarting VPN fixed it for me";
        TimelineEvent answered = new TimelineEvent(
                TimelineEventType.ANSWERED,
                T1,
                ActorType.REPORTER,
                null,
                null,
                null,
                "SOLVED",
                reporterNote,
                "answered");
        given(eventRepository.insertIfAbsent(
                        SUGGESTION_ID,
                        "ANSWERED",
                        T1,
                        "REPORTER",
                        null,
                        null,
                        null,
                        "SOLVED",
                        reporterNote,
                        "answered"))
                .willReturn(1);

        service().record("ITSUP-1", IssueOutcome.SOLVED_AUTOMATICALLY, null, List.of(answered));

        verify(suggestionResultRepository).updateOutcome(SUGGESTION_ID, IssueOutcome.SOLVED_AUTOMATICALLY);
        verify(suggestionResultRepository).stopRunningCountdown(SUGGESTION_ID);
        verify(eventRepository)
                .insertIfAbsent(
                        SUGGESTION_ID,
                        "ANSWERED",
                        T1,
                        "REPORTER",
                        null,
                        null,
                        null,
                        "SOLVED",
                        reporterNote,
                        "answered");
        assertThat(output).contains("ITSUP-1").contains("ANSWERED").doesNotContain(reporterNote);
    }

    @Test
    void rejectsTextLongerThan500CharactersWithoutEchoingText_AC_021_7(CapturedOutput output) {
        String tooLong = "secret-note-" + "x".repeat(489);
        TimelineEvent event = new TimelineEvent(
                TimelineEventType.ANSWERED, T1, ActorType.REPORTER, null, null, null, "SOLVED", tooLong, "answered");

        assertThatThrownBy(() -> service().record("ITSUP-1", IssueOutcome.SOLVED_AUTOMATICALLY, null, List.of(event)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("500")
                .hasMessageNotContaining("secret-note")
                .hasMessageNotContaining(tooLong);

        verifyNoInteractions(suggestionResultRepository, eventRepository);
        assertThat(output).doesNotContain("secret-note").doesNotContain(tooLong);
    }

    @Test
    void rejectsReasonLongerThan40Characters_AC_021_6() {
        String tooLongReason = "REASON_" + "X".repeat(34);
        TimelineEvent event = new TimelineEvent(
                TimelineEventType.HANDED_OVER,
                T1,
                ActorType.SYSTEM,
                null,
                RESOLVER_ID,
                null,
                tooLongReason,
                null,
                "handover");

        assertThatThrownBy(() -> service().record("ITSUP-1", IssueOutcome.HANDED_TO_PERSON, null, List.of(event)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("40")
                .hasMessageNotContaining(tooLongReason);

        verifyNoInteractions(suggestionResultRepository, eventRepository);
    }

    @Test
    void rejectsAccountActorWithoutActorAccountId_AC_021_6() {
        TimelineEvent event = new TimelineEvent(
                TimelineEventType.REASSIGNED, T1, ActorType.ACCOUNT, null, RESOLVER_ID, null, null, null, null);

        assertThatThrownBy(() -> service().record("ITSUP-1", null, RESOLVER_ID, List.of(event)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("ACCOUNT");

        verifyNoInteractions(suggestionResultRepository, eventRepository);
    }

    private void givenExistingIssue(String issueKey) {
        SuggestionResult row = mock(SuggestionResult.class);
        given(row.getId()).willReturn(SUGGESTION_ID);
        given(suggestionResultRepository.findByJiraIssueKey(issueKey)).willReturn(Optional.of(row));
    }

    private IssueAssistRecorderImpl service() {
        return new IssueAssistRecorderImpl(suggestionResultRepository, eventRepository);
    }
}
