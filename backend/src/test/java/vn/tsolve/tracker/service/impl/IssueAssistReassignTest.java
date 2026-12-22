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
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.lang.reflect.Method;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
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
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import vn.tsolve.tracker.client.TicketTrackerClient;
import vn.tsolve.tracker.dto.ActorType;
import vn.tsolve.tracker.dto.IssueNotice;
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
class IssueAssistReassignTest {

    private static final UUID PROJECT_ID = UUID.fromString("5b0e7a1c-3f2d-4e8b-9c11-2a7d4f6e8b01");
    private static final UUID OLD_RESOLVER = UUID.fromString("11111111-2222-3333-4444-555555555555");
    private static final UUID NEW_RESOLVER = UUID.fromString("66666666-7777-8888-9999-aaaaaaaaaaaa");
    private static final UUID NON_RESOLVER = UUID.fromString("77777777-8888-9999-aaaa-bbbbbbbbbbbb");
    private static final UUID PM_ID = UUID.fromString("bbbbbbbb-cccc-dddd-eeee-ffffffffffff");
    private static final UUID OTHER_PM_ID = UUID.fromString("cccccccc-dddd-eeee-ffff-000000000000");
    private static final String ISSUE_KEY = "ITSUP-12";
    private static final String SUMMARY = "VPN drops every hour";
    private static final IssueNotice NOTICE = new IssueNotice(ISSUE_KEY, SUMMARY, "ITSUP");
    private static final JiraAccount JIRA_ACCOUNT =
            new JiraAccount("https://acme.atlassian.net", "1324a887-45db-1bf4-1e99-ef0ff456d421", "secret-token");
    private static final Instant NOW = Instant.parse("2026-12-10T10:15:00Z");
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
    void reassignsInJiraAndRecordsReassignedWithPmOldAndNewResolver_AC_021_3() {
        givenIssueRow(ISSUE_KEY, SUMMARY, OLD_RESOLVER);
        given(ports.projectManagers(PROJECT_ID)).willReturn(Set.of(PM_ID));
        given(ports.resolvers(PROJECT_ID)).willReturn(Set.of(OLD_RESOLVER, NEW_RESOLVER));
        given(serviceAccount.current()).willReturn(Optional.of(JIRA_ACCOUNT));
        given(ports.jiraAccountId(NEW_RESOLVER)).willReturn(Optional.of("jira-acc-new"));

        service().reassign(ISSUE_KEY, PM_ID, NEW_RESOLVER);

        InOrder order = inOrder(jira, recorder);
        order.verify(jira).assign(JIRA_ACCOUNT, ISSUE_KEY, "jira-acc-new");
        order.verify(recorder)
                .record(
                        ISSUE_KEY,
                        null,
                        NEW_RESOLVER,
                        List.of(new TimelineEvent(
                                TimelineEventType.REASSIGNED,
                                NOW,
                                ActorType.ACCOUNT,
                                PM_ID,
                                NEW_RESOLVER,
                                OLD_RESOLVER,
                                null,
                                null,
                                null)));
        verifyNoInteractions(notifier);
    }

    @Test
    void reassignsWhenIssueHadNoPreviousResolver_AC_021_3() {
        givenIssueRow(ISSUE_KEY, SUMMARY, null);
        given(ports.projectManagers(PROJECT_ID)).willReturn(Set.of(PM_ID));
        given(ports.resolvers(PROJECT_ID)).willReturn(Set.of(NEW_RESOLVER));
        given(serviceAccount.current()).willReturn(Optional.of(JIRA_ACCOUNT));
        given(ports.jiraAccountId(NEW_RESOLVER)).willReturn(Optional.of("jira-acc-new"));

        service().reassign(ISSUE_KEY, PM_ID, NEW_RESOLVER);

        verify(jira).assign(JIRA_ACCOUNT, ISSUE_KEY, "jira-acc-new");
        verify(recorder)
                .record(
                        ISSUE_KEY,
                        null,
                        NEW_RESOLVER,
                        List.of(new TimelineEvent(
                                TimelineEventType.REASSIGNED,
                                NOW,
                                ActorType.ACCOUNT,
                                PM_ID,
                                NEW_RESOLVER,
                                null,
                                null,
                                null,
                                null)));
        verifyNoInteractions(notifier);
    }

    static Stream<Arguments> refusedReassignments() {
        return Stream.of(
                // caller is not a Project Manager of the issue's project
                Arguments.of(Set.of(OTHER_PM_ID), null, NEW_RESOLVER),
                Arguments.of(null, null, NEW_RESOLVER),
                // target is not a Resolver of the issue's project
                Arguments.of(Set.of(PM_ID), Set.of(OLD_RESOLVER), NON_RESOLVER),
                Arguments.of(Set.of(PM_ID), null, NEW_RESOLVER));
    }

    @ParameterizedTest
    @MethodSource("refusedReassignments")
    void refusesWhenCallerIsNotProjectManagerOrTargetIsNotResolverOfIssueProject_E74_AC_021_4(
            Set<UUID> managers, Set<UUID> resolvers, UUID target) {
        givenIssueRow(ISSUE_KEY, SUMMARY, OLD_RESOLVER);
        given(ports.projectManagers(PROJECT_ID)).willReturn(managers);
        lenient().when(ports.resolvers(PROJECT_ID)).thenReturn(resolvers);

        assertThatThrownBy(() -> service().reassign(ISSUE_KEY, PM_ID, target))
                .isInstanceOfSatisfying(IssueAssistActionException.class, e -> {
                    assertThat(e.getFailure()).isEqualTo(Failure.REFUSED);
                    assertThat(e.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
                    assertThat(e.getCode()).isEqualTo("MSG08");
                    assertThat(e.getIssueKey()).isEqualTo(ISSUE_KEY);
                    assertThat(e.getCause()).isNull();
                });

        verifyNoInteractions(serviceAccount, jira, recorder, notifier);
    }

    @ParameterizedTest
    @ValueSource(ints = {403, 400})
    void keepsResolverRecordsActionFailedAndTellsManagersWhenJiraRefusesAssign_AC_021_5(int status) {
        givenIssueRow(ISSUE_KEY, SUMMARY, OLD_RESOLVER);
        given(ports.projectManagers(PROJECT_ID)).willReturn(Set.of(PM_ID, OTHER_PM_ID));
        given(ports.resolvers(PROJECT_ID)).willReturn(Set.of(NEW_RESOLVER));
        given(serviceAccount.current()).willReturn(Optional.of(JIRA_ACCOUNT));
        given(ports.jiraAccountId(NEW_RESOLVER)).willReturn(Optional.of("jira-acc-new"));
        doThrow(new JiraRejectedException(status)).when(jira).assign(JIRA_ACCOUNT, ISSUE_KEY, "jira-acc-new");

        service().reassign(ISSUE_KEY, PM_ID, NEW_RESOLVER);

        InOrder order = inOrder(jira, recorder, notifier);
        order.verify(jira).assign(JIRA_ACCOUNT, ISSUE_KEY, "jira-acc-new");
        order.verify(recorder)
                .record(
                        ISSUE_KEY,
                        null,
                        NEW_RESOLVER,
                        List.of(
                                new TimelineEvent(
                                        TimelineEventType.REASSIGNED,
                                        NOW,
                                        ActorType.ACCOUNT,
                                        PM_ID,
                                        NEW_RESOLVER,
                                        OLD_RESOLVER,
                                        null,
                                        null,
                                        null),
                                new TimelineEvent(
                                        TimelineEventType.ACTION_FAILED,
                                        NOW,
                                        ActorType.SYSTEM,
                                        null,
                                        null,
                                        null,
                                        "ASSIGNEE_REFUSED",
                                        null,
                                        null)));
        order.verify(notifier)
                .actionFailed(NOTICE, Set.of(PM_ID, OTHER_PM_ID), IssueAssistReasons.text("ASSIGNEE_REFUSED"), null);
        verify(notifier, never()).handedOver(any(), any(), any());
        verify(notifier, never()).handedOver(any(), any(), any(), any());
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            nullValues = "NULL",
            value = {"NULL", "' '"})
    void keepsResolverRecordsActionFailedAndTellsManagersWhenTargetHasNoJiraAccount_AC_021_5(String jiraAccountId) {
        givenIssueRow(ISSUE_KEY, SUMMARY, OLD_RESOLVER);
        given(ports.projectManagers(PROJECT_ID)).willReturn(Set.of(PM_ID));
        given(ports.resolvers(PROJECT_ID)).willReturn(Set.of(NEW_RESOLVER));
        given(serviceAccount.current()).willReturn(Optional.of(JIRA_ACCOUNT));
        given(ports.jiraAccountId(NEW_RESOLVER)).willReturn(Optional.ofNullable(jiraAccountId));

        service().reassign(ISSUE_KEY, PM_ID, NEW_RESOLVER);

        verifyNoInteractions(jira);
        InOrder order = inOrder(recorder, notifier);
        order.verify(recorder)
                .record(
                        ISSUE_KEY,
                        null,
                        NEW_RESOLVER,
                        List.of(
                                new TimelineEvent(
                                        TimelineEventType.REASSIGNED,
                                        NOW,
                                        ActorType.ACCOUNT,
                                        PM_ID,
                                        NEW_RESOLVER,
                                        OLD_RESOLVER,
                                        null,
                                        null,
                                        null),
                                new TimelineEvent(
                                        TimelineEventType.ACTION_FAILED,
                                        NOW,
                                        ActorType.SYSTEM,
                                        null,
                                        null,
                                        null,
                                        "RESOLVER_NOT_LINKED",
                                        null,
                                        null)));
        order.verify(notifier)
                .actionFailed(NOTICE, Set.of(PM_ID), IssueAssistReasons.text("RESOLVER_NOT_LINKED"), null);
        verify(notifier, never()).handedOver(any(), any(), any());
        verify(notifier, never()).handedOver(any(), any(), any(), any());
    }

    @ParameterizedTest
    @ValueSource(ints = {503, 0})
    void throwsJiraUnavailableAndRecordsNothingWhenJiraAssignUnavailable_AC_021_5(int status) {
        givenIssueRow(ISSUE_KEY, SUMMARY, OLD_RESOLVER);
        given(ports.projectManagers(PROJECT_ID)).willReturn(Set.of(PM_ID));
        given(ports.resolvers(PROJECT_ID)).willReturn(Set.of(NEW_RESOLVER));
        given(serviceAccount.current()).willReturn(Optional.of(JIRA_ACCOUNT));
        given(ports.jiraAccountId(NEW_RESOLVER)).willReturn(Optional.of("jira-acc-new"));
        doThrow(new JiraUnavailableException(status)).when(jira).assign(JIRA_ACCOUNT, ISSUE_KEY, "jira-acc-new");

        assertThatThrownBy(() -> service().reassign(ISSUE_KEY, PM_ID, NEW_RESOLVER))
                .isInstanceOfSatisfying(IssueAssistActionException.class, e -> {
                    assertThat(e.getFailure()).isEqualTo(Failure.JIRA_UNAVAILABLE);
                    assertThat(e.getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
                    assertThat(e.getCode()).isEqualTo("MSG06");
                    assertThat(e.getIssueKey()).isEqualTo(ISSUE_KEY);
                    assertThat(e.getCause()).isNull();
                });

        verifyNoInteractions(recorder, notifier);
    }

    @Test
    void throwsJiraUnavailableAndRecordsNothingWhenNoJiraServiceAccount_AC_021_5() {
        givenIssueRow(ISSUE_KEY, SUMMARY, OLD_RESOLVER);
        given(ports.projectManagers(PROJECT_ID)).willReturn(Set.of(PM_ID));
        given(ports.resolvers(PROJECT_ID)).willReturn(Set.of(NEW_RESOLVER));
        given(serviceAccount.current()).willReturn(Optional.empty());

        assertThatThrownBy(() -> service().reassign(ISSUE_KEY, PM_ID, NEW_RESOLVER))
                .isInstanceOfSatisfying(IssueAssistActionException.class, e -> {
                    assertThat(e.getFailure()).isEqualTo(Failure.JIRA_UNAVAILABLE);
                    assertThat(e.getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
                    assertThat(e.getCode()).isEqualTo("MSG06");
                    assertThat(e.getIssueKey()).isEqualTo(ISSUE_KEY);
                    assertThat(e.getCause()).isNull();
                });

        verifyNoInteractions(jira, recorder, notifier);
    }

    @Test
    void throwsNotFoundForUnknownIssueKeyWithoutCallingJira_E75_AC_021_3() {
        given(suggestionResultRepository.findByJiraIssueKey("ITSUP-404")).willReturn(Optional.empty());

        assertThatThrownBy(() -> service().reassign("ITSUP-404", PM_ID, NEW_RESOLVER))
                .isInstanceOfSatisfying(IssueAssistActionException.class, e -> {
                    assertThat(e.getFailure()).isEqualTo(Failure.NOT_FOUND);
                    assertThat(e.getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
                    assertThat(e.getCode()).isEqualTo("MSG04");
                    assertThat(e.getIssueKey()).isEqualTo("ITSUP-404");
                    assertThat(e.getCause()).isNull();
                });

        verifyNoInteractions(serviceAccount, jira, ports, recorder, notifier);
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            nullValues = "NULL",
            value = {
                "'   ' | ITSUP-12 | ITSUP-12 | ITSUP",
                "NULL  | ITSUP-12 | ITSUP-12 | ITSUP",
                "Printer jam | NODASH | Printer jam | NULL"
            })
    void fallsBackToIssueKeyForNoticeTitleAndNoProjectWhenSummaryIsBlankOrKeyHasNoDash_AC_021_5(
            String summary, String issueKey, String title, String project) {
        givenIssueRow(issueKey, summary, OLD_RESOLVER);
        given(ports.projectManagers(PROJECT_ID)).willReturn(Set.of(PM_ID));
        given(ports.resolvers(PROJECT_ID)).willReturn(Set.of(NEW_RESOLVER));
        given(serviceAccount.current()).willReturn(Optional.of(JIRA_ACCOUNT));
        given(ports.jiraAccountId(NEW_RESOLVER)).willReturn(Optional.empty());

        service().reassign(issueKey, PM_ID, NEW_RESOLVER);

        verify(notifier)
                .actionFailed(
                        new IssueNotice(issueKey, title, project),
                        Set.of(PM_ID),
                        IssueAssistReasons.text("RESOLVER_NOT_LINKED"),
                        null);
    }

    @Test
    void rejectsMissingArgumentsWithoutTouchingRepositoryOrJira_AC_021_3() {
        assertThatThrownBy(() -> service().reassign(null, PM_ID, NEW_RESOLVER))
                .isInstanceOf(IllegalArgumentException.class);
        // The public constructor (the one Spring uses) applies the same checks.
        assertThatThrownBy(() -> new IssueAssistActionsImpl(
                                suggestionResultRepository, serviceAccount, jira, ports, recorder, notifier)
                        .reassign(ISSUE_KEY, null, NEW_RESOLVER))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service().reassign("   ", PM_ID, NEW_RESOLVER))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service().reassign(ISSUE_KEY, null, NEW_RESOLVER))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service().reassign(ISSUE_KEY, PM_ID, null))
                .isInstanceOf(IllegalArgumentException.class);

        verifyNoInteractions(suggestionResultRepository, serviceAccount, jira, ports, recorder, notifier);
    }

    @Test
    void logsOnlyIdsKeysReasonCodesAndStatusNeverSummaryOrJiraAccount_AC_021_7(CapturedOutput output) {
        String secretSummary = "Confidential payroll outage";
        String secretJiraAccount = "712020:secret-jira-user";
        givenIssueRow(ISSUE_KEY, secretSummary, OLD_RESOLVER);
        given(ports.projectManagers(PROJECT_ID)).willReturn(Set.of(PM_ID));
        given(ports.resolvers(PROJECT_ID)).willReturn(Set.of(NEW_RESOLVER));
        given(serviceAccount.current()).willReturn(Optional.of(JIRA_ACCOUNT));
        given(ports.jiraAccountId(NEW_RESOLVER)).willReturn(Optional.of(secretJiraAccount));
        doThrow(new JiraRejectedException(403)).when(jira).assign(JIRA_ACCOUNT, ISSUE_KEY, secretJiraAccount);

        service().reassign(ISSUE_KEY, PM_ID, NEW_RESOLVER);

        assertThat(output)
                .contains(ISSUE_KEY)
                .contains("403")
                .doesNotContain(secretSummary)
                .doesNotContain(secretJiraAccount)
                .doesNotContain("secret-token");
    }

    @Test
    void isNotTransactionalSoJiraAssignRunsOutsideDatabaseTransactions_AC_021_3() throws Exception {
        Method reassign = IssueAssistActionsImpl.class.getMethod("reassign", String.class, UUID.class, UUID.class);

        assertThat(IssueAssistActionsImpl.class.isAnnotationPresent(Transactional.class))
                .isFalse();
        assertThat(reassign.isAnnotationPresent(Transactional.class)).isFalse();
    }

    private void givenIssueRow(String issueKey, String summary, UUID previousResolverId) {
        SuggestionResult row = mock(SuggestionResult.class);
        lenient().when(row.getProjectId()).thenReturn(PROJECT_ID);
        lenient().when(row.getJiraIssueKey()).thenReturn(issueKey);
        lenient().when(row.getIssueSummary()).thenReturn(summary);
        lenient().when(row.getResolverId()).thenReturn(previousResolverId);
        given(suggestionResultRepository.findByJiraIssueKey(issueKey)).willReturn(Optional.of(row));
    }

    private IssueAssistActionsImpl service() {
        return new IssueAssistActionsImpl(
                suggestionResultRepository, serviceAccount, jira, ports, recorder, notifier, FIXED_CLOCK);
    }
}
