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
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.transaction.annotation.Transactional;
import vn.tsolve.common.workspace.WorkingHours;
import vn.tsolve.identity.service.JiraAccountLinkLookup;
import vn.tsolve.tracker.client.TicketTrackerClient;
import vn.tsolve.tracker.dto.ActorType;
import vn.tsolve.tracker.dto.AutoClose;
import vn.tsolve.tracker.dto.HandoverResult;
import vn.tsolve.tracker.dto.IssueOutcome;
import vn.tsolve.tracker.dto.JiraAccount;
import vn.tsolve.tracker.dto.TimelineEvent;
import vn.tsolve.tracker.dto.TimelineEventType;
import vn.tsolve.tracker.dto.TrackerAssigneeChange;
import vn.tsolve.tracker.dto.TrackerCommentMeta;
import vn.tsolve.tracker.dto.TrackerIssueState;
import vn.tsolve.tracker.entity.SuggestionResult;
import vn.tsolve.tracker.exception.JiraRejectedException;
import vn.tsolve.tracker.exception.JiraUnavailableException;
import vn.tsolve.tracker.repository.CountdownPauseRepository;
import vn.tsolve.tracker.repository.IssueAssistEventRepository;
import vn.tsolve.tracker.repository.SuggestionResultRepository;
import vn.tsolve.tracker.service.IssueAssistRecorder;
import vn.tsolve.tracker.service.IssueHandover;
import vn.tsolve.tracker.service.JiraServiceAccount;

@ExtendWith({MockitoExtension.class, OutputCaptureExtension.class})
class CountdownStopCheckTest {

    private static final UUID SUGGESTION_ID = UUID.fromString("0c9f3e52-6a41-4d7b-8e2f-91b3c5d7a640");
    private static final UUID PROJECT_ID = UUID.fromString("5b0e7a1c-3f2d-4e8b-9c11-2a7d4f6e8b01");
    private static final UUID RESOLVER_ID = UUID.fromString("11111111-2222-3333-4444-555555555555");
    private static final UUID OTHER_USER_ID = UUID.fromString("66666666-7777-8888-9999-aaaaaaaaaaaa");
    private static final String ISSUE_KEY = "ITSUP-42";
    private static final String REPORTER_JIRA_ID = "jira-reporter-1";
    private static final String RESOLVER_JIRA_ID = "jira-resolver-1";
    private static final String PERSON_JIRA_ID = "jira-person-1";
    private static final String BOT_JIRA_ID = "jira-bot-app";
    private static final JiraAccount JIRA_ACCOUNT =
            new JiraAccount("https://acme.atlassian.net", "1324a887-45db-1bf4-1e99-ef0ff456d421", "secret-token");
    private static final Instant COMMENTED_AT = Instant.parse("2026-12-14T02:00:00Z");
    private static final Instant AFTER_COMMENT = Instant.parse("2026-12-14T03:00:00Z");
    private static final Instant BEFORE_COMMENT = Instant.parse("2026-12-14T01:30:00Z");
    private static final Instant NOW = Instant.parse("2026-12-14T10:00:00Z");
    private static final TrackerIssueState OPEN_MEDIUM_ISSUE =
            new TrackerIssueState("indeterminate", "Medium", null, REPORTER_JIRA_ID, "ITSUP", "software");

    @Mock
    private TicketTrackerClient jira;

    @Mock
    private JiraAccountLinkLookup jiraAccountLinks;

    @Mock
    private IssueAssistPorts ports;

    @Mock
    private IssueHandover handover;

    @Mock
    private IssueAssistRecorder recorder;

    @Mock
    private SuggestionResultRepository suggestionResultRepository;

    @Test
    void readsFromTheAutomaticCommentWhenAPauseMovedTheCountdownStart_AC_018_4_AC_018_6() {
        SuggestionResult row = countdownRow("REMINDER_DUE");
        given(row.getCommentedAt()).willReturn(COMMENTED_AT);
        // The shifted start is never read: the check reads from the Automatic comment.
        lenient().when(row.getCountdownFrom()).thenReturn(COMMENTED_AT.plusSeconds(5 * 3600));
        given(jira.commentAuthorsSince(JIRA_ACCOUNT, ISSUE_KEY, COMMENTED_AT))
                .willReturn(List.of(new TrackerCommentMeta(REPORTER_JIRA_ID, AFTER_COMMENT)));
        given(handover.handOver(ISSUE_KEY, IssueOutcome.HANDED_TO_PERSON, "REPORTER_COMMENTED"))
                .willReturn(new HandoverResult(HandoverResult.Status.ASSIGNED_DEFAULT, RESOLVER_ID, null));

        boolean stopped = stopCheck().check(row, OPEN_MEDIUM_ISSUE, JIRA_ACCOUNT, NOW);

        assertThat(stopped).isTrue();
        verify(handover).handOver(ISSUE_KEY, IssueOutcome.HANDED_TO_PERSON, "REPORTER_COMMENTED");
    }

    @Test
    void handsOverWithoutDirectlyStoppingWhenReporterCommentedAfterAutomaticComment_AC_018_4() {
        SuggestionResult row = countdownRow("REMINDER_DUE");
        given(jira.commentAuthorsSince(JIRA_ACCOUNT, ISSUE_KEY, COMMENTED_AT))
                .willReturn(List.of(new TrackerCommentMeta(REPORTER_JIRA_ID, AFTER_COMMENT)));
        given(handover.handOver(ISSUE_KEY, IssueOutcome.HANDED_TO_PERSON, "REPORTER_COMMENTED"))
                .willReturn(new HandoverResult(HandoverResult.Status.ASSIGNED_DEFAULT, RESOLVER_ID, null));

        boolean stopped = stopCheck().check(row, OPEN_MEDIUM_ISSUE, JIRA_ACCOUNT, NOW);

        assertThat(stopped).isTrue();
        verify(handover).handOver(ISSUE_KEY, IssueOutcome.HANDED_TO_PERSON, "REPORTER_COMMENTED");
        verify(jira, never()).assigneeChangesSince(any(), any(), any());
        verify(jira, never()).selfAccountId(any());
        verifyNoInteractions(recorder, suggestionResultRepository, ports, jiraAccountLinks);
    }

    @Test
    void handsOverAndStopsCountdownThroughRecorderWhenReporterCommented_AC_018_4() {
        SuggestionResult row = countdownRow("REMINDER_DUE");
        IssueAssistEventRepository eventRepository = mock(IssueAssistEventRepository.class);
        IssueAssistRecorderImpl realRecorder = new IssueAssistRecorderImpl(suggestionResultRepository, eventRepository);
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
                        "handover:REPORTER_COMMENTED"))
                .willReturn(1);
        given(jira.commentAuthorsSince(JIRA_ACCOUNT, ISSUE_KEY, COMMENTED_AT))
                .willReturn(List.of(new TrackerCommentMeta(REPORTER_JIRA_ID, AFTER_COMMENT)));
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
                                    "handover:REPORTER_COMMENTED")));
                    return new HandoverResult(HandoverResult.Status.ASSIGNED_DEFAULT, RESOLVER_ID, null);
                })
                .when(handover)
                .handOver(ISSUE_KEY, IssueOutcome.HANDED_TO_PERSON, "REPORTER_COMMENTED");

        CountdownStopCheck check = new CountdownStopCheck(
                jira,
                jiraAccountLinks,
                ports,
                handover,
                realRecorder,
                suggestionResultRepository,
                new CountdownTransactions());
        boolean stopped = check.check(row, OPEN_MEDIUM_ISSUE, JIRA_ACCOUNT, NOW);

        assertThat(stopped).isTrue();
        InOrder order = inOrder(handover, suggestionResultRepository);
        order.verify(handover).handOver(ISSUE_KEY, IssueOutcome.HANDED_TO_PERSON, "REPORTER_COMMENTED");
        order.verify(suggestionResultRepository).updateOutcome(SUGGESTION_ID, IssueOutcome.HANDED_TO_PERSON);
        order.verify(suggestionResultRepository).stopRunningCountdown(SUGGESTION_ID);
    }

    @Test
    void handsOverWhenTheReporterCommentedWithAutomaticClosingOff_AC_018_4() {
        SuggestionResult row = countdownRow("PENDING");
        given(jira.commentAuthorsSince(JIRA_ACCOUNT, ISSUE_KEY, COMMENTED_AT))
                .willReturn(List.of(new TrackerCommentMeta(REPORTER_JIRA_ID, AFTER_COMMENT)));

        assertThat(stopCheck().checkReporterComment(row, OPEN_MEDIUM_ISSUE, JIRA_ACCOUNT, NOW))
                .isTrue();

        verify(handover).handOver(ISSUE_KEY, IssueOutcome.HANDED_TO_PERSON, "REPORTER_COMMENTED");
        verifyNoInteractions(recorder, suggestionResultRepository);
    }

    @Test
    void changesNothingForAnotherPersonsCommentWithAutomaticClosingOff_AC_018_3() {
        SuggestionResult row = countdownRow("PENDING");
        given(jira.commentAuthorsSince(JIRA_ACCOUNT, ISSUE_KEY, COMMENTED_AT))
                .willReturn(List.of(
                        new TrackerCommentMeta(PERSON_JIRA_ID, AFTER_COMMENT),
                        new TrackerCommentMeta(REPORTER_JIRA_ID, BEFORE_COMMENT)));

        assertThat(stopCheck().checkReporterComment(row, issueWith("new", "Highest", null), JIRA_ACCOUNT, NOW))
                .isFalse();

        verifyNoInteractions(handover, recorder, suggestionResultRepository);
    }

    @Test
    void stopsLookingAtAnIssueClosedInJiraWithoutATimelineEvent_AC_018_3() {
        SuggestionResult row = countdownRow("PENDING");

        assertThat(stopCheck().checkReporterComment(row, issueWith("done", "Medium", null), JIRA_ACCOUNT, NOW))
                .isTrue();

        verify(suggestionResultRepository).stopRunningCountdown(SUGGESTION_ID);
        verifyNoInteractions(handover, recorder, jira);
    }

    @Test
    void propagatesJiraUnavailableWithoutRecordingOrStoppingWhenHandoverFails_AC_018_4_row_105() {
        SuggestionResult row = countdownRow("REMINDER_DUE");
        given(jira.commentAuthorsSince(JIRA_ACCOUNT, ISSUE_KEY, COMMENTED_AT))
                .willReturn(List.of(new TrackerCommentMeta(REPORTER_JIRA_ID, AFTER_COMMENT)));
        doThrow(new JiraUnavailableException(503))
                .when(handover)
                .handOver(ISSUE_KEY, IssueOutcome.HANDED_TO_PERSON, "REPORTER_COMMENTED");

        assertThatThrownBy(() -> stopCheck().check(row, OPEN_MEDIUM_ISSUE, JIRA_ACCOUNT, NOW))
                .isInstanceOfSatisfying(JiraUnavailableException.class, e -> assertThat(e.getStatus())
                        .isEqualTo(503));

        verifyNoInteractions(recorder, suggestionResultRepository);
    }

    @Test
    void leavesRowReminderDueAndRetriesNextTickWhenReporterHandoverMeetsJira503_AC_018_4_row_105() {
        Instant tick1 = NOW;
        Instant tick2 = NOW.plus(Duration.ofMinutes(15));
        SuggestionResult row = countdownRow("REMINDER_DUE");
        CountdownPauseRepository pauseRepository = mock(CountdownPauseRepository.class);
        JiraServiceAccount serviceAccount = mock(JiraServiceAccount.class);
        CountdownReminderStep reminderStep = mock(CountdownReminderStep.class);
        CountdownCloseStep closeStep = mock(CountdownCloseStep.class);
        WorkingHours workingHours = mock(WorkingHours.class);

        given(ports.workingHours()).willReturn(Optional.of(workingHours));
        given(ports.isWorkspaceSuspended()).willReturn(false);
        given(ports.autoClose(PROJECT_ID)).willReturn(new AutoClose(true, 8, 16));
        given(serviceAccount.current()).willReturn(Optional.of(JIRA_ACCOUNT));
        given(pauseRepository.findBySingletonTrue()).willReturn(Optional.empty());
        given(suggestionResultRepository.findPendingCountdowns(any(Pageable.class)))
                .willReturn(List.of());
        given(suggestionResultRepository.findDueCountdowns(any(), eq(PageRequest.of(0, 50))))
                .willReturn(List.of(row));
        given(suggestionResultRepository.claimCountdown(eq(SUGGESTION_ID), eq("REMINDER_DUE"), any(), any()))
                .willReturn(1);
        given(jira.issueState(JIRA_ACCOUNT, ISSUE_KEY)).willReturn(OPEN_MEDIUM_ISSUE);
        given(jira.commentAuthorsSince(JIRA_ACCOUNT, ISSUE_KEY, COMMENTED_AT))
                .willReturn(List.of(new TrackerCommentMeta(REPORTER_JIRA_ID, AFTER_COMMENT)));
        doThrow(new JiraUnavailableException(503))
                .when(handover)
                .handOver(ISSUE_KEY, IssueOutcome.HANDED_TO_PERSON, "REPORTER_COMMENTED");

        CountdownServiceImpl countdown = new CountdownServiceImpl(
                suggestionResultRepository,
                pauseRepository,
                serviceAccount,
                jira,
                ports,
                stopCheck(),
                reminderStep,
                closeStep,
                new CountdownTransactions(),
                Clock.fixed(tick1, ZoneOffset.UTC));

        // Tick 1: hand-over hits Jira 503 -> nothing recorded, row released still REMINDER_DUE, no attempt counted.
        countdown.tick(tick1);

        verify(suggestionResultRepository).releaseClaim(SUGGESTION_ID);
        verify(suggestionResultRepository, never()).recordAttemptAndHoldUntil(any(), any());
        verify(suggestionResultRepository, never()).stopRunningCountdown(any());
        verifyNoInteractions(recorder, reminderStep, closeStep);

        // Tick 2: Jira recovers -> retried and handed over cleanly.
        doReturn(new HandoverResult(HandoverResult.Status.KEPT_ASSIGNEE, RESOLVER_ID, null))
                .when(handover)
                .handOver(ISSUE_KEY, IssueOutcome.HANDED_TO_PERSON, "REPORTER_COMMENTED");

        countdown.tick(tick2);

        verify(handover, times(2)).handOver(ISSUE_KEY, IssueOutcome.HANDED_TO_PERSON, "REPORTER_COMMENTED");
        verifyNoInteractions(reminderStep, closeStep);
    }

    /** What Jira and the ports answer for one stop reason, and which collaborators the check must leave alone. */
    record StopCase(
            String reason,
            TrackerIssueState issue,
            List<TrackerCommentMeta> comments,
            List<TrackerAssigneeChange> changes,
            boolean personAssigned,
            boolean resolverCommented,
            boolean jiraUntouched,
            boolean portsUntouched) {

        @Override
        public String toString() {
            return reason + " / " + issue.priorityName();
        }
    }

    private static TrackerIssueState issueWith(String category, String priority, String assignee) {
        return new TrackerIssueState(category, priority, assignee, REPORTER_JIRA_ID, "ITSUP", "software");
    }

    static Stream<StopCase> stopCases() {
        List<TrackerCommentMeta> none = List.of();
        List<TrackerAssigneeChange> noChange = List.of();
        return Stream.of(
                new StopCase(
                        "PRIORITY_URGENT",
                        issueWith("indeterminate", "High", null),
                        none,
                        noChange,
                        false,
                        false,
                        false,
                        true),
                new StopCase(
                        "PRIORITY_URGENT",
                        issueWith("indeterminate", "Highest", null),
                        none,
                        noChange,
                        false,
                        false,
                        false,
                        true),
                new StopCase(
                        "PRIORITY_URGENT",
                        issueWith("indeterminate", "high", null),
                        none,
                        noChange,
                        false,
                        false,
                        false,
                        true),
                new StopCase(
                        "PRIORITY_URGENT",
                        issueWith("indeterminate", "HIGHEST", null),
                        none,
                        noChange,
                        false,
                        false,
                        false,
                        true),
                new StopCase(
                        "RESOLVER_ASSIGNED",
                        issueWith("indeterminate", "Medium", null),
                        none,
                        List.of(new TrackerAssigneeChange(PERSON_JIRA_ID, AFTER_COMMENT)),
                        true,
                        false,
                        false,
                        true),
                new StopCase(
                        "RESOLVER_COMMENTED",
                        issueWith("indeterminate", "Medium", null),
                        List.of(new TrackerCommentMeta(RESOLVER_JIRA_ID, AFTER_COMMENT)),
                        noChange,
                        false,
                        true,
                        false,
                        false),
                new StopCase(
                        "ISSUE_NOT_OPEN",
                        issueWith("done", "Highest", PERSON_JIRA_ID),
                        none,
                        noChange,
                        false,
                        false,
                        true,
                        true));
    }

    @ParameterizedTest
    @MethodSource("stopCases")
    void
            stopsCountdownWithTheReasonWhenTheIssueIsDoneUrgentAssignedByAPersonOrCommentedByAResolver_AC_018_5_row_96_row_97(
                    StopCase stop) {
        SuggestionResult row = countdownRow("REMINDER_DUE");
        if (!stop.jiraUntouched()) {
            given(jira.commentAuthorsSince(JIRA_ACCOUNT, ISSUE_KEY, COMMENTED_AT))
                    .willReturn(stop.comments());
            given(jira.assigneeChangesSince(JIRA_ACCOUNT, ISSUE_KEY, COMMENTED_AT))
                    .willReturn(stop.changes());
        }
        if (stop.personAssigned()) {
            given(jira.selfAccountId(JIRA_ACCOUNT)).willReturn(BOT_JIRA_ID);
        }
        if (stop.resolverCommented()) {
            given(ports.resolvers(PROJECT_ID)).willReturn(Set.of(RESOLVER_ID));
            given(jiraAccountLinks.linkedAccountIds(Set.of(RESOLVER_JIRA_ID)))
                    .willReturn(Map.of(RESOLVER_JIRA_ID, RESOLVER_ID));
        }
        given(suggestionResultRepository.stopRunningCountdown(SUGGESTION_ID)).willReturn(1);
        String reason = stop.reason();

        boolean stopped = stopCheck().check(row, stop.issue(), JIRA_ACCOUNT, NOW);

        assertThat(stopped).isTrue();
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
                                reason,
                                null,
                                "countdown-stopped:" + reason)));
        verifyNoInteractions(handover);
        if (stop.jiraUntouched()) {
            verifyNoInteractions(jira);
        }
        if (stop.portsUntouched()) {
            verifyNoInteractions(ports, jiraAccountLinks);
        }
    }

    @Test
    void continuesWhenIssueHasJiraDefaultAssigneeAndNoPostCommentChange_AC_018_5_row_98() {
        SuggestionResult row = countdownRow("REMINDER_DUE");
        TrackerIssueState withDefaultAssignee =
                new TrackerIssueState("indeterminate", "Medium", PERSON_JIRA_ID, REPORTER_JIRA_ID, "ITSUP", "software");
        given(jira.commentAuthorsSince(JIRA_ACCOUNT, ISSUE_KEY, COMMENTED_AT)).willReturn(List.of());
        given(jira.assigneeChangesSince(JIRA_ACCOUNT, ISSUE_KEY, COMMENTED_AT))
                .willReturn(List.of(new TrackerAssigneeChange(PERSON_JIRA_ID, BEFORE_COMMENT)));

        boolean stopped = stopCheck().check(row, withDefaultAssignee, JIRA_ACCOUNT, NOW);

        assertThat(stopped).isFalse();
        verify(jira, never()).selfAccountId(any());
        verifyNoInteractions(handover, recorder, suggestionResultRepository, ports, jiraAccountLinks);
    }

    @ParameterizedTest
    @ValueSource(strings = {"ONLY_TSOLVE_ASSIGNED", "REPORTER_AT_OR_BEFORE", "NON_RESOLVER_COMMENTED"})
    void
            continuesWhenOnlyTSolveAssignedTheReporterCommentedNotAfterOrANonResolverCommented_AC_018_4_AC_018_5_row_98_row_99(
                    String scenario) {
        SuggestionResult row = countdownRow("REMINDER_DUE");
        List<TrackerCommentMeta> comments = List.of();
        List<TrackerAssigneeChange> changes = List.of();
        switch (scenario) {
            case "ONLY_TSOLVE_ASSIGNED" -> {
                changes = List.of(new TrackerAssigneeChange(BOT_JIRA_ID, AFTER_COMMENT));
                given(jira.selfAccountId(JIRA_ACCOUNT)).willReturn(BOT_JIRA_ID);
            }
            case "REPORTER_AT_OR_BEFORE" ->
                comments = List.of(
                        new TrackerCommentMeta(REPORTER_JIRA_ID, BEFORE_COMMENT),
                        new TrackerCommentMeta(REPORTER_JIRA_ID, COMMENTED_AT));
            default -> {
                comments = List.of(
                        new TrackerCommentMeta("jira-unlinked", AFTER_COMMENT),
                        new TrackerCommentMeta("jira-other-user", AFTER_COMMENT));
                given(ports.resolvers(PROJECT_ID)).willReturn(Set.of(RESOLVER_ID));
                given(jiraAccountLinks.linkedAccountIds(Set.of("jira-unlinked", "jira-other-user")))
                        .willReturn(Map.of("jira-other-user", OTHER_USER_ID));
            }
        }
        given(jira.commentAuthorsSince(JIRA_ACCOUNT, ISSUE_KEY, COMMENTED_AT)).willReturn(comments);
        given(jira.assigneeChangesSince(JIRA_ACCOUNT, ISSUE_KEY, COMMENTED_AT)).willReturn(changes);

        boolean stopped = stopCheck().check(row, OPEN_MEDIUM_ISSUE, JIRA_ACCOUNT, NOW);

        assertThat(stopped).isFalse();
        verifyNoInteractions(handover, recorder, suggestionResultRepository);
    }

    @Test
    void checksReporterBeforeAssigneeBeforeResolverBeforePriority_AC_018_4_AC_018_5() {
        SuggestionResult row = countdownRow("REMINDER_DUE");
        TrackerIssueState urgentIssue =
                new TrackerIssueState("indeterminate", "Highest", null, REPORTER_JIRA_ID, "ITSUP", "software");

        // Reporter comment takes precedence over assignee change, resolver comment, and urgent priority.
        given(jira.commentAuthorsSince(JIRA_ACCOUNT, ISSUE_KEY, COMMENTED_AT))
                .willReturn(List.of(
                        new TrackerCommentMeta(RESOLVER_JIRA_ID, AFTER_COMMENT),
                        new TrackerCommentMeta(REPORTER_JIRA_ID, AFTER_COMMENT)));
        given(handover.handOver(ISSUE_KEY, IssueOutcome.HANDED_TO_PERSON, "REPORTER_COMMENTED"))
                .willReturn(new HandoverResult(HandoverResult.Status.KEPT_ASSIGNEE, RESOLVER_ID, null));

        assertThat(stopCheck().check(row, urgentIssue, JIRA_ACCOUNT, NOW)).isTrue();
        verify(handover).handOver(ISSUE_KEY, IssueOutcome.HANDED_TO_PERSON, "REPORTER_COMMENTED");
        verify(jira, never()).assigneeChangesSince(any(), any(), any());

        // Without Reporter comment, person assignee change takes precedence over resolver comment and priority.
        given(jira.commentAuthorsSince(JIRA_ACCOUNT, ISSUE_KEY, COMMENTED_AT))
                .willReturn(List.of(new TrackerCommentMeta(RESOLVER_JIRA_ID, AFTER_COMMENT)));
        given(jira.assigneeChangesSince(JIRA_ACCOUNT, ISSUE_KEY, COMMENTED_AT))
                .willReturn(List.of(new TrackerAssigneeChange(PERSON_JIRA_ID, AFTER_COMMENT)));
        given(jira.selfAccountId(JIRA_ACCOUNT)).willReturn(BOT_JIRA_ID);
        given(suggestionResultRepository.stopRunningCountdown(SUGGESTION_ID)).willReturn(1);

        assertThat(stopCheck().check(row, urgentIssue, JIRA_ACCOUNT, NOW)).isTrue();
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
                                "RESOLVER_ASSIGNED",
                                null,
                                "countdown-stopped:RESOLVER_ASSIGNED")));
        verifyNoInteractions(ports, jiraAccountLinks);

        // Without Reporter comment or person assignee change, resolver comment takes precedence over urgent priority.
        given(jira.assigneeChangesSince(JIRA_ACCOUNT, ISSUE_KEY, COMMENTED_AT)).willReturn(List.of());
        given(ports.resolvers(PROJECT_ID)).willReturn(Set.of(RESOLVER_ID));
        given(jiraAccountLinks.linkedAccountIds(Set.of(RESOLVER_JIRA_ID)))
                .willReturn(Map.of(RESOLVER_JIRA_ID, RESOLVER_ID));

        assertThat(stopCheck().check(row, urgentIssue, JIRA_ACCOUNT, NOW)).isTrue();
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
                                "RESOLVER_COMMENTED",
                                null,
                                "countdown-stopped:RESOLVER_COMMENTED")));
    }

    @Test
    void skipsRecordingStopEventWhenCountdownWasAlreadyStoppedConcurrently_AC_018_5() {
        SuggestionResult row = countdownRow("REMINDER_DUE");
        TrackerIssueState doneIssue =
                new TrackerIssueState("done", "Medium", null, REPORTER_JIRA_ID, "ITSUP", "software");
        given(suggestionResultRepository.stopRunningCountdown(SUGGESTION_ID)).willReturn(0);

        boolean stopped = stopCheck().check(row, doneIssue, JIRA_ACCOUNT, NOW);

        assertThat(stopped).isTrue();
        verify(suggestionResultRepository).stopRunningCountdown(SUGGESTION_ID);
        verifyNoInteractions(recorder);
    }

    @Test
    void propagatesJiraErrorsFromReadsWithoutRecordingOrStopping_AC_018_6() {
        SuggestionResult row = countdownRow("REMINDER_DUE");
        doThrow(new JiraRejectedException(401)).when(jira).commentAuthorsSince(JIRA_ACCOUNT, ISSUE_KEY, COMMENTED_AT);

        assertThatThrownBy(() -> stopCheck().check(row, OPEN_MEDIUM_ISSUE, JIRA_ACCOUNT, NOW))
                .isInstanceOfSatisfying(JiraRejectedException.class, e -> assertThat(e.getStatus())
                        .isEqualTo(401));

        verifyNoInteractions(handover, recorder, suggestionResultRepository);
    }

    @Test
    void logsOnlyIssueKeyAndReasonCodeNeverAccountIdsOrSummary_AC_021_7(CapturedOutput output) {
        SuggestionResult row = countdownRow("REMINDER_DUE");
        lenient().when(row.getIssueSummary()).thenReturn("Confidential payroll outage");
        given(jira.commentAuthorsSince(JIRA_ACCOUNT, ISSUE_KEY, COMMENTED_AT)).willReturn(List.of());
        given(jira.assigneeChangesSince(JIRA_ACCOUNT, ISSUE_KEY, COMMENTED_AT))
                .willReturn(List.of(new TrackerAssigneeChange("712020:secret-person", AFTER_COMMENT)));
        given(jira.selfAccountId(JIRA_ACCOUNT)).willReturn("712020:secret-bot");
        given(suggestionResultRepository.stopRunningCountdown(SUGGESTION_ID)).willReturn(1);

        stopCheck().check(row, OPEN_MEDIUM_ISSUE, JIRA_ACCOUNT, NOW);

        assertThat(output)
                .contains(ISSUE_KEY)
                .contains("RESOLVER_ASSIGNED")
                .doesNotContain("712020:secret-person")
                .doesNotContain("712020:secret-bot")
                .doesNotContain("Confidential payroll outage")
                .doesNotContain("secret-token");
    }

    @Test
    void isNotTransactionalSoJiraCallsRunOutsideDatabaseTransactions_AC_018_5() throws Exception {
        Method check = CountdownStopCheck.class.getDeclaredMethod(
                "check", SuggestionResult.class, TrackerIssueState.class, JiraAccount.class, Instant.class);

        assertThat(CountdownStopCheck.class.isAnnotationPresent(Transactional.class))
                .isFalse();
        assertThat(check.isAnnotationPresent(Transactional.class)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2, 3})
    void rejectsAMissingArgumentWithoutReadingJira_AC_018_5(int missing) {
        SuggestionResult row = countdownRow("REMINDER_DUE");

        assertThatThrownBy(() -> stopCheck()
                        .check(
                                missing == 0 ? null : row,
                                missing == 1 ? null : OPEN_MEDIUM_ISSUE,
                                missing == 2 ? null : JIRA_ACCOUNT,
                                missing == 3 ? null : NOW))
                .isInstanceOf(IllegalArgumentException.class);

        verifyNoInteractions(jira, handover, recorder, suggestionResultRepository, ports, jiraAccountLinks);
    }

    @Test
    void ignoresIncompleteCommentsAndAssigneeChangesFromJira_AC_018_5() {
        SuggestionResult row = countdownRow("REMINDER_DUE");
        TrackerIssueState noPriority = new TrackerIssueState("indeterminate", null, null, null, "ITSUP", "software");
        TrackerIssueState blankReporter = new TrackerIssueState("indeterminate", null, null, "  ", "ITSUP", "software");
        given(jira.commentAuthorsSince(JIRA_ACCOUNT, ISSUE_KEY, COMMENTED_AT))
                .willReturn(Arrays.asList(
                        null,
                        new TrackerCommentMeta(null, AFTER_COMMENT),
                        new TrackerCommentMeta(" ", AFTER_COMMENT),
                        new TrackerCommentMeta(REPORTER_JIRA_ID, null)));
        given(jira.assigneeChangesSince(JIRA_ACCOUNT, ISSUE_KEY, COMMENTED_AT))
                .willReturn(Arrays.asList(
                        null,
                        new TrackerAssigneeChange(PERSON_JIRA_ID, null),
                        new TrackerAssigneeChange(null, AFTER_COMMENT),
                        new TrackerAssigneeChange(" ", AFTER_COMMENT)));

        assertThat(stopCheck().check(row, noPriority, JIRA_ACCOUNT, NOW)).isFalse();
        assertThat(stopCheck().check(row, blankReporter, JIRA_ACCOUNT, NOW)).isFalse();

        verify(jira, never()).selfAccountId(any());
        verifyNoInteractions(handover, recorder, suggestionResultRepository, ports, jiraAccountLinks);
    }

    @Test
    void readsFromTheCheckTimeAndTreatsMissingJiraAnswersAsNothingNew_AC_018_5() {
        SuggestionResult row = countdownRow("REMINDER_DUE");
        given(row.getCountdownFrom()).willReturn(null);
        List<TrackerCommentMeta> noComments = null;
        List<TrackerAssigneeChange> noChanges = null;
        given(jira.commentAuthorsSince(JIRA_ACCOUNT, ISSUE_KEY, NOW)).willReturn(noComments);
        given(jira.assigneeChangesSince(JIRA_ACCOUNT, ISSUE_KEY, NOW)).willReturn(noChanges);

        assertThat(stopCheck().check(row, OPEN_MEDIUM_ISSUE, JIRA_ACCOUNT, NOW)).isFalse();

        verifyNoInteractions(handover, recorder, suggestionResultRepository, ports, jiraAccountLinks);
    }

    static Stream<Arguments> resolverLookupsThatFindNoResolver() {
        Map<String, UUID> unlinked = new HashMap<>();
        unlinked.put(RESOLVER_JIRA_ID, null);
        return Stream.of(
                Arguments.of(null, null),
                Arguments.of(Set.of(), null),
                Arguments.of(Set.of(RESOLVER_ID), null),
                Arguments.of(Set.of(RESOLVER_ID), Map.of()),
                Arguments.of(Set.of(RESOLVER_ID), unlinked));
    }

    @ParameterizedTest
    @MethodSource("resolverLookupsThatFindNoResolver")
    void continuesWhenNoCommenterIsALinkedResolver_AC_018_5(Set<UUID> resolvers, Map<String, UUID> linked) {
        SuggestionResult row = countdownRow("REMINDER_DUE");
        given(jira.commentAuthorsSince(JIRA_ACCOUNT, ISSUE_KEY, COMMENTED_AT))
                .willReturn(List.of(new TrackerCommentMeta(RESOLVER_JIRA_ID, AFTER_COMMENT)));
        given(ports.resolvers(PROJECT_ID)).willReturn(resolvers);
        lenient()
                .when(jiraAccountLinks.linkedAccountIds(Set.of(RESOLVER_JIRA_ID)))
                .thenReturn(linked);

        assertThat(stopCheck().check(row, OPEN_MEDIUM_ISSUE, JIRA_ACCOUNT, NOW)).isFalse();

        verifyNoInteractions(handover, recorder, suggestionResultRepository);
    }

    private SuggestionResult countdownRow(String state) {
        SuggestionResult row = mock(SuggestionResult.class);
        lenient().when(row.getId()).thenReturn(SUGGESTION_ID);
        lenient().when(row.getProjectId()).thenReturn(PROJECT_ID);
        lenient().when(row.getJiraIssueKey()).thenReturn(ISSUE_KEY);
        lenient().when(row.getOutcome()).thenReturn(IssueOutcome.WAITING_FOR_REPORTER);
        lenient().when(row.getCountdownState()).thenReturn(state);
        lenient().when(row.getCountdownFrom()).thenReturn(COMMENTED_AT);
        return row;
    }

    private CountdownStopCheck stopCheck() {
        return new CountdownStopCheck(
                jira,
                jiraAccountLinks,
                ports,
                handover,
                recorder,
                suggestionResultRepository,
                new CountdownTransactions());
    }
}
