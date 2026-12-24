package vn.tsolve.tracker.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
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

import java.lang.reflect.Method;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import vn.tsolve.tracker.client.TicketTrackerClient;
import vn.tsolve.tracker.dto.ActorType;
import vn.tsolve.tracker.dto.JiraAccount;
import vn.tsolve.tracker.dto.TimelineEvent;
import vn.tsolve.tracker.dto.TimelineEventType;
import vn.tsolve.tracker.entity.SuggestionResult;
import vn.tsolve.tracker.exception.IssueAssistActionException;
import vn.tsolve.tracker.exception.IssueAssistActionException.Failure;
import vn.tsolve.tracker.exception.JiraRejectedException;
import vn.tsolve.tracker.exception.JiraUnavailableException;
import vn.tsolve.tracker.repository.SuggestionResultRepository;
import vn.tsolve.tracker.service.IssueAssistNotifier;
import vn.tsolve.tracker.service.IssueAssistRecorder;
import vn.tsolve.tracker.service.JiraServiceAccount;

@ExtendWith({MockitoExtension.class, OutputCaptureExtension.class})
class IssueAssistDuplicateConfirmTest {

    private static final UUID PROJECT_ID = UUID.fromString("5b0e7a1c-3f2d-4e8b-9c11-2a7d4f6e8b01");
    private static final String ISSUE_KEY = "ITSUP-12";
    private static final String OTHER_KEY = "ITSUP-5";
    private static final String SUMMARY = "VPN drops every hour";
    private static final JiraAccount JIRA_ACCOUNT =
            new JiraAccount("https://acme.atlassian.net", "1324a887-45db-1bf4-1e99-ef0ff456d421", "secret-token");
    private static final Instant NOW = Instant.parse("2026-12-10T10:30:00Z");
    private static final Clock FIXED_CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    @Mock
    private SuggestionResultRepository suggestionResultRepository;

    @Mock
    private JiraServiceAccount serviceAccount;

    @Mock
    private TicketTrackerClient jira;

    @Mock
    private IssueAssistPorts ports;

    @Mock
    private IssueAssistRecorder recorder;

    @Mock
    private IssueAssistNotifier notifier;

    @BeforeEach
    void duplicateDecisionIsFree() {
        lenient()
                .when(suggestionResultRepository.claimDuplicateDecision(any(), any(), any()))
                .thenReturn(1);
        // While the test's confirmation runs, a dismissal finds the claim taken.
        lenient()
                .when(suggestionResultRepository.claimDuplicateDismissal(any(), any(), any()))
                .thenReturn(0);
    }

    @Test
    void createsDuplicateLinkRecordsDuplicateLinkedAndPostsNoAutomaticComment_AC_020_1() {
        givenIssueRow(ISSUE_KEY, SUMMARY, null);
        given(serviceAccount.current()).willReturn(Optional.of(JIRA_ACCOUNT));
        given(jira.issueLinkType(JIRA_ACCOUNT, "Duplicate")).willReturn(Optional.of("Duplicate"));

        service().confirmDuplicate(ISSUE_KEY, OTHER_KEY);

        InOrder order = inOrder(jira, recorder);
        order.verify(jira).issueLinkType(JIRA_ACCOUNT, "Duplicate");
        order.verify(jira).linkIssues(JIRA_ACCOUNT, "Duplicate", ISSUE_KEY, OTHER_KEY);
        order.verify(recorder)
                .record(
                        ISSUE_KEY,
                        null,
                        null,
                        List.of(new TimelineEvent(
                                TimelineEventType.DUPLICATE_LINKED,
                                NOW,
                                ActorType.SYSTEM,
                                null,
                                null,
                                null,
                                null,
                                null,
                                "duplicate-linked")));
        verifyNoInteractions(ports, notifier);
    }

    @Test
    void usesCanonicalLinkTypeNameReturnedByJira_AC_020_1() {
        givenIssueRow(ISSUE_KEY, SUMMARY, null);
        given(serviceAccount.current()).willReturn(Optional.of(JIRA_ACCOUNT));
        given(jira.issueLinkType(JIRA_ACCOUNT, "Duplicate")).willReturn(Optional.of("DUPLICATE"));

        service().confirmDuplicate(ISSUE_KEY, OTHER_KEY);

        verify(jira).linkIssues(JIRA_ACCOUNT, "DUPLICATE", ISSUE_KEY, OTHER_KEY);
        verifyNoInteractions(ports, notifier);
    }

    @Test
    void throwsLinkTypeMissingAndRecordsReasonWhenDuplicateTypeAbsent_E79_AC_020_3() {
        givenIssueRow(ISSUE_KEY, SUMMARY, null);
        given(serviceAccount.current()).willReturn(Optional.of(JIRA_ACCOUNT));
        given(jira.issueLinkType(JIRA_ACCOUNT, "Duplicate")).willReturn(Optional.empty());

        assertThatThrownBy(() -> service().confirmDuplicate(ISSUE_KEY, OTHER_KEY))
                .isInstanceOfSatisfying(IssueAssistActionException.class, e -> {
                    assertThat(e.getFailure()).isEqualTo(Failure.LINK_TYPE_MISSING);
                    assertThat(e.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(e.getCode()).isEqualTo("MSG06");
                    assertThat(e.getIssueKey()).isEqualTo(ISSUE_KEY);
                    assertThat(e.getCause()).isNull();
                });

        verify(jira, never()).linkIssues(any(), any(), any(), any());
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
                                "DUPLICATE_LINK_TYPE_MISSING",
                                null,
                                null)));
        verifyNoInteractions(ports, notifier);
    }

    static Stream<Arguments> jiraFailures() {
        return Stream.of(
                Arguments.of(false, new JiraRejectedException(403), Failure.JIRA_REFUSED, "JIRA_REFUSED_403"),
                Arguments.of(false, new JiraRejectedException(404), Failure.JIRA_REFUSED, "JIRA_REFUSED_404"),
                Arguments.of(false, new JiraRejectedException(400), Failure.JIRA_REFUSED, "JIRA_REFUSED_400"),
                Arguments.of(false, new JiraRejectedException(401), Failure.JIRA_REFUSED, "JIRA_REFUSED_401"),
                Arguments.of(true, new JiraRejectedException(403), Failure.JIRA_REFUSED, "JIRA_REFUSED_403"),
                Arguments.of(true, new JiraRejectedException(0), Failure.JIRA_REFUSED, "JIRA_REFUSED"),
                Arguments.of(false, new JiraUnavailableException(503), Failure.JIRA_UNAVAILABLE, "JIRA_UNAVAILABLE"),
                Arguments.of(false, new JiraUnavailableException(500), Failure.JIRA_UNAVAILABLE, "JIRA_UNAVAILABLE"),
                Arguments.of(false, new JiraUnavailableException(429), Failure.JIRA_UNAVAILABLE, "JIRA_UNAVAILABLE"),
                Arguments.of(false, new JiraUnavailableException(0), Failure.JIRA_UNAVAILABLE, "JIRA_UNAVAILABLE"),
                Arguments.of(true, new JiraUnavailableException(503), Failure.JIRA_UNAVAILABLE, "JIRA_UNAVAILABLE"),
                Arguments.of(true, new JiraUnavailableException(0), Failure.JIRA_UNAVAILABLE, "JIRA_UNAVAILABLE"));
    }

    @ParameterizedTest
    @MethodSource("jiraFailures")
    void throwsJiraRefusedOrUnavailableAndRecordsTheReasonWhenTheLinkOrItsTypeLookupFails_E80_AC_020_3(
            boolean atTypeLookup, RuntimeException failure, Failure expected, String reason) {
        givenIssueRow(ISSUE_KEY, SUMMARY, null);
        given(serviceAccount.current()).willReturn(Optional.of(JIRA_ACCOUNT));
        if (atTypeLookup) {
            given(jira.issueLinkType(JIRA_ACCOUNT, "Duplicate")).willThrow(failure);
        } else {
            given(jira.issueLinkType(JIRA_ACCOUNT, "Duplicate")).willReturn(Optional.of("Duplicate"));
            doThrow(failure).when(jira).linkIssues(JIRA_ACCOUNT, "Duplicate", ISSUE_KEY, OTHER_KEY);
        }

        assertThatThrownBy(() -> service().confirmDuplicate(ISSUE_KEY, OTHER_KEY))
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

        if (atTypeLookup) {
            verify(jira, never()).linkIssues(any(), any(), any(), any());
        }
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
                                reason,
                                null,
                                null)));
        verifyNoInteractions(ports, notifier);
    }

    @Test
    void throwsJiraUnavailableAndRecordsReasonWhenNoJiraServiceAccount_AC_020_3() {
        givenIssueRow(ISSUE_KEY, SUMMARY, null);
        given(serviceAccount.current()).willReturn(Optional.empty());

        assertThatThrownBy(() -> service().confirmDuplicate(ISSUE_KEY, OTHER_KEY))
                .isInstanceOfSatisfying(IssueAssistActionException.class, e -> {
                    assertThat(e.getFailure()).isEqualTo(Failure.JIRA_UNAVAILABLE);
                    assertThat(e.getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
                    assertThat(e.getCode()).isEqualTo("MSG06");
                    assertThat(e.getIssueKey()).isEqualTo(ISSUE_KEY);
                    assertThat(e.getCause()).isNull();
                });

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
                                "JIRA_NOT_CONNECTED",
                                null,
                                null)));
        verifyNoInteractions(jira, ports, notifier);
    }

    @Test
    void stillThrowsJiraUnavailableAndLogsOnlyClassNameWhenRecordingFailureThrows_AC_020_3(CapturedOutput output) {
        String secretSummary = "Confidential payroll outage";
        givenIssueRow(ISSUE_KEY, secretSummary, null);
        given(serviceAccount.current()).willReturn(Optional.of(JIRA_ACCOUNT));
        given(jira.issueLinkType(JIRA_ACCOUNT, "Duplicate")).willReturn(Optional.of("Duplicate"));
        doThrow(new JiraUnavailableException(503))
                .when(jira)
                .linkIssues(JIRA_ACCOUNT, "Duplicate", ISSUE_KEY, OTHER_KEY);
        doThrow(new IllegalStateException("secret-db-detail for customer@acme.test"))
                .when(recorder)
                .record(any(), any(), any(), any());

        assertThatThrownBy(() -> service().confirmDuplicate(ISSUE_KEY, OTHER_KEY))
                .isInstanceOfSatisfying(IssueAssistActionException.class, e -> {
                    assertThat(e.getFailure()).isEqualTo(Failure.JIRA_UNAVAILABLE);
                    assertThat(e.getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
                    assertThat(e.getCode()).isEqualTo("MSG06");
                    assertThat(e.getIssueKey()).isEqualTo(ISSUE_KEY);
                    assertThat(e.getCause()).isNull();
                });

        assertThat(output)
                .contains(ISSUE_KEY)
                .contains("JIRA_UNAVAILABLE")
                .contains("IllegalStateException")
                .doesNotContain(secretSummary)
                .doesNotContain("secret-token")
                .doesNotContain("secret-db-detail")
                .doesNotContain("customer@acme.test");
        verifyNoInteractions(ports, notifier);
    }

    @Test
    void linksOnceAndRefusesTheSecondConfirm_E81_AC_020_1() {
        SuggestionResult pending = issueRow(ISSUE_KEY, SUMMARY, null);
        SuggestionResult confirmed = issueRow(ISSUE_KEY, SUMMARY, "CONFIRMED");
        given(suggestionResultRepository.findByJiraIssueKey(ISSUE_KEY))
                .willReturn(Optional.of(pending), Optional.of(confirmed));
        given(serviceAccount.current()).willReturn(Optional.of(JIRA_ACCOUNT));
        given(jira.issueLinkType(JIRA_ACCOUNT, "Duplicate")).willReturn(Optional.of("Duplicate"));

        IssueAssistActionsImpl actions = service();
        actions.confirmDuplicate(ISSUE_KEY, OTHER_KEY);
        assertAlreadyDecided(() -> actions.confirmDuplicate(ISSUE_KEY, OTHER_KEY));

        verify(jira, times(1)).issueLinkType(JIRA_ACCOUNT, "Duplicate");
        verify(jira, times(1)).linkIssues(JIRA_ACCOUNT, "Duplicate", ISSUE_KEY, OTHER_KEY);
        verify(recorder, times(1)).record(any(), any(), any(), any());
        verifyNoInteractions(ports, notifier);
    }

    @Test
    void refusesEveryDecisionMadeWhileTheLinkIsBeingCreated_BUG_582() {
        givenIssueRow(ISSUE_KEY, SUMMARY, null);
        given(serviceAccount.current()).willReturn(Optional.of(JIRA_ACCOUNT));
        given(jira.issueLinkType(JIRA_ACCOUNT, "Duplicate")).willReturn(Optional.of("Duplicate"));
        given(suggestionResultRepository.claimDuplicateDecision(any(), eq(NOW), eq(NOW.plusSeconds(300))))
                .willReturn(1, 0);
        IssueAssistActionsImpl actions = service();
        doAnswer(linking -> {
                    // Two colleagues press the other button and the same button before Jira answers.
                    assertAlreadyDecided(() -> actions.dismissDuplicate(ISSUE_KEY));
                    assertAlreadyDecided(() -> actions.confirmDuplicate(ISSUE_KEY, OTHER_KEY));
                    verify(suggestionResultRepository, never()).releaseDuplicateClaim(any());
                    return null;
                })
                .when(jira)
                .linkIssues(JIRA_ACCOUNT, "Duplicate", ISSUE_KEY, OTHER_KEY);

        actions.confirmDuplicate(ISSUE_KEY, OTHER_KEY);

        verify(jira, times(1)).linkIssues(any(), any(), any(), any());
        verify(recorder, times(1)).record(any(), any(), any(), any());
        verify(suggestionResultRepository, times(1)).releaseDuplicateClaim(any());
        verifyNoInteractions(ports, notifier);
    }

    @Test
    void freesTheDecisionWhenJiraRefusesTheLink_BUG_582() {
        givenIssueRow(ISSUE_KEY, SUMMARY, null);
        given(serviceAccount.current()).willReturn(Optional.of(JIRA_ACCOUNT));
        given(jira.issueLinkType(JIRA_ACCOUNT, "Duplicate")).willThrow(new JiraRejectedException(403));
        doThrow(new IllegalStateException("database down"))
                .when(suggestionResultRepository)
                .releaseDuplicateClaim(any());

        // A claim that cannot be freed runs out by itself, so the caller still gets Jira's answer.
        assertThatThrownBy(() -> service().confirmDuplicate(ISSUE_KEY, OTHER_KEY))
                .isInstanceOfSatisfying(IssueAssistActionException.class, e -> assertThat(e.getFailure())
                        .isEqualTo(Failure.JIRA_REFUSED));

        verify(suggestionResultRepository).releaseDuplicateClaim(any());
    }

    @Test
    void throwsNotFoundForUnknownIssueKeyWithoutCallingJira_AC_020_1() {
        given(suggestionResultRepository.findByJiraIssueKey("ITSUP-404")).willReturn(Optional.empty());

        assertThatThrownBy(() -> service().confirmDuplicate("ITSUP-404", OTHER_KEY))
                .isInstanceOfSatisfying(IssueAssistActionException.class, e -> {
                    assertThat(e.getFailure()).isEqualTo(Failure.NOT_FOUND);
                    assertThat(e.getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
                    assertThat(e.getCode()).isEqualTo("MSG04");
                    assertThat(e.getIssueKey()).isEqualTo("ITSUP-404");
                    assertThat(e.getCause()).isNull();
                });

        verifyNoInteractions(serviceAccount, jira, ports, recorder, notifier);
    }

    static Stream<Arguments> invalidKeyPairs() {
        String tooLong = "ITSUP-" + "1".repeat(50);
        Stream<Arguments> sameKey = Stream.of(Arguments.of(ISSUE_KEY, ISSUE_KEY));
        Stream<Arguments> badOtherKeys = Stream.of(
                        null, "", "   ", "itsup-5", "BAD", "A-1", "123-45", "ITSUP-abc", "ITSUP-", " ITSUP-5 ", tooLong)
                .map(bad -> Arguments.of(ISSUE_KEY, bad));
        Stream<Arguments> badIssueKeys = Stream.of(
                        null, "", "   ", "itsup-12", "BAD", "A-1", "123-45", "ITSUP-abc", "ITSUP-", " ITSUP-12 ")
                .map(bad -> Arguments.of(bad, OTHER_KEY));
        return Stream.of(sameKey, badOtherKeys, badIssueKeys).flatMap(stream -> stream);
    }

    @ParameterizedTest
    @MethodSource("invalidKeyPairs")
    void rejectsTheSameNullBlankMalformedOrTooLongKeysWithoutCallingRepositoryOrJira_E82_AC_020_1(
            String issueKey, String duplicateOfKey) {
        assertThatThrownBy(() -> service().confirmDuplicate(issueKey, duplicateOfKey))
                .isInstanceOf(IllegalArgumentException.class);

        verifyNoInteractions(suggestionResultRepository, serviceAccount, jira, ports, recorder, notifier);
    }

    @Test
    void logsOnlyIssueKeysReasonCodesAndStatusNeverSummaryOrToken_AC_021_7(CapturedOutput output) {
        String secretSummary = "Confidential payroll outage";
        givenIssueRow(ISSUE_KEY, secretSummary, null);
        given(serviceAccount.current()).willReturn(Optional.of(JIRA_ACCOUNT));
        given(jira.issueLinkType(JIRA_ACCOUNT, "Duplicate")).willReturn(Optional.of("Duplicate"));
        doThrow(new JiraRejectedException(403)).when(jira).linkIssues(JIRA_ACCOUNT, "Duplicate", ISSUE_KEY, OTHER_KEY);

        assertThatThrownBy(() -> service().confirmDuplicate(ISSUE_KEY, OTHER_KEY))
                .isInstanceOf(IssueAssistActionException.class);

        assertThat(output)
                .contains(ISSUE_KEY)
                .contains("JIRA_REFUSED_403")
                .contains("403")
                .doesNotContain(secretSummary)
                .doesNotContain("secret-token");
    }

    @Test
    void isNotTransactionalSoJiraLinkCallsRunOutsideDatabaseTransactions_AC_020_1() throws Exception {
        Method confirmDuplicate =
                IssueAssistActionsImpl.class.getMethod("confirmDuplicate", String.class, String.class);

        assertThat(IssueAssistActionsImpl.class.isAnnotationPresent(Transactional.class))
                .isFalse();
        assertThat(confirmDuplicate.isAnnotationPresent(Transactional.class)).isFalse();
    }

    private static void assertAlreadyDecided(ThrowingCallable decision) {
        assertThatThrownBy(decision).isInstanceOfSatisfying(IssueAssistActionException.class, e -> {
            assertThat(e.getFailure()).isEqualTo(Failure.ALREADY_DECIDED);
            assertThat(e.getStatus()).isEqualTo(HttpStatus.CONFLICT);
            assertThat(e.getCode()).isEqualTo("MSG06");
        });
    }

    private void givenIssueRow(String issueKey, String summary, String duplicateDecision) {
        SuggestionResult row = issueRow(issueKey, summary, duplicateDecision);
        given(suggestionResultRepository.findByJiraIssueKey(issueKey)).willReturn(Optional.of(row));
    }

    private SuggestionResult issueRow(String issueKey, String summary, String duplicateDecision) {
        SuggestionResult row = mock(SuggestionResult.class);
        lenient().when(row.getProjectId()).thenReturn(PROJECT_ID);
        lenient().when(row.getJiraIssueKey()).thenReturn(issueKey);
        lenient().when(row.getIssueSummary()).thenReturn(summary);
        lenient().when(row.getDuplicateDecision()).thenReturn(duplicateDecision);
        return row;
    }

    private IssueAssistActionsImpl service() {
        return new IssueAssistActionsImpl(
                suggestionResultRepository, serviceAccount, jira, ports, recorder, notifier, FIXED_CLOCK);
    }
}
