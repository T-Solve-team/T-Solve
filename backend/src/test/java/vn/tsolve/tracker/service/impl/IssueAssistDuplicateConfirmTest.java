package vn.tsolve.tracker.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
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

    @ParameterizedTest
    @ValueSource(ints = {403, 404, 400, 401})
    void throwsJiraRefusedAndRecordsStatusReasonWhenLinkRefused_E80_AC_020_3(int status) {
        givenIssueRow(ISSUE_KEY, SUMMARY, null);
        given(serviceAccount.current()).willReturn(Optional.of(JIRA_ACCOUNT));
        given(jira.issueLinkType(JIRA_ACCOUNT, "Duplicate")).willReturn(Optional.of("Duplicate"));
        doThrow(new JiraRejectedException(status))
                .when(jira)
                .linkIssues(JIRA_ACCOUNT, "Duplicate", ISSUE_KEY, OTHER_KEY);

        assertThatThrownBy(() -> service().confirmDuplicate(ISSUE_KEY, OTHER_KEY))
                .isInstanceOfSatisfying(IssueAssistActionException.class, e -> {
                    assertThat(e.getFailure()).isEqualTo(Failure.JIRA_REFUSED);
                    assertThat(e.getStatus()).isEqualTo(HttpStatus.CONFLICT);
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
                                "JIRA_REFUSED_" + status,
                                null,
                                null)));
        verifyNoInteractions(ports, notifier);
    }

    @Test
    void throwsJiraRefusedAndRecordsStatusReasonWhenLinkTypeLookupRefused_E80_AC_020_3() {
        givenIssueRow(ISSUE_KEY, SUMMARY, null);
        given(serviceAccount.current()).willReturn(Optional.of(JIRA_ACCOUNT));
        given(jira.issueLinkType(JIRA_ACCOUNT, "Duplicate")).willThrow(new JiraRejectedException(403));

        assertThatThrownBy(() -> service().confirmDuplicate(ISSUE_KEY, OTHER_KEY))
                .isInstanceOfSatisfying(IssueAssistActionException.class, e -> {
                    assertThat(e.getFailure()).isEqualTo(Failure.JIRA_REFUSED);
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
                                "JIRA_REFUSED_403",
                                null,
                                null)));
        verifyNoInteractions(ports, notifier);
    }

    @ParameterizedTest
    @ValueSource(ints = {503, 500, 429, 0})
    void throwsJiraUnavailableAndRecordsReasonWhenLinkUnavailable_AC_020_3(int status) {
        givenIssueRow(ISSUE_KEY, SUMMARY, null);
        given(serviceAccount.current()).willReturn(Optional.of(JIRA_ACCOUNT));
        given(jira.issueLinkType(JIRA_ACCOUNT, "Duplicate")).willReturn(Optional.of("Duplicate"));
        doThrow(new JiraUnavailableException(status))
                .when(jira)
                .linkIssues(JIRA_ACCOUNT, "Duplicate", ISSUE_KEY, OTHER_KEY);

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
                                "JIRA_UNAVAILABLE",
                                null,
                                null)));
        verifyNoInteractions(ports, notifier);
    }

    @Test
    void throwsJiraUnavailableAndRecordsReasonWhenLinkTypeLookupUnavailable_AC_020_3() {
        givenIssueRow(ISSUE_KEY, SUMMARY, null);
        given(serviceAccount.current()).willReturn(Optional.of(JIRA_ACCOUNT));
        given(jira.issueLinkType(JIRA_ACCOUNT, "Duplicate")).willThrow(new JiraUnavailableException(503));

        assertThatThrownBy(() -> service().confirmDuplicate(ISSUE_KEY, OTHER_KEY))
                .isInstanceOfSatisfying(IssueAssistActionException.class, e -> {
                    assertThat(e.getFailure()).isEqualTo(Failure.JIRA_UNAVAILABLE);
                    assertThat(e.getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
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
                                "JIRA_UNAVAILABLE",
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
    void linksOnceAndSkipsJiraOnSecondConfirmWhenAlreadyConfirmed_E81_AC_020_1() {
        SuggestionResult pending = issueRow(ISSUE_KEY, SUMMARY, null);
        SuggestionResult confirmed = issueRow(ISSUE_KEY, SUMMARY, "CONFIRMED");
        given(suggestionResultRepository.findByJiraIssueKey(ISSUE_KEY))
                .willReturn(Optional.of(pending), Optional.of(confirmed));
        given(serviceAccount.current()).willReturn(Optional.of(JIRA_ACCOUNT));
        given(jira.issueLinkType(JIRA_ACCOUNT, "Duplicate")).willReturn(Optional.of("Duplicate"));

        IssueAssistActionsImpl actions = service();
        actions.confirmDuplicate(ISSUE_KEY, OTHER_KEY);
        actions.confirmDuplicate(ISSUE_KEY, OTHER_KEY);

        verify(jira, times(1)).issueLinkType(JIRA_ACCOUNT, "Duplicate");
        verify(jira, times(1)).linkIssues(JIRA_ACCOUNT, "Duplicate", ISSUE_KEY, OTHER_KEY);
        verify(recorder, times(1)).record(any(), any(), any(), any());
        verifyNoInteractions(ports, notifier);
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

    @Test
    void rejectsSameIssueKeyWithoutCallingRepositoryOrJira_E82_AC_020_1() {
        assertThatThrownBy(() -> service().confirmDuplicate(ISSUE_KEY, ISSUE_KEY))
                .isInstanceOf(IllegalArgumentException.class);

        verifyNoInteractions(suggestionResultRepository, serviceAccount, jira, ports, recorder, notifier);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   ", "itsup-5", "BAD", "A-1", "123-45", "ITSUP-abc", "ITSUP-", " ITSUP-5 "})
    void rejectsNullBlankOrMalformedDuplicateOfKeyWithoutCallingJira_E82_AC_020_1(String badOtherKey) {
        assertThatThrownBy(() -> service().confirmDuplicate(ISSUE_KEY, badOtherKey))
                .isInstanceOf(IllegalArgumentException.class);

        verifyNoInteractions(suggestionResultRepository, serviceAccount, jira, ports, recorder, notifier);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   ", "itsup-12", "BAD", "A-1", "123-45", "ITSUP-abc", "ITSUP-", " ITSUP-12 "})
    void rejectsNullBlankOrMalformedIssueKeyWithoutCallingJira_E82_AC_020_1(String badIssueKey) {
        assertThatThrownBy(() -> service().confirmDuplicate(badIssueKey, OTHER_KEY))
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
