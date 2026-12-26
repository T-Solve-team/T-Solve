package vn.tsolve.tracker.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;

import java.lang.reflect.Method;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import vn.tsolve.common.workspace.WorkingHours;
import vn.tsolve.common.workspace.WorkspaceSuspension;
import vn.tsolve.identity.service.ProjectRoles;
import vn.tsolve.tracker.client.TicketTrackerClient;
import vn.tsolve.tracker.dto.ActorType;
import vn.tsolve.tracker.dto.IssueOutcome;
import vn.tsolve.tracker.dto.JiraAccount;
import vn.tsolve.tracker.dto.TimelineEvent;
import vn.tsolve.tracker.dto.TimelineEventType;
import vn.tsolve.tracker.entity.SuggestionResult;
import vn.tsolve.tracker.exception.IssueAssistActionException;
import vn.tsolve.tracker.exception.IssueAssistActionException.Failure;
import vn.tsolve.tracker.exception.JiraRejectedException;
import vn.tsolve.tracker.exception.JiraUnavailableException;
import vn.tsolve.tracker.repository.IssueAssistEventRepository;
import vn.tsolve.tracker.repository.SuggestionResultRepository;
import vn.tsolve.tracker.service.AutoCloseSettings;
import vn.tsolve.tracker.service.AutomaticCommentPoster;
import vn.tsolve.tracker.service.IssueAssistNotifier;
import vn.tsolve.tracker.service.IssueAssistRecorder;
import vn.tsolve.tracker.service.JiraServiceAccount;
import vn.tsolve.tracker.service.ProjectResolvers;
import vn.tsolve.tracker.service.ResolverJiraAccounts;

@ExtendWith({MockitoExtension.class, OutputCaptureExtension.class})
class IssueAssistDuplicateDismissTest {

    private static final UUID PROJECT_ID = UUID.fromString("5b0e7a1c-3f2d-4e8b-9c11-2a7d4f6e8b01");
    private static final UUID SUGGESTION_ID = UUID.fromString("0c9f3e52-6a41-4d7b-8e2f-91b3c5d7a640");
    private static final String ISSUE_KEY = "ITSUP-12";
    private static final String OTHER_KEY = "ITSUP-5";
    private static final JiraAccount JIRA_ACCOUNT =
            new JiraAccount("https://acme.atlassian.net", "1324a887-45db-1bf4-1e99-ef0ff456d421", "secret-token");
    private static final String SUMMARY = "VPN drops every hour";
    private static final String SUGGESTED_SOLUTION = "Update the VPN client to 5.2 and reconnect.";
    private static final Instant NOW = Instant.parse("2026-12-10T10:45:00Z");
    private static final Instant COMMENTED_AT = Instant.parse("2026-12-10T10:45:05Z");
    private static final Clock FIXED_CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    @Mock
    private SuggestionResultRepository suggestionResultRepository;

    @Mock
    private IssueAssistEventRepository eventRepository;

    @Mock
    private JiraServiceAccount serviceAccount;

    @Mock
    private TicketTrackerClient jira;

    @Mock
    private AutomaticCommentPoster automaticCommentPoster;

    @Mock
    private ProjectRoles projectRoles;

    @Mock
    private IssueAssistRecorder recorder;

    @Mock
    private IssueAssistNotifier notifier;

    @BeforeEach
    void duplicateDecisionIsFree() {
        lenient()
                .when(suggestionResultRepository.claimDuplicateDismissal(any(), any(), any()))
                .thenReturn(1);
    }

    @Test
    void recoversJiraLinkAndRefusesDismissal_AC_020_1_AC_009_7_BUG_587() {
        givenPossibleDuplicate();
        given(serviceAccount.current()).willReturn(Optional.of(JIRA_ACCOUNT));
        given(jira.hasIssueLink(JIRA_ACCOUNT, "Duplicate", ISSUE_KEY, OTHER_KEY))
                .willReturn(true);
        given(eventRepository.insertIfAbsent(
                        SUGGESTION_ID,
                        "DUPLICATE_LINKED",
                        NOW,
                        "SYSTEM",
                        null,
                        null,
                        null,
                        null,
                        null,
                        "duplicate-linked"))
                .willReturn(1);
        IssueAssistRecorderImpl realRecorder = new IssueAssistRecorderImpl(suggestionResultRepository, eventRepository);

        assertThatThrownBy(() ->
                        service(ports(automaticCommentPoster), realRecorder).dismissDuplicate(ISSUE_KEY))
                .isInstanceOfSatisfying(IssueAssistActionException.class, e -> {
                    assertThat(e.getFailure()).isEqualTo(Failure.ALREADY_DECIDED);
                    assertThat(e.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                });

        InOrder order = inOrder(suggestionResultRepository, jira);
        order.verify(suggestionResultRepository).claimDuplicateDismissal(SUGGESTION_ID, NOW, NOW.plusSeconds(300));
        order.verify(jira).hasIssueLink(JIRA_ACCOUNT, "Duplicate", ISSUE_KEY, OTHER_KEY);
        order.verify(suggestionResultRepository).markDuplicateConfirmed(SUGGESTION_ID);
        order.verify(suggestionResultRepository).releaseDuplicateClaim(SUGGESTION_ID);
        verify(suggestionResultRepository, never()).markDuplicateDismissed(any());
        verifyNoMoreInteractions(jira);
        verifyNoInteractions(automaticCommentPoster, notifier);
    }

    @Test
    void dismissesWhenJiraHasNoMatchingLink_AC_020_2_BUG_587() {
        givenPossibleDuplicate();
        given(serviceAccount.current()).willReturn(Optional.of(JIRA_ACCOUNT));

        serviceWithPoster().dismissDuplicate(ISSUE_KEY);

        InOrder order = inOrder(jira, recorder, automaticCommentPoster);
        order.verify(jira).hasIssueLink(JIRA_ACCOUNT, "Duplicate", ISSUE_KEY, OTHER_KEY);
        order.verify(recorder).record(ISSUE_KEY, null, null, List.of(duplicateDismissedEvent()));
        order.verify(automaticCommentPoster).post(SUGGESTION_ID);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 403, 503})
    void dismissesWhenLinkReadFails_AC_020_2_BUG_587(int status, CapturedOutput output) {
        givenPossibleDuplicate();
        given(serviceAccount.current()).willReturn(Optional.of(JIRA_ACCOUNT));
        given(jira.hasIssueLink(JIRA_ACCOUNT, "Duplicate", ISSUE_KEY, OTHER_KEY))
                .willThrow(status == 403 ? new JiraRejectedException(status) : new JiraUnavailableException(status));

        serviceWithPoster().dismissDuplicate(ISSUE_KEY);

        verify(recorder).record(ISSUE_KEY, null, null, List.of(duplicateDismissedEvent()));
        verifyNoMoreInteractions(recorder);
        verify(automaticCommentPoster).post(SUGGESTION_ID);
        assertThat(output)
                .contains(ISSUE_KEY, status == 403 ? "JIRA_REFUSED" : "JIRA_UNAVAILABLE")
                .contains("status " + (status == 0 ? "none" : status))
                .doesNotContain(SUMMARY, SUGGESTED_SOLUTION, JIRA_ACCOUNT.apiToken());
    }

    @Test
    void dismissesWithoutJiraAccount_AC_020_2_BUG_587(CapturedOutput output) {
        givenPossibleDuplicate();
        given(serviceAccount.current()).willReturn(Optional.empty());

        serviceWithPoster().dismissDuplicate(ISSUE_KEY);

        verifyNoInteractions(jira);
        verify(recorder).record(ISSUE_KEY, null, null, List.of(duplicateDismissedEvent()));
        verify(automaticCommentPoster).post(SUGGESTION_ID);
        assertThat(output).contains(ISSUE_KEY, "JIRA_NOT_CONNECTED", "status none");
    }

    @Test
    void retriesCommentWithoutReadingLinksAfterDismissal_AC_009_7_BUG_587() {
        SuggestionResult dismissed =
                issueRow(ISSUE_KEY, SUMMARY, "DISMISSED", "POSSIBLE_DUPLICATE", SUGGESTED_SOLUTION, false);
        lenient().when(dismissed.getDuplicateIssueKey()).thenReturn(OTHER_KEY);
        given(suggestionResultRepository.findByJiraIssueKey(ISSUE_KEY)).willReturn(Optional.of(dismissed));

        serviceWithPoster().dismissDuplicate(ISSUE_KEY);

        verifyNoInteractions(serviceAccount, jira, recorder);
        verify(automaticCommentPoster).post(SUGGESTION_ID);
    }

    @Test
    void recordsDismissedAndCallsPosterOnceForEligibleIssue_AC_020_2() {
        givenIssueRow(ISSUE_KEY, SUMMARY, null, "POSSIBLE_DUPLICATE", SUGGESTED_SOLUTION, false);

        serviceWithPoster().dismissDuplicate(ISSUE_KEY);

        InOrder order = inOrder(recorder, automaticCommentPoster);
        order.verify(recorder).record(ISSUE_KEY, null, null, List.of(duplicateDismissedEvent()));
        order.verify(automaticCommentPoster).post(SUGGESTION_ID);
        verifyNoInteractions(serviceAccount, jira, notifier);
    }

    @Test
    void logsAndPostsNothingWhileKeepingDismissalWhenNoPosterBean_AC_020_2(CapturedOutput output) {
        givenIssueRow(ISSUE_KEY, SUMMARY, null, "POSSIBLE_DUPLICATE", SUGGESTED_SOLUTION, false);

        serviceWithoutPoster().dismissDuplicate(ISSUE_KEY);

        verify(recorder).record(ISSUE_KEY, null, null, List.of(duplicateDismissedEvent()));
        assertThat(output)
                .contains("Automatic comment not available yet for " + ISSUE_KEY)
                .doesNotContain(SUMMARY)
                .doesNotContain(SUGGESTED_SOLUTION);
        verifyNoInteractions(automaticCommentPoster, serviceAccount, jira, notifier);
    }

    static Stream<Arguments> ineligibleRows() {
        return Stream.of(
                Arguments.of("no complex reason", null, SUGGESTED_SOLUTION),
                Arguments.of("restricted source", "RESTRICTED_SOURCE", SUGGESTED_SOLUTION),
                Arguments.of("below threshold", "BELOW_THRESHOLD", SUGGESTED_SOLUTION),
                Arguments.of("asked before", "ASKED_BEFORE", SUGGESTED_SOLUTION),
                Arguments.of("assist off", "ASSIST_OFF", SUGGESTED_SOLUTION),
                Arguments.of("no suggested solution", "POSSIBLE_DUPLICATE", null),
                Arguments.of("empty suggested solution", "POSSIBLE_DUPLICATE", ""),
                Arguments.of("blank suggested solution", "POSSIBLE_DUPLICATE", "   "));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("ineligibleRows")
    void recordsDismissedWithoutCallingPosterWhenReasonIsIneligibleOrSuggestedSolutionMissing_E83_AC_020_2(
            String caseName, String complexReason, String suggestedSolution) {
        givenIssueRow(ISSUE_KEY, SUMMARY, null, complexReason, suggestedSolution, false);

        serviceWithPoster().dismissDuplicate(ISSUE_KEY);

        verify(recorder).record(ISSUE_KEY, null, null, List.of(duplicateDismissedEvent()));
        verifyNoInteractions(automaticCommentPoster, serviceAccount, jira, notifier);
    }

    @Test
    void refusesAndPostsNothingAfterConfirm_E84_AC_020_2_BUG_582() {
        givenIssueRow(ISSUE_KEY, SUMMARY, "CONFIRMED", "POSSIBLE_DUPLICATE", SUGGESTED_SOLUTION, false);
        given(suggestionResultRepository.claimDuplicateDismissal(SUGGESTION_ID, NOW, NOW.plusSeconds(300)))
                .willReturn(0);

        assertThatThrownBy(() -> serviceWithPoster().dismissDuplicate(ISSUE_KEY))
                .isInstanceOfSatisfying(IssueAssistActionException.class, e -> assertThat(e.getFailure())
                        .isEqualTo(Failure.ALREADY_DECIDED));

        verifyNoInteractions(recorder, automaticCommentPoster, serviceAccount, jira, notifier);
    }

    @Test
    void refusesASecondDismissalWhileTheCommentIsBeingPosted_AC_016_3_BUG_582() {
        SuggestionResult pending = issueRow(ISSUE_KEY, SUMMARY, null, "POSSIBLE_DUPLICATE", SUGGESTED_SOLUTION, false);
        SuggestionResult dismissed =
                issueRow(ISSUE_KEY, SUMMARY, "DISMISSED", "POSSIBLE_DUPLICATE", SUGGESTED_SOLUTION, false);
        given(suggestionResultRepository.findByJiraIssueKey(ISSUE_KEY))
                .willReturn(Optional.of(pending), Optional.of(dismissed));
        given(suggestionResultRepository.claimDuplicateDismissal(any(), any(), any()))
                .willReturn(1, 0);
        IssueAssistActionsImpl actions = serviceWithPoster();
        doAnswer(posting -> {
                    verify(suggestionResultRepository, never()).releaseDuplicateClaim(any());
                    assertThatThrownBy(() -> actions.dismissDuplicate(ISSUE_KEY))
                            .isInstanceOfSatisfying(IssueAssistActionException.class, e -> assertThat(e.getFailure())
                                    .isEqualTo(Failure.ALREADY_DECIDED));
                    return null;
                })
                .when(automaticCommentPoster)
                .post(SUGGESTION_ID);

        actions.dismissDuplicate(ISSUE_KEY);

        verify(automaticCommentPoster, times(1)).post(SUGGESTION_ID);
        verify(suggestionResultRepository, times(1)).releaseDuplicateClaim(SUGGESTION_ID);
    }

    @Test
    void recordsOneEventAndCallsPosterAgainOnSecondDismissWhenNoCommentExists_E84_AC_020_2() {
        SuggestionResult pending = issueRow(ISSUE_KEY, SUMMARY, null, "POSSIBLE_DUPLICATE", SUGGESTED_SOLUTION, false);
        SuggestionResult dismissed =
                issueRow(ISSUE_KEY, SUMMARY, "DISMISSED", "POSSIBLE_DUPLICATE", SUGGESTED_SOLUTION, false);
        given(suggestionResultRepository.findByJiraIssueKey(ISSUE_KEY))
                .willReturn(Optional.of(pending), Optional.of(dismissed));

        IssueAssistActionsImpl actions = serviceWithPoster();
        actions.dismissDuplicate(ISSUE_KEY);
        actions.dismissDuplicate(ISSUE_KEY);

        verify(recorder, times(1)).record(ISSUE_KEY, null, null, List.of(duplicateDismissedEvent()));
        verify(automaticCommentPoster, times(2)).post(SUGGESTION_ID);
        verifyNoInteractions(serviceAccount, jira, notifier);
    }

    @Test
    void skipsPosterOnSecondDismissWhenCommentAlreadyExists_E84_AC_020_2() {
        SuggestionResult pending = issueRow(ISSUE_KEY, SUMMARY, null, "POSSIBLE_DUPLICATE", SUGGESTED_SOLUTION, false);
        SuggestionResult commented =
                issueRow(ISSUE_KEY, SUMMARY, "DISMISSED", "POSSIBLE_DUPLICATE", SUGGESTED_SOLUTION, true);
        given(suggestionResultRepository.findByJiraIssueKey(ISSUE_KEY))
                .willReturn(Optional.of(pending), Optional.of(commented));

        IssueAssistActionsImpl actions = serviceWithPoster();
        actions.dismissDuplicate(ISSUE_KEY);
        actions.dismissDuplicate(ISSUE_KEY);

        verify(recorder, times(1)).record(ISSUE_KEY, null, null, List.of(duplicateDismissedEvent()));
        verify(automaticCommentPoster, times(1)).post(SUGGESTION_ID);
        verifyNoInteractions(serviceAccount, jira, notifier);
    }

    static Stream<Arguments> posterFailures() {
        return Stream.of(
                Arguments.of(new JiraUnavailableException(503), Failure.JIRA_UNAVAILABLE, "JIRA_UNAVAILABLE"),
                Arguments.of(new JiraUnavailableException(500), Failure.JIRA_UNAVAILABLE, "JIRA_UNAVAILABLE"),
                Arguments.of(new JiraUnavailableException(429), Failure.JIRA_UNAVAILABLE, "JIRA_UNAVAILABLE"),
                Arguments.of(new JiraUnavailableException(0), Failure.JIRA_UNAVAILABLE, "JIRA_UNAVAILABLE"),
                Arguments.of(new JiraRejectedException(403), Failure.JIRA_REFUSED, "JIRA_REFUSED_403"),
                Arguments.of(new JiraRejectedException(404), Failure.JIRA_REFUSED, "JIRA_REFUSED_404"),
                Arguments.of(new JiraRejectedException(400), Failure.JIRA_REFUSED, "JIRA_REFUSED_400"),
                Arguments.of(new JiraRejectedException(401), Failure.JIRA_REFUSED, "JIRA_REFUSED_401"),
                Arguments.of(new JiraRejectedException(0), Failure.JIRA_REFUSED, "JIRA_REFUSED"));
    }

    @ParameterizedTest
    @MethodSource("posterFailures")
    void keepsDismissalRecordsActionFailedAndThrowsJiraUnavailableOrRefusedWhenPosterFails_E85_AC_020_2(
            RuntimeException failure, Failure expected, String reason) {
        givenIssueRow(ISSUE_KEY, SUMMARY, null, "POSSIBLE_DUPLICATE", SUGGESTED_SOLUTION, false);
        doThrow(failure).when(automaticCommentPoster).post(SUGGESTION_ID);

        assertThatThrownBy(() -> serviceWithPoster().dismissDuplicate(ISSUE_KEY))
                .isInstanceOfSatisfying(IssueAssistActionException.class, e -> {
                    assertThat(e.getFailure()).isEqualTo(expected);
                    assertThat(e.getStatus())
                            .isEqualTo(
                                    expected == Failure.JIRA_REFUSED
                                            ? HttpStatus.CONFLICT
                                            : HttpStatus.SERVICE_UNAVAILABLE);
                    assertThat(e.getCode()).isEqualTo("MSG06");
                    assertThat(e.getIssueKey()).isEqualTo(ISSUE_KEY);
                    assertThat(e.getCause()).isNull();
                });

        InOrder order = inOrder(recorder, automaticCommentPoster);
        order.verify(recorder).record(ISSUE_KEY, null, null, List.of(duplicateDismissedEvent()));
        order.verify(automaticCommentPoster).post(SUGGESTION_ID);
        order.verify(recorder).record(ISSUE_KEY, null, null, List.of(actionFailedEvent(reason)));
        verifyNoInteractions(serviceAccount, jira, notifier);
    }

    @Test
    void propagatesNullPointerExceptionFromPosterWithoutRecordingFailure_AC_020_2() {
        givenIssueRow(ISSUE_KEY, SUMMARY, null, "POSSIBLE_DUPLICATE", SUGGESTED_SOLUTION, false);
        NullPointerException bug = new NullPointerException("unexpected null");
        doThrow(bug).when(automaticCommentPoster).post(SUGGESTION_ID);

        assertThatThrownBy(() -> serviceWithPoster().dismissDuplicate(ISSUE_KEY))
                .isSameAs(bug);

        verify(recorder).record(ISSUE_KEY, null, null, List.of(duplicateDismissedEvent()));
        verifyNoMoreInteractions(recorder);
        verifyNoInteractions(serviceAccount, jira, notifier);
    }

    @Test
    void stillThrowsJiraUnavailableAndLogsOnlyClassNameWhenRecordingFailureThrows_AC_020_2(CapturedOutput output) {
        String secretSummary = "Confidential payroll outage";
        String secretSuggestion = "Reset secret-corp-vpn credential";
        givenIssueRow(ISSUE_KEY, secretSummary, null, "POSSIBLE_DUPLICATE", secretSuggestion, false);
        doThrow(new JiraUnavailableException(503)).when(automaticCommentPoster).post(SUGGESTION_ID);
        TimelineEvent actionFailed = actionFailedEvent("JIRA_UNAVAILABLE");
        // Lenient: the first record call (DUPLICATE_DISMISSED) has other arguments.
        lenient()
                .doThrow(new IllegalStateException("secret-db-detail for customer@acme.test"))
                .when(recorder)
                .record(ISSUE_KEY, null, null, List.of(actionFailed));

        assertThatThrownBy(() -> serviceWithPoster().dismissDuplicate(ISSUE_KEY))
                .isInstanceOfSatisfying(IssueAssistActionException.class, e -> {
                    assertThat(e.getFailure()).isEqualTo(Failure.JIRA_UNAVAILABLE);
                    assertThat(e.getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
                    assertThat(e.getCode()).isEqualTo("MSG06");
                    assertThat(e.getIssueKey()).isEqualTo(ISSUE_KEY);
                    assertThat(e.getCause()).isNull();
                });

        InOrder order = inOrder(recorder, automaticCommentPoster);
        order.verify(recorder).record(ISSUE_KEY, null, null, List.of(duplicateDismissedEvent()));
        order.verify(automaticCommentPoster).post(SUGGESTION_ID);
        order.verify(recorder).record(ISSUE_KEY, null, null, List.of(actionFailed));
        assertThat(output)
                .contains(ISSUE_KEY)
                .contains("JIRA_UNAVAILABLE")
                .contains("IllegalStateException")
                .doesNotContain(secretSummary)
                .doesNotContain(secretSuggestion)
                .doesNotContain("secret-db-detail")
                .doesNotContain("customer@acme.test");
        verifyNoInteractions(serviceAccount, jira, notifier);
    }

    @Test
    void retriesPosterWithoutRecordingSecondDismissalAfterPosterFailure_E85_AC_020_2() {
        SuggestionResult pending = issueRow(ISSUE_KEY, SUMMARY, null, "POSSIBLE_DUPLICATE", SUGGESTED_SOLUTION, false);
        SuggestionResult dismissed =
                issueRow(ISSUE_KEY, SUMMARY, "DISMISSED", "POSSIBLE_DUPLICATE", SUGGESTED_SOLUTION, false);
        given(suggestionResultRepository.findByJiraIssueKey(ISSUE_KEY))
                .willReturn(Optional.of(pending), Optional.of(dismissed));
        doThrow(new JiraUnavailableException(503))
                .doNothing()
                .when(automaticCommentPoster)
                .post(SUGGESTION_ID);

        IssueAssistActionsImpl actions = serviceWithPoster();
        assertThatThrownBy(() -> actions.dismissDuplicate(ISSUE_KEY))
                .isInstanceOfSatisfying(IssueAssistActionException.class, e -> assertThat(e.getFailure())
                        .isEqualTo(Failure.JIRA_UNAVAILABLE));
        actions.dismissDuplicate(ISSUE_KEY);

        verify(recorder, times(1)).record(ISSUE_KEY, null, null, List.of(duplicateDismissedEvent()));
        verify(automaticCommentPoster, times(2)).post(SUGGESTION_ID);
        verifyNoInteractions(serviceAccount, jira, notifier);
    }

    @Test
    void doesNotStartCountdownOnDismissAloneBeforePosterRecordsCommented_AC_020_2() {
        SuggestionResult row = issueRow(ISSUE_KEY, SUMMARY, null, "POSSIBLE_DUPLICATE", SUGGESTED_SOLUTION, false);
        given(suggestionResultRepository.findByJiraIssueKey(ISSUE_KEY)).willReturn(Optional.of(row));
        given(eventRepository.insertIfAbsent(
                        SUGGESTION_ID,
                        "DUPLICATE_DISMISSED",
                        NOW,
                        "SYSTEM",
                        null,
                        null,
                        null,
                        null,
                        null,
                        "duplicate-dismissed"))
                .willReturn(1);
        IssueAssistRecorderImpl realRecorder = new IssueAssistRecorderImpl(suggestionResultRepository, eventRepository);

        service(ports(automaticCommentPoster), realRecorder).dismissDuplicate(ISSUE_KEY);

        verify(suggestionResultRepository).markDuplicateDismissed(SUGGESTION_ID);
        verify(suggestionResultRepository, never()).markCountdownPending(any(), any());
        verify(suggestionResultRepository, never()).updateOutcome(any(), any());
        verify(automaticCommentPoster).post(SUGGESTION_ID);
    }

    @Test
    void startsCountdownOnlyWhenPosterRecordsCommentedThroughRecorderSeam_AC_020_2() {
        SuggestionResult row = issueRow(ISSUE_KEY, SUMMARY, null, "POSSIBLE_DUPLICATE", SUGGESTED_SOLUTION, false);
        given(suggestionResultRepository.findByJiraIssueKey(ISSUE_KEY)).willReturn(Optional.of(row));
        given(eventRepository.insertIfAbsent(
                        SUGGESTION_ID,
                        "DUPLICATE_DISMISSED",
                        NOW,
                        "SYSTEM",
                        null,
                        null,
                        null,
                        null,
                        null,
                        "duplicate-dismissed"))
                .willReturn(1);
        given(eventRepository.insertIfAbsent(
                        SUGGESTION_ID, "COMMENTED", COMMENTED_AT, "SYSTEM", null, null, null, null, null, "commented"))
                .willReturn(1);
        IssueAssistRecorderImpl realRecorder = new IssueAssistRecorderImpl(suggestionResultRepository, eventRepository);
        AutomaticCommentPoster commentingPoster = id -> realRecorder.record(
                ISSUE_KEY,
                IssueOutcome.WAITING_FOR_REPORTER,
                null,
                List.of(new TimelineEvent(
                        TimelineEventType.COMMENTED,
                        COMMENTED_AT,
                        ActorType.SYSTEM,
                        null,
                        null,
                        null,
                        null,
                        null,
                        "commented")));

        service(ports(commentingPoster), realRecorder).dismissDuplicate(ISSUE_KEY);

        InOrder order = inOrder(suggestionResultRepository);
        order.verify(suggestionResultRepository).markDuplicateDismissed(SUGGESTION_ID);
        order.verify(suggestionResultRepository).updateOutcome(SUGGESTION_ID, IssueOutcome.WAITING_FOR_REPORTER);
        order.verify(suggestionResultRepository).markCountdownPending(SUGGESTION_ID, COMMENTED_AT);
        verify(suggestionResultRepository, never()).stopRunningCountdown(any());
    }

    @Test
    void throwsNotFoundForUnknownIssueKeyWithoutCallingPoster_AC_020_2() {
        given(suggestionResultRepository.findByJiraIssueKey("ITSUP-404")).willReturn(Optional.empty());

        assertThatThrownBy(() -> serviceWithPoster().dismissDuplicate("ITSUP-404"))
                .isInstanceOfSatisfying(IssueAssistActionException.class, e -> {
                    assertThat(e.getFailure()).isEqualTo(Failure.NOT_FOUND);
                    assertThat(e.getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
                    assertThat(e.getCode()).isEqualTo("MSG04");
                    assertThat(e.getIssueKey()).isEqualTo("ITSUP-404");
                    assertThat(e.getCause()).isNull();
                });

        verifyNoInteractions(recorder, automaticCommentPoster, serviceAccount, jira, notifier);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   ", "itsup-12", "BAD", "A-1", "123-45", "ITSUP-abc", "ITSUP-", " ITSUP-12 "})
    void rejectsNullBlankOrMalformedIssueKeyWithoutCallingRepositoryOrPoster_AC_020_2(String badIssueKey) {
        assertThatThrownBy(() -> serviceWithPoster().dismissDuplicate(badIssueKey))
                .isInstanceOf(IllegalArgumentException.class);

        verifyNoInteractions(
                suggestionResultRepository, recorder, automaticCommentPoster, serviceAccount, jira, notifier);
    }

    @Test
    void logsOnlyIssueKeyAndReasonCodeNeverTicketContentOnPosterFailure_AC_020_2(CapturedOutput output) {
        String secretSummary = "Confidential payroll outage";
        String secretSuggestion = "Reset secret-corp-vpn credential";
        givenIssueRow(ISSUE_KEY, secretSummary, null, "POSSIBLE_DUPLICATE", secretSuggestion, false);
        doThrow(new JiraUnavailableException(503)).when(automaticCommentPoster).post(SUGGESTION_ID);

        assertThatThrownBy(() -> serviceWithPoster().dismissDuplicate(ISSUE_KEY))
                .isInstanceOfSatisfying(IssueAssistActionException.class, e -> {
                    assertThat(e.getFailure()).isEqualTo(Failure.JIRA_UNAVAILABLE);
                    assertThat(e.getCause()).isNull();
                });

        assertThat(output)
                .contains(ISSUE_KEY)
                .contains("JIRA_UNAVAILABLE")
                .contains("503")
                .doesNotContain(secretSummary)
                .doesNotContain(secretSuggestion);
    }

    @Test
    void isNotTransactionalSoAutomaticCommentPostingRunsOutsideDatabaseTransactions_AC_020_2() throws Exception {
        Method dismissDuplicate = IssueAssistActionsImpl.class.getMethod("dismissDuplicate", String.class);

        assertThat(IssueAssistActionsImpl.class.isAnnotationPresent(Transactional.class))
                .isFalse();
        assertThat(dismissDuplicate.isAnnotationPresent(Transactional.class)).isFalse();
    }

    private static TimelineEvent duplicateDismissedEvent() {
        return new TimelineEvent(
                TimelineEventType.DUPLICATE_DISMISSED,
                NOW,
                ActorType.SYSTEM,
                null,
                null,
                null,
                null,
                null,
                "duplicate-dismissed");
    }

    private static TimelineEvent actionFailedEvent(String reason) {
        return new TimelineEvent(
                TimelineEventType.ACTION_FAILED, NOW, ActorType.SYSTEM, null, null, null, reason, null, null);
    }

    private void givenPossibleDuplicate() {
        SuggestionResult row = issueRow(ISSUE_KEY, SUMMARY, null, "POSSIBLE_DUPLICATE", SUGGESTED_SOLUTION, false);
        given(row.getDuplicateIssueKey()).willReturn(OTHER_KEY);
        given(suggestionResultRepository.findByJiraIssueKey(ISSUE_KEY)).willReturn(Optional.of(row));
    }

    private void givenIssueRow(
            String issueKey,
            String summary,
            String duplicateDecision,
            String complexReason,
            String suggestedSolution,
            boolean commented) {
        SuggestionResult row =
                issueRow(issueKey, summary, duplicateDecision, complexReason, suggestedSolution, commented);
        given(suggestionResultRepository.findByJiraIssueKey(issueKey)).willReturn(Optional.of(row));
    }

    private SuggestionResult issueRow(
            String issueKey,
            String summary,
            String duplicateDecision,
            String complexReason,
            String suggestedSolution,
            boolean commented) {
        SuggestionResult row = mock(SuggestionResult.class);
        lenient().when(row.getId()).thenReturn(SUGGESTION_ID);
        lenient().when(row.getProjectId()).thenReturn(PROJECT_ID);
        lenient().when(row.getJiraIssueKey()).thenReturn(issueKey);
        lenient().when(row.getIssueSummary()).thenReturn(summary);
        lenient().when(row.getDuplicateDecision()).thenReturn(duplicateDecision);
        lenient().when(row.getComplexReason()).thenReturn(complexReason);
        lenient().when(row.getSuggestedSolution()).thenReturn(suggestedSolution);
        lenient().when(row.hasComment()).thenReturn(commented);
        lenient().when(row.getCountdownState()).thenReturn(null);
        return row;
    }

    private IssueAssistPorts ports(AutomaticCommentPoster poster) {
        StaticListableBeanFactory beans = new StaticListableBeanFactory();
        if (poster != null) {
            beans.addBean("automaticCommentPoster", poster);
        }
        return new IssueAssistPorts(
                beans.getBeanProvider(AutoCloseSettings.class),
                beans.getBeanProvider(ProjectResolvers.class),
                beans.getBeanProvider(ResolverJiraAccounts.class),
                beans.getBeanProvider(AutomaticCommentPoster.class),
                beans.getBeanProvider(WorkingHours.class),
                beans.getBeanProvider(WorkspaceSuspension.class),
                projectRoles);
    }

    private IssueAssistActionsImpl serviceWithPoster() {
        return service(ports(automaticCommentPoster), recorder);
    }

    private IssueAssistActionsImpl serviceWithoutPoster() {
        return service(ports(null), recorder);
    }

    private IssueAssistActionsImpl service(IssueAssistPorts issueAssistPorts, IssueAssistRecorder issueAssistRecorder) {
        return new IssueAssistActionsImpl(
                suggestionResultRepository,
                serviceAccount,
                jira,
                issueAssistPorts,
                issueAssistRecorder,
                notifier,
                FIXED_CLOCK);
    }
}
