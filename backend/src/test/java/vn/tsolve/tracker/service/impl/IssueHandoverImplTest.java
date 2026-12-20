package vn.tsolve.tracker.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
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
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.transaction.annotation.Transactional;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.identity.dto.LinkedAccount;
import vn.tsolve.identity.service.JiraAccountLinkLookup;
import vn.tsolve.tracker.client.TicketTrackerClient;
import vn.tsolve.tracker.dto.ActorType;
import vn.tsolve.tracker.dto.HandoverResult;
import vn.tsolve.tracker.dto.IssueNotice;
import vn.tsolve.tracker.dto.IssueOutcome;
import vn.tsolve.tracker.dto.JiraAccount;
import vn.tsolve.tracker.dto.Recommendation;
import vn.tsolve.tracker.dto.TimelineEvent;
import vn.tsolve.tracker.dto.TimelineEventType;
import vn.tsolve.tracker.dto.TrackerIssueState;
import vn.tsolve.tracker.entity.SuggestionResult;
import vn.tsolve.tracker.exception.JiraRejectedException;
import vn.tsolve.tracker.exception.JiraUnavailableException;
import vn.tsolve.tracker.repository.SuggestionResultRepository;
import vn.tsolve.tracker.service.IssueAssistNotifier;
import vn.tsolve.tracker.service.IssueAssistRecorder;
import vn.tsolve.tracker.service.JiraServiceAccount;

@ExtendWith({MockitoExtension.class, OutputCaptureExtension.class})
class IssueHandoverImplTest {

    private static final UUID SUGGESTION_ID = UUID.fromString("0c9f3e52-6a41-4d7b-8e2f-91b3c5d7a640");
    private static final UUID PROJECT_ID = UUID.fromString("5b0e7a1c-3f2d-4e8b-9c11-2a7d4f6e8b01");
    private static final UUID RESOLVER_A = UUID.fromString("11111111-2222-3333-4444-555555555555");
    private static final UUID RESOLVER_B = UUID.fromString("66666666-7777-8888-9999-aaaaaaaaaaaa");
    private static final UUID PM_ID = UUID.fromString("bbbbbbbb-cccc-dddd-eeee-ffffffffffff");
    private static final String ISSUE_KEY = "ITSUP-12";
    private static final String SUMMARY = "VPN drops every hour";
    private static final IssueNotice NOTICE = new IssueNotice(ISSUE_KEY, SUMMARY, "ITSUP");
    private static final JiraAccount JIRA_ACCOUNT =
            new JiraAccount("https://acme.atlassian.net", "1324a887-45db-1bf4-1e99-ef0ff456d421", "secret-token");
    private static final Instant NOW = Instant.parse("2026-12-10T09:30:00Z");
    private static final Clock FIXED_CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    @Mock
    private SuggestionResultRepository suggestionResultRepository;

    @Mock
    private JiraServiceAccount serviceAccount;

    @Mock
    private TicketTrackerClient jira;

    @Mock
    private JiraAccountLinkLookup jiraAccountLinks;

    @Mock
    private IssueAssistPorts ports;

    @Mock
    private IssueAssistRecorder recorder;

    @Mock
    private IssueAssistNotifier notifier;

    @Mock
    private ResolverRecommender recommender;

    @Test
    void keepsCurrentAssigneeRecordsHandedOverAndTellsLinkedResolver_AC_021_1() {
        givenIssueRow(ISSUE_KEY, SUMMARY);
        given(serviceAccount.current()).willReturn(Optional.of(JIRA_ACCOUNT));
        given(jira.issueState(JIRA_ACCOUNT, ISSUE_KEY))
                .willReturn(
                        new TrackerIssueState("indeterminate", "Medium", "jira-acc-a", "rep-1", "ITSUP", "software"));
        given(jiraAccountLinks.find("jira-acc-a"))
                .willReturn(Optional.of(new LinkedAccount(
                        new TSolveUser(RESOLVER_A, "alice@acme.test", "Alice Nguyen", Set.of(Role.EMPLOYEE)), NOW)));

        HandoverResult result = service().handOver(ISSUE_KEY, IssueOutcome.HANDED_TO_PERSON, "REPORTER_COMMENTED");

        assertThat(result).isEqualTo(new HandoverResult(HandoverResult.Status.KEPT_ASSIGNEE, RESOLVER_A, null));
        verify(jira, never()).assign(any(), any(), any());
        InOrder order = inOrder(jira, recorder, notifier);
        order.verify(jira).issueState(JIRA_ACCOUNT, ISSUE_KEY);
        order.verify(recorder)
                .record(
                        ISSUE_KEY,
                        IssueOutcome.HANDED_TO_PERSON,
                        RESOLVER_A,
                        List.of(new TimelineEvent(
                                TimelineEventType.HANDED_OVER,
                                NOW,
                                ActorType.SYSTEM,
                                null,
                                RESOLVER_A,
                                null,
                                null,
                                null,
                                "handover:REPORTER_COMMENTED")));
        order.verify(notifier)
                .handedOver(NOTICE, Set.of(RESOLVER_A), "handover:" + SUGGESTION_ID + ":REPORTER_COMMENTED");
    }

    @Test
    void keepsUnlinkedCurrentAssigneeWithReasonAndTellsNobody_E70_AC_021_1() {
        givenIssueRow(ISSUE_KEY, SUMMARY);
        given(serviceAccount.current()).willReturn(Optional.of(JIRA_ACCOUNT));
        given(jira.issueState(JIRA_ACCOUNT, ISSUE_KEY))
                .willReturn(new TrackerIssueState(
                        "indeterminate", "Medium", "jira-unlinked", "rep-1", "ITSUP", "software"));
        given(jiraAccountLinks.find("jira-unlinked")).willReturn(Optional.empty());

        HandoverResult result = service().handOver(ISSUE_KEY, IssueOutcome.HANDED_TO_PERSON, "BELOW_THRESHOLD");

        assertThat(result)
                .isEqualTo(new HandoverResult(HandoverResult.Status.KEPT_ASSIGNEE, null, "ASSIGNEE_NOT_IN_TSOLVE"));
        verify(jira, never()).assign(any(), any(), any());
        verify(recorder)
                .record(
                        ISSUE_KEY,
                        IssueOutcome.HANDED_TO_PERSON,
                        null,
                        List.of(new TimelineEvent(
                                TimelineEventType.HANDED_OVER,
                                NOW,
                                ActorType.SYSTEM,
                                null,
                                null,
                                null,
                                "ASSIGNEE_NOT_IN_TSOLVE",
                                null,
                                "handover:BELOW_THRESHOLD")));
        verifyNoInteractions(notifier);
    }

    @Test
    void assignsDefaultResolverInJiraRecordsHandedOverAndTellsDefault_AC_021_1() {
        givenIssueRow(ISSUE_KEY, SUMMARY);
        given(serviceAccount.current()).willReturn(Optional.of(JIRA_ACCOUNT));
        given(jira.issueState(JIRA_ACCOUNT, ISSUE_KEY))
                .willReturn(new TrackerIssueState("new", "Medium", null, "rep-1", "ITSUP", "service_desk"));
        given(ports.defaultResolver(PROJECT_ID)).willReturn(Optional.of(RESOLVER_A));
        given(ports.jiraAccountId(RESOLVER_A)).willReturn(Optional.of("jira-acc-a"));

        HandoverResult result = service().handOver(ISSUE_KEY, IssueOutcome.HANDED_TO_PERSON, "NEED_PERSON");

        assertThat(result).isEqualTo(new HandoverResult(HandoverResult.Status.ASSIGNED_DEFAULT, RESOLVER_A, null));
        InOrder order = inOrder(jira, recorder, notifier);
        order.verify(jira).issueState(JIRA_ACCOUNT, ISSUE_KEY);
        order.verify(jira).assign(JIRA_ACCOUNT, ISSUE_KEY, "jira-acc-a");
        order.verify(recorder)
                .record(
                        ISSUE_KEY,
                        IssueOutcome.HANDED_TO_PERSON,
                        RESOLVER_A,
                        List.of(new TimelineEvent(
                                TimelineEventType.HANDED_OVER,
                                NOW,
                                ActorType.SYSTEM,
                                null,
                                RESOLVER_A,
                                null,
                                null,
                                null,
                                "handover:NEED_PERSON")));
        order.verify(notifier).handedOver(NOTICE, Set.of(RESOLVER_A), "handover:" + SUGGESTION_ID + ":NEED_PERSON");
    }

    @Test
    void leavesUnassignedAndTellsEveryResolverOnceWhenNoDefault_AC_021_2() {
        givenIssueRow(ISSUE_KEY, SUMMARY);
        given(serviceAccount.current()).willReturn(Optional.of(JIRA_ACCOUNT));
        given(jira.issueState(JIRA_ACCOUNT, ISSUE_KEY))
                .willReturn(new TrackerIssueState("new", "Low", null, "rep-1", "ITSUP", "software"));
        given(ports.defaultResolver(PROJECT_ID)).willReturn(Optional.empty());
        given(ports.resolvers(PROJECT_ID)).willReturn(Set.of(RESOLVER_A, RESOLVER_B));

        HandoverResult result = service().handOver(ISSUE_KEY, IssueOutcome.HANDED_TO_PERSON, "BELOW_THRESHOLD");

        assertThat(result).isEqualTo(new HandoverResult(HandoverResult.Status.UNASSIGNED, null, "NO_DEFAULT_RESOLVER"));
        verify(jira, never()).assign(any(), any(), any());
        InOrder order = inOrder(recorder, notifier);
        order.verify(recorder)
                .record(
                        ISSUE_KEY,
                        IssueOutcome.HANDED_TO_PERSON,
                        null,
                        List.of(new TimelineEvent(
                                TimelineEventType.HANDED_OVER,
                                NOW,
                                ActorType.SYSTEM,
                                null,
                                null,
                                null,
                                "NO_DEFAULT_RESOLVER",
                                null,
                                "handover:BELOW_THRESHOLD")));
        order.verify(notifier)
                .handedOver(
                        NOTICE,
                        Set.of(RESOLVER_A, RESOLVER_B),
                        IssueAssistReasons.NO_DEFAULT_RESOLVER_TEXT,
                        "handover:" + SUGGESTION_ID + ":BELOW_THRESHOLD");
        verify(notifier, never()).actionFailed(any(), any(), any(), any());
    }

    @Test
    void tellsProjectManagersActionFailedWhenNoDefaultAndNoResolver_E73_AC_021_2() {
        givenIssueRow(ISSUE_KEY, SUMMARY);
        given(serviceAccount.current()).willReturn(Optional.of(JIRA_ACCOUNT));
        given(jira.issueState(JIRA_ACCOUNT, ISSUE_KEY))
                .willReturn(new TrackerIssueState("new", "Medium", null, "rep-1", "ITSUP", "software"));
        given(ports.defaultResolver(PROJECT_ID)).willReturn(Optional.empty());
        given(ports.resolvers(PROJECT_ID)).willReturn(Set.of());
        given(ports.projectManagers(PROJECT_ID)).willReturn(Set.of(PM_ID));

        HandoverResult result = service().handOver(ISSUE_KEY, IssueOutcome.HANDED_TO_PERSON, "BELOW_THRESHOLD");

        assertThat(result).isEqualTo(new HandoverResult(HandoverResult.Status.UNASSIGNED, null, "NO_RESOLVER"));
        verify(jira, never()).assign(any(), any(), any());
        verify(recorder)
                .record(
                        ISSUE_KEY,
                        IssueOutcome.HANDED_TO_PERSON,
                        null,
                        List.of(new TimelineEvent(
                                TimelineEventType.HANDED_OVER,
                                NOW,
                                ActorType.SYSTEM,
                                null,
                                null,
                                null,
                                "NO_DEFAULT_RESOLVER",
                                null,
                                "handover:BELOW_THRESHOLD")));
        verify(notifier, never()).handedOver(any(), any(), any());
        verify(notifier, never()).handedOver(any(), any(), any(), any());
        verify(notifier)
                .actionFailed(
                        NOTICE,
                        Set.of(PM_ID),
                        IssueAssistReasons.text("NO_RESOLVER"),
                        "failed:" + SUGGESTION_ID + ":NO_RESOLVER:BELOW_THRESHOLD");
    }

    @ParameterizedTest
    @ValueSource(ints = {403, 400})
    void keepsDefaultResolverRecordsActionFailedAndTellsManagersWhenJiraRefusesAssign_E71_AC_021_5(int status) {
        givenIssueRow(ISSUE_KEY, SUMMARY);
        given(serviceAccount.current()).willReturn(Optional.of(JIRA_ACCOUNT));
        given(jira.issueState(JIRA_ACCOUNT, ISSUE_KEY))
                .willReturn(new TrackerIssueState("new", "Medium", null, "rep-1", "ITSUP", "software"));
        given(ports.defaultResolver(PROJECT_ID)).willReturn(Optional.of(RESOLVER_A));
        given(ports.jiraAccountId(RESOLVER_A)).willReturn(Optional.of("jira-acc-a"));
        doThrow(new JiraRejectedException(status)).when(jira).assign(JIRA_ACCOUNT, ISSUE_KEY, "jira-acc-a");
        given(ports.projectManagers(PROJECT_ID)).willReturn(Set.of(PM_ID));

        HandoverResult result = service().handOver(ISSUE_KEY, IssueOutcome.HANDED_TO_PERSON, "CLOSE_FAILED");

        assertThat(result)
                .isEqualTo(new HandoverResult(HandoverResult.Status.ACTION_FAILED, RESOLVER_A, "ASSIGNEE_REFUSED"));
        verify(recorder)
                .record(
                        ISSUE_KEY,
                        IssueOutcome.HANDED_TO_PERSON,
                        RESOLVER_A,
                        List.of(
                                new TimelineEvent(
                                        TimelineEventType.HANDED_OVER,
                                        NOW,
                                        ActorType.SYSTEM,
                                        null,
                                        RESOLVER_A,
                                        null,
                                        null,
                                        null,
                                        "handover:CLOSE_FAILED"),
                                new TimelineEvent(
                                        TimelineEventType.ACTION_FAILED,
                                        NOW,
                                        ActorType.SYSTEM,
                                        null,
                                        null,
                                        null,
                                        "ASSIGNEE_REFUSED",
                                        null,
                                        "handover-failed:CLOSE_FAILED")));
        verify(notifier).handedOver(NOTICE, Set.of(RESOLVER_A), "handover:" + SUGGESTION_ID + ":CLOSE_FAILED");
        verify(notifier)
                .actionFailed(
                        NOTICE,
                        Set.of(PM_ID),
                        IssueAssistReasons.text("ASSIGNEE_REFUSED"),
                        "failed:" + SUGGESTION_ID + ":ASSIGNEE_REFUSED:CLOSE_FAILED");
    }

    @Test
    void keepsDefaultResolverRecordsActionFailedAndTellsManagersWhenDefaultHasNoJiraAccount_E71_AC_021_5() {
        givenIssueRow(ISSUE_KEY, SUMMARY);
        given(serviceAccount.current()).willReturn(Optional.of(JIRA_ACCOUNT));
        given(jira.issueState(JIRA_ACCOUNT, ISSUE_KEY))
                .willReturn(new TrackerIssueState("new", "Medium", null, "rep-1", "ITSUP", "software"));
        given(ports.defaultResolver(PROJECT_ID)).willReturn(Optional.of(RESOLVER_A));
        given(ports.jiraAccountId(RESOLVER_A)).willReturn(Optional.empty());
        given(ports.projectManagers(PROJECT_ID)).willReturn(Set.of(PM_ID));

        HandoverResult result = service().handOver(ISSUE_KEY, IssueOutcome.HANDED_TO_PERSON, "POSSIBLE_DUPLICATE");

        assertThat(result)
                .isEqualTo(new HandoverResult(HandoverResult.Status.ACTION_FAILED, RESOLVER_A, "RESOLVER_NOT_LINKED"));
        verify(jira, never()).assign(any(), any(), any());
        verify(recorder)
                .record(
                        ISSUE_KEY,
                        IssueOutcome.HANDED_TO_PERSON,
                        RESOLVER_A,
                        List.of(
                                new TimelineEvent(
                                        TimelineEventType.HANDED_OVER,
                                        NOW,
                                        ActorType.SYSTEM,
                                        null,
                                        RESOLVER_A,
                                        null,
                                        null,
                                        null,
                                        "handover:POSSIBLE_DUPLICATE"),
                                new TimelineEvent(
                                        TimelineEventType.ACTION_FAILED,
                                        NOW,
                                        ActorType.SYSTEM,
                                        null,
                                        null,
                                        null,
                                        "RESOLVER_NOT_LINKED",
                                        null,
                                        "handover-failed:POSSIBLE_DUPLICATE")));
        verify(notifier).handedOver(NOTICE, Set.of(RESOLVER_A), "handover:" + SUGGESTION_ID + ":POSSIBLE_DUPLICATE");
        verify(notifier)
                .actionFailed(
                        NOTICE,
                        Set.of(PM_ID),
                        IssueAssistReasons.text("RESOLVER_NOT_LINKED"),
                        "failed:" + SUGGESTION_ID + ":RESOLVER_NOT_LINKED:POSSIBLE_DUPLICATE");
    }

    @Test
    void recordsActionFailedAndTellsManagersWhenNoJiraServiceAccount_AC_021_5() {
        givenIssueRow(ISSUE_KEY, SUMMARY);
        given(serviceAccount.current()).willReturn(Optional.empty());
        given(ports.defaultResolver(PROJECT_ID)).willReturn(Optional.empty());
        given(ports.projectManagers(PROJECT_ID)).willReturn(Set.of(PM_ID));

        HandoverResult result = service().handOver(ISSUE_KEY, IssueOutcome.HANDED_TO_PERSON, "NEED_PERSON");

        assertThat(result)
                .isEqualTo(new HandoverResult(HandoverResult.Status.ACTION_FAILED, null, "JIRA_NOT_CONNECTED"));
        verifyNoInteractions(jira, jiraAccountLinks);
        verify(recorder)
                .record(
                        ISSUE_KEY,
                        IssueOutcome.HANDED_TO_PERSON,
                        null,
                        List.of(
                                new TimelineEvent(
                                        TimelineEventType.HANDED_OVER,
                                        NOW,
                                        ActorType.SYSTEM,
                                        null,
                                        null,
                                        null,
                                        null,
                                        null,
                                        "handover:NEED_PERSON"),
                                new TimelineEvent(
                                        TimelineEventType.ACTION_FAILED,
                                        NOW,
                                        ActorType.SYSTEM,
                                        null,
                                        null,
                                        null,
                                        "JIRA_NOT_CONNECTED",
                                        null,
                                        "handover-failed:NEED_PERSON")));
        verify(notifier, never()).handedOver(any(), any(), any());
        verify(notifier, never()).handedOver(any(), any(), any(), any());
        verify(notifier)
                .actionFailed(
                        NOTICE,
                        Set.of(PM_ID),
                        IssueAssistReasons.text("JIRA_NOT_CONNECTED"),
                        "failed:" + SUGGESTION_ID + ":JIRA_NOT_CONNECTED:NEED_PERSON");
    }

    @Test
    void keepsDefaultResolverRecordsActionFailedAndTellsManagersWhenNoJiraServiceAccount_AC_021_5() {
        givenIssueRow(ISSUE_KEY, SUMMARY);
        given(serviceAccount.current()).willReturn(Optional.empty());
        given(ports.defaultResolver(PROJECT_ID)).willReturn(Optional.of(RESOLVER_A));
        given(ports.projectManagers(PROJECT_ID)).willReturn(Set.of(PM_ID));

        HandoverResult result = service().handOver(ISSUE_KEY, IssueOutcome.HANDED_TO_PERSON, "NEED_PERSON");

        assertThat(result)
                .isEqualTo(new HandoverResult(HandoverResult.Status.ACTION_FAILED, RESOLVER_A, "JIRA_NOT_CONNECTED"));
        verifyNoInteractions(jira, jiraAccountLinks);
        verify(recorder)
                .record(
                        ISSUE_KEY,
                        IssueOutcome.HANDED_TO_PERSON,
                        RESOLVER_A,
                        List.of(
                                new TimelineEvent(
                                        TimelineEventType.HANDED_OVER,
                                        NOW,
                                        ActorType.SYSTEM,
                                        null,
                                        RESOLVER_A,
                                        null,
                                        null,
                                        null,
                                        "handover:NEED_PERSON"),
                                new TimelineEvent(
                                        TimelineEventType.ACTION_FAILED,
                                        NOW,
                                        ActorType.SYSTEM,
                                        null,
                                        null,
                                        null,
                                        "JIRA_NOT_CONNECTED",
                                        null,
                                        "handover-failed:NEED_PERSON")));
        verify(notifier).handedOver(NOTICE, Set.of(RESOLVER_A), "handover:" + SUGGESTION_ID + ":NEED_PERSON");
        verify(notifier)
                .actionFailed(
                        NOTICE,
                        Set.of(PM_ID),
                        IssueAssistReasons.text("JIRA_NOT_CONNECTED"),
                        "failed:" + SUGGESTION_ID + ":JIRA_NOT_CONNECTED:NEED_PERSON");
    }

    @ParameterizedTest
    @ValueSource(ints = {403, 404})
    void recordsActionFailedAndTellsManagersWhenJiraRefusesIssueRead_AC_021_5(int status) {
        givenIssueRow(ISSUE_KEY, SUMMARY);
        given(serviceAccount.current()).willReturn(Optional.of(JIRA_ACCOUNT));
        given(jira.issueState(JIRA_ACCOUNT, ISSUE_KEY)).willThrow(new JiraRejectedException(status));
        given(ports.defaultResolver(PROJECT_ID)).willReturn(Optional.empty());
        given(ports.projectManagers(PROJECT_ID)).willReturn(Set.of(PM_ID));

        HandoverResult result = service().handOver(ISSUE_KEY, IssueOutcome.HANDED_TO_PERSON, "REOPENED");

        assertThat(result)
                .isEqualTo(new HandoverResult(HandoverResult.Status.ACTION_FAILED, null, "JIRA_READ_REFUSED"));
        verify(jira, never()).assign(any(), any(), any());
        verify(recorder)
                .record(
                        ISSUE_KEY,
                        IssueOutcome.HANDED_TO_PERSON,
                        null,
                        List.of(
                                new TimelineEvent(
                                        TimelineEventType.HANDED_OVER,
                                        NOW,
                                        ActorType.SYSTEM,
                                        null,
                                        null,
                                        null,
                                        null,
                                        null,
                                        "handover:REOPENED"),
                                new TimelineEvent(
                                        TimelineEventType.ACTION_FAILED,
                                        NOW,
                                        ActorType.SYSTEM,
                                        null,
                                        null,
                                        null,
                                        "JIRA_READ_REFUSED",
                                        null,
                                        "handover-failed:REOPENED")));
        verify(notifier, never()).handedOver(any(), any(), any());
        verify(notifier, never()).handedOver(any(), any(), any(), any());
        verify(notifier)
                .actionFailed(
                        NOTICE,
                        Set.of(PM_ID),
                        IssueAssistReasons.text("JIRA_READ_REFUSED"),
                        "failed:" + SUGGESTION_ID + ":JIRA_READ_REFUSED:REOPENED");
    }

    @ParameterizedTest
    @ValueSource(ints = {403, 404})
    void keepsDefaultResolverRecordsActionFailedAndTellsManagersWhenJiraRefusesIssueRead_AC_021_5(int status) {
        givenIssueRow(ISSUE_KEY, SUMMARY);
        given(serviceAccount.current()).willReturn(Optional.of(JIRA_ACCOUNT));
        given(jira.issueState(JIRA_ACCOUNT, ISSUE_KEY)).willThrow(new JiraRejectedException(status));
        given(ports.defaultResolver(PROJECT_ID)).willReturn(Optional.of(RESOLVER_A));
        given(ports.projectManagers(PROJECT_ID)).willReturn(Set.of(PM_ID));

        HandoverResult result = service().handOver(ISSUE_KEY, IssueOutcome.HANDED_TO_PERSON, "REOPENED");

        assertThat(result)
                .isEqualTo(new HandoverResult(HandoverResult.Status.ACTION_FAILED, RESOLVER_A, "JIRA_READ_REFUSED"));
        verify(jira, never()).assign(any(), any(), any());
        verify(recorder)
                .record(
                        ISSUE_KEY,
                        IssueOutcome.HANDED_TO_PERSON,
                        RESOLVER_A,
                        List.of(
                                new TimelineEvent(
                                        TimelineEventType.HANDED_OVER,
                                        NOW,
                                        ActorType.SYSTEM,
                                        null,
                                        RESOLVER_A,
                                        null,
                                        null,
                                        null,
                                        "handover:REOPENED"),
                                new TimelineEvent(
                                        TimelineEventType.ACTION_FAILED,
                                        NOW,
                                        ActorType.SYSTEM,
                                        null,
                                        null,
                                        null,
                                        "JIRA_READ_REFUSED",
                                        null,
                                        "handover-failed:REOPENED")));
        verify(notifier).handedOver(NOTICE, Set.of(RESOLVER_A), "handover:" + SUGGESTION_ID + ":REOPENED");
        verify(notifier)
                .actionFailed(
                        NOTICE,
                        Set.of(PM_ID),
                        IssueAssistReasons.text("JIRA_READ_REFUSED"),
                        "failed:" + SUGGESTION_ID + ":JIRA_READ_REFUSED:REOPENED");
    }

    @Test
    void rethrowsUnavailableAndRecordsOrTellsNothingWhenIssueReadFails_E72_AC_021_5() {
        givenIssueRow(ISSUE_KEY, SUMMARY);
        given(serviceAccount.current()).willReturn(Optional.of(JIRA_ACCOUNT));
        given(jira.issueState(JIRA_ACCOUNT, ISSUE_KEY)).willThrow(new JiraUnavailableException(503));

        assertThatThrownBy(() -> service().handOver(ISSUE_KEY, IssueOutcome.HANDED_TO_PERSON, "REPORTER_COMMENTED"))
                .isInstanceOfSatisfying(JiraUnavailableException.class, e -> assertThat(e.getStatus())
                        .isEqualTo(503));

        verifyNoInteractions(recorder, notifier);
    }

    @Test
    void rethrowsUnavailableAndRecordsOrTellsNothingWhenAssignFails_E72_AC_021_5() {
        givenIssueRow(ISSUE_KEY, SUMMARY);
        given(serviceAccount.current()).willReturn(Optional.of(JIRA_ACCOUNT));
        given(jira.issueState(JIRA_ACCOUNT, ISSUE_KEY))
                .willReturn(new TrackerIssueState("new", "Medium", null, "rep-1", "ITSUP", "software"));
        given(ports.defaultResolver(PROJECT_ID)).willReturn(Optional.of(RESOLVER_A));
        given(ports.jiraAccountId(RESOLVER_A)).willReturn(Optional.of("jira-acc-a"));
        doThrow(new JiraUnavailableException(503)).when(jira).assign(JIRA_ACCOUNT, ISSUE_KEY, "jira-acc-a");

        assertThatThrownBy(() -> service().handOver(ISSUE_KEY, IssueOutcome.HANDED_TO_PERSON, "CLOSE_FAILED"))
                .isInstanceOfSatisfying(JiraUnavailableException.class, e -> assertThat(e.getStatus())
                        .isEqualTo(503));

        verifyNoInteractions(recorder, notifier);
    }

    @Test
    @SuppressWarnings("unchecked")
    void usesSameDedupeAndNotificationEventKeysWhenSameCauseRunsTwice_E69_AC_021_1() {
        givenIssueRow(ISSUE_KEY, SUMMARY);
        given(serviceAccount.current()).willReturn(Optional.of(JIRA_ACCOUNT));
        given(jira.issueState(JIRA_ACCOUNT, ISSUE_KEY))
                .willReturn(
                        new TrackerIssueState("indeterminate", "Medium", "jira-acc-a", "rep-1", "ITSUP", "software"));
        given(jiraAccountLinks.find("jira-acc-a"))
                .willReturn(Optional.of(new LinkedAccount(
                        new TSolveUser(RESOLVER_A, "alice@acme.test", "Alice Nguyen", Set.of(Role.EMPLOYEE)), NOW)));

        service().handOver(ISSUE_KEY, IssueOutcome.HANDED_TO_PERSON, "REPORTER_COMMENTED");
        service().handOver(ISSUE_KEY, IssueOutcome.HANDED_TO_PERSON, "REPORTER_COMMENTED");

        ArgumentCaptor<List<TimelineEvent>> eventsCaptor = ArgumentCaptor.forClass(List.class);
        verify(recorder, times(2))
                .record(eq(ISSUE_KEY), eq(IssueOutcome.HANDED_TO_PERSON), eq(RESOLVER_A), eventsCaptor.capture());
        assertThat(eventsCaptor.getAllValues().get(0).get(0).dedupeKey())
                .isEqualTo("handover:REPORTER_COMMENTED")
                .isEqualTo(eventsCaptor.getAllValues().get(1).get(0).dedupeKey());

        ArgumentCaptor<String> eventKeyCaptor = ArgumentCaptor.forClass(String.class);
        verify(notifier, times(2)).handedOver(eq(NOTICE), eq(Set.of(RESOLVER_A)), eventKeyCaptor.capture());
        assertThat(eventKeyCaptor.getAllValues())
                .containsExactly(
                        "handover:" + SUGGESTION_ID + ":REPORTER_COMMENTED",
                        "handover:" + SUGGESTION_ID + ":REPORTER_COMMENTED");
    }

    @Test
    void storesGivenOutcomeAndPassesNullOutcomeToKeepCurrent_AC_021_1() {
        givenIssueRow(ISSUE_KEY, SUMMARY);
        given(serviceAccount.current()).willReturn(Optional.of(JIRA_ACCOUNT));
        given(jira.issueState(JIRA_ACCOUNT, ISSUE_KEY))
                .willReturn(new TrackerIssueState("new", "Low", "jira-acc-a", "rep-1", "ITSUP", "software"));
        given(jiraAccountLinks.find("jira-acc-a"))
                .willReturn(Optional.of(new LinkedAccount(
                        new TSolveUser(RESOLVER_A, "alice@acme.test", "Alice Nguyen", Set.of(Role.EMPLOYEE)), NOW)));

        service().handOver(ISSUE_KEY, IssueOutcome.NO_SUGGESTION, "BELOW_THRESHOLD");
        service().handOver(ISSUE_KEY, null, "KEEP_OUTCOME");

        verify(recorder).record(eq(ISSUE_KEY), eq(IssueOutcome.NO_SUGGESTION), eq(RESOLVER_A), any());
        verify(recorder).record(eq(ISSUE_KEY), eq(null), eq(RESOLVER_A), any());
    }

    @Test
    void fallsBackToIssueKeyForNoticeTitleWhenSummaryIsBlank_AC_021_5() {
        givenIssueRow(ISSUE_KEY, "   ");
        given(serviceAccount.current()).willReturn(Optional.empty());
        given(ports.projectManagers(PROJECT_ID)).willReturn(Set.of(PM_ID));

        service().handOver(ISSUE_KEY, IssueOutcome.HANDED_TO_PERSON, "NEED_PERSON");

        verify(notifier)
                .actionFailed(
                        new IssueNotice(ISSUE_KEY, ISSUE_KEY, "ITSUP"),
                        Set.of(PM_ID),
                        IssueAssistReasons.text("JIRA_NOT_CONNECTED"),
                        "failed:" + SUGGESTION_ID + ":JIRA_NOT_CONNECTED:NEED_PERSON");
    }

    @Test
    void rejectsUnknownIssueKeyAndBlankArgumentsWithoutCallingJira_AC_021_1() {
        given(suggestionResultRepository.findByJiraIssueKey("ITSUP-404")).willReturn(Optional.empty());

        assertThatThrownBy(() -> service().handOver("ITSUP-404", IssueOutcome.HANDED_TO_PERSON, "NEED_PERSON"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("ITSUP-404");
        assertThatThrownBy(() -> service().handOver("  ", IssueOutcome.HANDED_TO_PERSON, "NEED_PERSON"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service().handOver(ISSUE_KEY, IssueOutcome.HANDED_TO_PERSON, "  "))
                .isInstanceOf(IllegalArgumentException.class);

        verifyNoInteractions(serviceAccount, jira, jiraAccountLinks, ports, recorder, notifier);
    }

    @Test
    void rejectsCauseLongerThan80CharactersWithoutReadingOrRecording_AC_021_1() {
        String tooLongCause = "A".repeat(81);

        assertThatThrownBy(() -> service().handOver(ISSUE_KEY, IssueOutcome.HANDED_TO_PERSON, tooLongCause))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageNotContaining(tooLongCause);

        verifyNoInteractions(
                suggestionResultRepository, serviceAccount, jira, jiraAccountLinks, ports, recorder, notifier);
    }

    @Test
    void rejectsLowerCaseCauseWithoutReadingOrRecording_AC_021_1() {
        String lowerCaseCause = "need_person";

        assertThatThrownBy(() -> service().handOver(ISSUE_KEY, IssueOutcome.HANDED_TO_PERSON, lowerCaseCause))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageNotContaining(lowerCaseCause);

        verifyNoInteractions(
                suggestionResultRepository, serviceAccount, jira, jiraAccountLinks, ports, recorder, notifier);
    }

    @Test
    void logsOnlyIdsKeysReasonCodesAndStatusNeverSummaryOrJiraAccount_AC_021_7(CapturedOutput output) {
        String secretSummary = "Confidential payroll outage";
        String secretJiraAccount = "712020:secret-jira-user";
        givenIssueRow(ISSUE_KEY, secretSummary);
        given(serviceAccount.current()).willReturn(Optional.of(JIRA_ACCOUNT));
        given(jira.issueState(JIRA_ACCOUNT, ISSUE_KEY))
                .willReturn(new TrackerIssueState("new", "Medium", null, "rep-1", "ITSUP", "software"));
        given(ports.defaultResolver(PROJECT_ID)).willReturn(Optional.of(RESOLVER_A));
        given(ports.jiraAccountId(RESOLVER_A)).willReturn(Optional.of(secretJiraAccount));
        doThrow(new JiraRejectedException(403)).when(jira).assign(JIRA_ACCOUNT, ISSUE_KEY, secretJiraAccount);
        given(ports.projectManagers(PROJECT_ID)).willReturn(Set.of(PM_ID));

        service().handOver(ISSUE_KEY, IssueOutcome.HANDED_TO_PERSON, "CLOSE_FAILED");

        assertThat(output)
                .contains(ISSUE_KEY)
                .contains("403")
                .doesNotContain(secretSummary)
                .doesNotContain(secretJiraAccount)
                .doesNotContain("secret-token");
    }

    @Test
    void isNotTransactionalSoJiraCallsRunOutsideDatabaseTransactions_AC_021_1() throws Exception {
        Method handOver = IssueHandoverImpl.class.getMethod("handOver", String.class, IssueOutcome.class, String.class);

        assertThat(IssueHandoverImpl.class.isAnnotationPresent(Transactional.class))
                .isFalse();
        assertThat(handOver.isAnnotationPresent(Transactional.class)).isFalse();
    }

    @Test
    void assignsTheRecommendedResolverBeforeTheDefault_AC_023_3_AC_021_1() {
        givenIssueRow(ISSUE_KEY, SUMMARY);
        given(serviceAccount.current()).willReturn(Optional.of(JIRA_ACCOUNT));
        given(jira.issueState(JIRA_ACCOUNT, ISSUE_KEY))
                .willReturn(new TrackerIssueState("new", "Medium", null, "rep-1", "ITSUP", "software"));
        given(recommender.recommend(eq(JIRA_ACCOUNT), any(SuggestionResult.class), eq("ITSUP")))
                .willReturn(Optional.of(new Recommendation(RESOLVER_B, "jira-acc-b", 1.876)));

        HandoverResult result = service().handOver(ISSUE_KEY, IssueOutcome.HANDED_TO_PERSON, "BELOW_THRESHOLD");

        assertThat(result).isEqualTo(new HandoverResult(HandoverResult.Status.AUTO_ASSIGNED, RESOLVER_B, null));
        verify(jira).assign(JIRA_ACCOUNT, ISSUE_KEY, "jira-acc-b");
        verify(ports, never()).defaultResolver(any());
        verify(recorder)
                .record(
                        ISSUE_KEY,
                        IssueOutcome.HANDED_TO_PERSON,
                        RESOLVER_B,
                        List.of(
                                new TimelineEvent(
                                        TimelineEventType.AUTO_ASSIGNED,
                                        NOW,
                                        ActorType.SYSTEM,
                                        null,
                                        RESOLVER_B,
                                        null,
                                        "1.88",
                                        null,
                                        "auto-assign:BELOW_THRESHOLD"),
                                new TimelineEvent(
                                        TimelineEventType.HANDED_OVER,
                                        NOW,
                                        ActorType.SYSTEM,
                                        null,
                                        RESOLVER_B,
                                        null,
                                        null,
                                        null,
                                        "handover:BELOW_THRESHOLD")));
        verify(notifier).handedOver(NOTICE, Set.of(RESOLVER_B), "handover:" + SUGGESTION_ID + ":BELOW_THRESHOLD");
    }

    @Test
    void neverAsksForARecommendationWhenTheIssueHasAnAssignee_AC_023_1() {
        givenIssueRow(ISSUE_KEY, SUMMARY);
        given(serviceAccount.current()).willReturn(Optional.of(JIRA_ACCOUNT));
        given(jira.issueState(JIRA_ACCOUNT, ISSUE_KEY))
                .willReturn(new TrackerIssueState("new", "Medium", "jira-acc-a", "rep-1", "ITSUP", "software"));
        given(jiraAccountLinks.find("jira-acc-a")).willReturn(Optional.empty());

        service().handOver(ISSUE_KEY, IssueOutcome.HANDED_TO_PERSON, "BELOW_THRESHOLD");

        verifyNoInteractions(recommender);
    }

    @Test
    void goesOnWithTheDefaultResolverWithoutARecommendation_AC_023_5() {
        givenIssueRow(ISSUE_KEY, SUMMARY);
        given(serviceAccount.current()).willReturn(Optional.of(JIRA_ACCOUNT));
        given(jira.issueState(JIRA_ACCOUNT, ISSUE_KEY))
                .willReturn(new TrackerIssueState("new", "Medium", null, "rep-1", "ITSUP", "software"));
        given(recommender.recommend(any(), any(), any())).willReturn(Optional.empty());
        given(ports.defaultResolver(PROJECT_ID)).willReturn(Optional.of(RESOLVER_A));
        given(ports.jiraAccountId(RESOLVER_A)).willReturn(Optional.of("jira-acc-a"));

        HandoverResult result = service().handOver(ISSUE_KEY, IssueOutcome.HANDED_TO_PERSON, "BELOW_THRESHOLD");

        assertThat(result.status()).isEqualTo(HandoverResult.Status.ASSIGNED_DEFAULT);
        verify(jira).assign(JIRA_ACCOUNT, ISSUE_KEY, "jira-acc-a");
        ArgumentCaptor<List<TimelineEvent>> events = ArgumentCaptor.forClass(List.class);
        verify(recorder).record(eq(ISSUE_KEY), any(), eq(RESOLVER_A), events.capture());
        assertThat(events.getValue()).extracting(TimelineEvent::type).doesNotContain(TimelineEventType.AUTO_ASSIGNED);
    }

    @Test
    void recordsAFailedActionWhenJiraRefusesTheRecommendedResolver_AC_023_7() {
        givenIssueRow(ISSUE_KEY, SUMMARY);
        given(serviceAccount.current()).willReturn(Optional.of(JIRA_ACCOUNT));
        given(jira.issueState(JIRA_ACCOUNT, ISSUE_KEY))
                .willReturn(new TrackerIssueState("new", "Medium", null, "rep-1", "ITSUP", "software"));
        given(recommender.recommend(any(), any(), any()))
                .willReturn(Optional.of(new Recommendation(RESOLVER_B, "jira-acc-b", 1.2)));
        doThrow(new JiraRejectedException(400)).when(jira).assign(JIRA_ACCOUNT, ISSUE_KEY, "jira-acc-b");
        given(ports.projectManagers(PROJECT_ID)).willReturn(Set.of(PM_ID));

        HandoverResult result = service().handOver(ISSUE_KEY, IssueOutcome.HANDED_TO_PERSON, "BELOW_THRESHOLD");

        assertThat(result)
                .isEqualTo(new HandoverResult(HandoverResult.Status.ACTION_FAILED, RESOLVER_B, "ASSIGNEE_REFUSED"));
        verify(notifier).actionFailed(eq(NOTICE), eq(Set.of(PM_ID)), any(), any());
    }

    private void givenIssueRow(String issueKey, String summary) {
        SuggestionResult row = mock(SuggestionResult.class);
        given(row.getId()).willReturn(SUGGESTION_ID);
        given(row.getProjectId()).willReturn(PROJECT_ID);
        lenient().when(row.getJiraIssueKey()).thenReturn(issueKey);
        lenient().when(row.getIssueSummary()).thenReturn(summary);
        given(suggestionResultRepository.findByJiraIssueKey(issueKey)).willReturn(Optional.of(row));
    }

    private IssueHandoverImpl service() {
        return new IssueHandoverImpl(
                suggestionResultRepository,
                serviceAccount,
                jira,
                jiraAccountLinks,
                ports,
                recorder,
                notifier,
                recommender,
                FIXED_CLOCK);
    }
}
