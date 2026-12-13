package vn.tsolve.tracker.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.lang.reflect.Method;
import java.time.Clock;
import java.time.Duration;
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
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.transaction.annotation.Transactional;
import vn.tsolve.common.workspace.WorkingHours;
import vn.tsolve.common.workspace.WorkingHoursSettings;
import vn.tsolve.tracker.client.TicketTrackerClient;
import vn.tsolve.tracker.dto.ActorType;
import vn.tsolve.tracker.dto.AutoClose;
import vn.tsolve.tracker.dto.IssueOutcome;
import vn.tsolve.tracker.dto.JiraAccount;
import vn.tsolve.tracker.dto.TimelineEvent;
import vn.tsolve.tracker.dto.TimelineEventType;
import vn.tsolve.tracker.dto.TrackerIssueState;
import vn.tsolve.tracker.entity.CountdownPause;
import vn.tsolve.tracker.entity.SuggestionResult;
import vn.tsolve.tracker.exception.JiraRejectedException;
import vn.tsolve.tracker.exception.JiraUnavailableException;
import vn.tsolve.tracker.repository.CountdownPauseRepository;
import vn.tsolve.tracker.repository.SuggestionResultRepository;
import vn.tsolve.tracker.service.IssueAssistRecorder;
import vn.tsolve.tracker.service.JiraServiceAccount;
import vn.tsolve.workspace.hours.WorkingTimeCalculator;

@ExtendWith({MockitoExtension.class, OutputCaptureExtension.class})
class CountdownReminderTest {

    private static final UUID SUGGESTION_ID = UUID.fromString("0c9f3e52-6a41-4d7b-8e2f-91b3c5d7a640");
    private static final UUID PROJECT_ID = UUID.fromString("5b0e7a1c-3f2d-4e8b-9c11-2a7d4f6e8b01");
    private static final String ISSUE_KEY = "ITSUP-42";
    private static final JiraAccount JIRA_ACCOUNT =
            new JiraAccount("https://acme.atlassian.net", "1324a887-45db-1bf4-1e99-ef0ff456d421", "secret-token");
    private static final AutoClose AUTO_CLOSE_ON = new AutoClose(true, 8, 16);
    private static final AutoClose AUTO_CLOSE_OFF = new AutoClose(false, 8, 16);
    private static final WorkingHours DEFAULT_WORKING_HOURS = fakeWorkingHours(WorkingHoursSettings.DEFAULT);
    // Monday 2026-12-14 09:00 Asia/Ho_Chi_Minh (+07:00) = 2026-12-14T02:00:00Z.
    private static final Instant COMMENTED_AT = Instant.parse("2026-12-14T02:00:00Z");
    // Monday 2026-12-14 17:00 Asia/Ho_Chi_Minh (+07:00) = 2026-12-14T10:00:00Z (after 8 working hours).
    private static final Instant NOW = Instant.parse("2026-12-14T10:00:00Z");
    // Wednesday 2026-12-16 15:00 Asia/Ho_Chi_Minh (+07:00) = 2026-12-16T08:00:00Z (Tue 9h + Wed 7h = 16h).
    private static final Instant CLOSE_DUE_FROM_NOW = Instant.parse("2026-12-16T08:00:00Z");
    private static final TrackerIssueState SOFTWARE_ISSUE =
            new TrackerIssueState("indeterminate", "Medium", null, "jira-reporter-1", "ITSUP", "software");
    private static final TrackerIssueState SERVICE_DESK_ISSUE =
            new TrackerIssueState("indeterminate", "Medium", null, "jira-reporter-1", "ITSUP", "service_desk");
    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Mock
    private TicketTrackerClient jira;

    @Mock
    private SuggestionResultRepository suggestionResultRepository;

    @Mock
    private IssueAssistRecorder recorder;

    @Test
    void postsReminderNamingCloseTimeMergesPropertyAndAdvancesToCloseDue_AC_018_1() {
        SuggestionResult row = reminderDueRow();
        ObjectNode existingProperty = MAPPER.createObjectNode()
                .put("commented", COMMENTED_AT.toString())
                .put("extra", 42);
        List<String> expectedParagraphs =
                ReminderText.paragraphs(CLOSE_DUE_FROM_NOW, WorkingHoursSettings.DEFAULT.timeZone());

        given(jira.issueProperty(JIRA_ACCOUNT, ISSUE_KEY, AssistIssueProperty.PROPERTY_KEY))
                .willReturn(Optional.of(existingProperty));
        given(jira.findComment(JIRA_ACCOUNT, ISSUE_KEY, ReminderText.PREFIX)).willReturn(Optional.empty());
        given(jira.addComment(JIRA_ACCOUNT, ISSUE_KEY, expectedParagraphs, false))
                .willReturn("comment-101");
        given(suggestionResultRepository.markReminded(SUGGESTION_ID, NOW, "comment-101", CLOSE_DUE_FROM_NOW))
                .willReturn(1);

        reminderStep().run(row, SOFTWARE_ISSUE, JIRA_ACCOUNT, AUTO_CLOSE_ON, DEFAULT_WORKING_HOURS, NOW);

        ArgumentCaptor<JsonNode> writtenProperty = ArgumentCaptor.forClass(JsonNode.class);
        InOrder order = inOrder(jira, suggestionResultRepository, recorder);
        order.verify(jira).issueProperty(JIRA_ACCOUNT, ISSUE_KEY, AssistIssueProperty.PROPERTY_KEY);
        order.verify(jira).findComment(JIRA_ACCOUNT, ISSUE_KEY, ReminderText.PREFIX);
        order.verify(jira).addComment(JIRA_ACCOUNT, ISSUE_KEY, expectedParagraphs, false);
        order.verify(jira)
                .setIssueProperty(
                        eq(JIRA_ACCOUNT),
                        eq(ISSUE_KEY),
                        eq(AssistIssueProperty.PROPERTY_KEY),
                        writtenProperty.capture());
        order.verify(suggestionResultRepository).markReminded(SUGGESTION_ID, NOW, "comment-101", CLOSE_DUE_FROM_NOW);
        order.verify(recorder)
                .record(
                        ISSUE_KEY,
                        null,
                        null,
                        List.of(new TimelineEvent(
                                TimelineEventType.REMINDED,
                                NOW,
                                ActorType.SYSTEM,
                                null,
                                null,
                                null,
                                null,
                                null,
                                "reminded")));

        assertThat(writtenProperty.getValue().path("commented").asText()).isEqualTo(COMMENTED_AT.toString());
        assertThat(writtenProperty.getValue().path("extra").asInt()).isEqualTo(42);
        assertThat(writtenProperty.getValue().path("reminded").asText()).isEqualTo(NOW.toString());
        assertThat(existingProperty.has("reminded")).isFalse();
    }

    @Test
    void writesPropertyFromNewObjectWhenAssistPropertyAbsent_AC_018_1() {
        SuggestionResult row = reminderDueRow();
        List<String> expectedParagraphs =
                ReminderText.paragraphs(CLOSE_DUE_FROM_NOW, WorkingHoursSettings.DEFAULT.timeZone());

        given(jira.issueProperty(JIRA_ACCOUNT, ISSUE_KEY, AssistIssueProperty.PROPERTY_KEY))
                .willReturn(Optional.empty());
        given(jira.findComment(JIRA_ACCOUNT, ISSUE_KEY, ReminderText.PREFIX)).willReturn(Optional.empty());
        given(jira.addComment(JIRA_ACCOUNT, ISSUE_KEY, expectedParagraphs, false))
                .willReturn("comment-102");
        given(suggestionResultRepository.markReminded(SUGGESTION_ID, NOW, "comment-102", CLOSE_DUE_FROM_NOW))
                .willReturn(1);

        reminderStep().run(row, SOFTWARE_ISSUE, JIRA_ACCOUNT, AUTO_CLOSE_ON, DEFAULT_WORKING_HOURS, NOW);

        ArgumentCaptor<JsonNode> writtenProperty = ArgumentCaptor.forClass(JsonNode.class);
        verify(jira)
                .setIssueProperty(
                        eq(JIRA_ACCOUNT),
                        eq(ISSUE_KEY),
                        eq(AssistIssueProperty.PROPERTY_KEY),
                        writtenProperty.capture());
        assertThat(writtenProperty.getValue().size()).isEqualTo(1);
        assertThat(writtenProperty.getValue().path("reminded").asText()).isEqualTo(NOW.toString());
    }

    @Test
    void adoptsRemindedPropertyTimeWithoutPostingOnRestoredDatabase_AC_018_7_row_88() {
        SuggestionResult row = reminderDueRow();
        // Earlier reminder on Monday 13:00 (+07:00) = 06:00Z -> +16h working time = Wednesday 11:00 (+07:00) = 04:00Z.
        Instant earlierRemindedAt = Instant.parse("2026-12-14T06:00:00Z");
        Instant expectedCloseDue = DEFAULT_WORKING_HOURS.plus(earlierRemindedAt, Duration.ofHours(16));
        ObjectNode existingProperty = MAPPER.createObjectNode()
                .put("commented", COMMENTED_AT.toString())
                .put("reminded", earlierRemindedAt.toString());

        given(jira.issueProperty(JIRA_ACCOUNT, ISSUE_KEY, AssistIssueProperty.PROPERTY_KEY))
                .willReturn(Optional.of(existingProperty));
        given(suggestionResultRepository.markReminded(SUGGESTION_ID, earlierRemindedAt, null, expectedCloseDue))
                .willReturn(1);

        reminderStep().run(row, SOFTWARE_ISSUE, JIRA_ACCOUNT, AUTO_CLOSE_ON, DEFAULT_WORKING_HOURS, NOW);

        verify(jira, never()).findComment(any(), any(), any());
        verify(jira, never()).addComment(any(), any(), anyList(), anyBoolean());
        verify(jira, never()).setIssueProperty(any(), any(), any(), any());
        verify(suggestionResultRepository).markReminded(SUGGESTION_ID, earlierRemindedAt, null, expectedCloseDue);
        verify(recorder)
                .record(
                        ISSUE_KEY,
                        null,
                        null,
                        List.of(new TimelineEvent(
                                TimelineEventType.REMINDED,
                                earlierRemindedAt,
                                ActorType.SYSTEM,
                                null,
                                null,
                                null,
                                null,
                                null,
                                "reminded")));
    }

    @Test
    void adoptsNonTimestampRemindedPropertyWithoutPostingSecondReminder_AC_018_7_row_88() {
        SuggestionResult row = reminderDueRow();
        ObjectNode existingProperty = MAPPER.createObjectNode().put("reminded", true);

        given(jira.issueProperty(JIRA_ACCOUNT, ISSUE_KEY, AssistIssueProperty.PROPERTY_KEY))
                .willReturn(Optional.of(existingProperty));
        given(suggestionResultRepository.markReminded(SUGGESTION_ID, NOW, null, CLOSE_DUE_FROM_NOW))
                .willReturn(1);

        reminderStep().run(row, SOFTWARE_ISSUE, JIRA_ACCOUNT, AUTO_CLOSE_ON, DEFAULT_WORKING_HOURS, NOW);

        verify(jira, never()).findComment(any(), any(), any());
        verify(jira, never()).addComment(any(), any(), anyList(), anyBoolean());
        verify(jira, never()).setIssueProperty(any(), any(), any(), any());
        verify(suggestionResultRepository).markReminded(SUGGESTION_ID, NOW, null, CLOSE_DUE_FROM_NOW);
    }

    @Test
    void postsReminderWhenRemindedFieldInPropertyIsNull_AC_018_7() {
        SuggestionResult row = reminderDueRow();
        ObjectNode existingProperty = MAPPER.createObjectNode().put("commented", COMMENTED_AT.toString());
        existingProperty.putNull("reminded");
        List<String> expectedParagraphs =
                ReminderText.paragraphs(CLOSE_DUE_FROM_NOW, WorkingHoursSettings.DEFAULT.timeZone());

        given(jira.issueProperty(JIRA_ACCOUNT, ISSUE_KEY, AssistIssueProperty.PROPERTY_KEY))
                .willReturn(Optional.of(existingProperty));
        given(jira.findComment(JIRA_ACCOUNT, ISSUE_KEY, ReminderText.PREFIX)).willReturn(Optional.empty());
        given(jira.addComment(JIRA_ACCOUNT, ISSUE_KEY, expectedParagraphs, false))
                .willReturn("comment-103");
        given(suggestionResultRepository.markReminded(SUGGESTION_ID, NOW, "comment-103", CLOSE_DUE_FROM_NOW))
                .willReturn(1);

        reminderStep().run(row, SOFTWARE_ISSUE, JIRA_ACCOUNT, AUTO_CLOSE_ON, DEFAULT_WORKING_HOURS, NOW);

        verify(jira).addComment(JIRA_ACCOUNT, ISSUE_KEY, expectedParagraphs, false);
        verify(suggestionResultRepository).markReminded(SUGGESTION_ID, NOW, "comment-103", CLOSE_DUE_FROM_NOW);
    }

    @Test
    void adoptsExistingReminderCommentFoundByPrefixWithoutPosting_AC_018_7_row_87() {
        SuggestionResult row = reminderDueRow();
        ObjectNode existingProperty = MAPPER.createObjectNode().put("commented", COMMENTED_AT.toString());

        given(jira.issueProperty(JIRA_ACCOUNT, ISSUE_KEY, AssistIssueProperty.PROPERTY_KEY))
                .willReturn(Optional.of(existingProperty));
        given(jira.findComment(JIRA_ACCOUNT, ISSUE_KEY, ReminderText.PREFIX)).willReturn(Optional.of("comment-900"));
        given(suggestionResultRepository.markReminded(SUGGESTION_ID, NOW, "comment-900", CLOSE_DUE_FROM_NOW))
                .willReturn(1);

        reminderStep().run(row, SOFTWARE_ISSUE, JIRA_ACCOUNT, AUTO_CLOSE_ON, DEFAULT_WORKING_HOURS, NOW);

        ArgumentCaptor<JsonNode> writtenProperty = ArgumentCaptor.forClass(JsonNode.class);
        verify(jira, never()).addComment(any(), any(), anyList(), anyBoolean());
        verify(jira)
                .setIssueProperty(
                        eq(JIRA_ACCOUNT),
                        eq(ISSUE_KEY),
                        eq(AssistIssueProperty.PROPERTY_KEY),
                        writtenProperty.capture());
        assertThat(writtenProperty.getValue().path("commented").asText()).isEqualTo(COMMENTED_AT.toString());
        assertThat(writtenProperty.getValue().path("reminded").asText()).isEqualTo(NOW.toString());
        verify(suggestionResultRepository).markReminded(SUGGESTION_ID, NOW, "comment-900", CLOSE_DUE_FROM_NOW);
        verify(recorder)
                .record(
                        ISSUE_KEY,
                        null,
                        null,
                        List.of(new TimelineEvent(
                                TimelineEventType.REMINDED,
                                NOW,
                                ActorType.SYSTEM,
                                null,
                                null,
                                null,
                                null,
                                null,
                                "reminded")));
    }

    @Test
    void retriesPropertyWriteFailureNextTickAndAdoptsCommentWithoutReposting_AC_018_7_row_87() {
        Instant tick1 = NOW;
        Instant tick2 = NOW.plus(Duration.ofMinutes(15));
        Instant closeDueTick2 = DEFAULT_WORKING_HOURS.plus(tick2, Duration.ofHours(16));
        SuggestionResult row = reminderDueRow();
        CountdownPauseRepository pauseRepository = mock(CountdownPauseRepository.class);
        JiraServiceAccount serviceAccount = mock(JiraServiceAccount.class);
        IssueAssistPorts ports = mock(IssueAssistPorts.class);
        CountdownStopCheck stopCheck = mock(CountdownStopCheck.class);
        CountdownCloseStep closeStep = mock(CountdownCloseStep.class);

        ObjectNode commentedOnly = MAPPER.createObjectNode().put("commented", COMMENTED_AT.toString());
        List<String> expectedParagraphs =
                ReminderText.paragraphs(CLOSE_DUE_FROM_NOW, WorkingHoursSettings.DEFAULT.timeZone());

        given(ports.workingHours()).willReturn(Optional.of(DEFAULT_WORKING_HOURS));
        given(ports.isWorkspaceSuspended()).willReturn(false);
        given(ports.autoClose(PROJECT_ID)).willReturn(AUTO_CLOSE_ON);
        given(serviceAccount.current()).willReturn(Optional.of(JIRA_ACCOUNT));
        given(pauseRepository.findBySingletonTrue()).willReturn(Optional.empty());
        given(suggestionResultRepository.findPendingCountdowns(any(Pageable.class)))
                .willReturn(List.of());
        given(suggestionResultRepository.findDueCountdowns(any(), eq(PageRequest.of(0, 50))))
                .willReturn(List.of(row));
        given(suggestionResultRepository.claimCountdown(eq(SUGGESTION_ID), eq("REMINDER_DUE"), any(), any()))
                .willReturn(1);
        given(jira.issueState(JIRA_ACCOUNT, ISSUE_KEY)).willReturn(SOFTWARE_ISSUE);
        given(stopCheck.check(eq(row), eq(SOFTWARE_ISSUE), eq(JIRA_ACCOUNT), any()))
                .willReturn(false);
        given(jira.issueProperty(JIRA_ACCOUNT, ISSUE_KEY, AssistIssueProperty.PROPERTY_KEY))
                .willReturn(Optional.of(commentedOnly));
        given(jira.findComment(JIRA_ACCOUNT, ISSUE_KEY, ReminderText.PREFIX)).willReturn(Optional.empty());
        given(jira.addComment(JIRA_ACCOUNT, ISSUE_KEY, expectedParagraphs, false))
                .willReturn("comment-900");
        doThrow(new JiraUnavailableException(503))
                .when(jira)
                .setIssueProperty(eq(JIRA_ACCOUNT), eq(ISSUE_KEY), eq(AssistIssueProperty.PROPERTY_KEY), any());

        CountdownServiceImpl countdown = new CountdownServiceImpl(
                suggestionResultRepository,
                pauseRepository,
                serviceAccount,
                jira,
                ports,
                stopCheck,
                reminderStep(),
                closeStep,
                new CountdownTransactions(),
                Clock.fixed(tick1, ZoneOffset.UTC));

        // Tick 1: comment posted, property write fails with 503 -> nothing recorded in DB, row retried next tick.
        countdown.tick(tick1);

        verify(suggestionResultRepository)
                .recordAttemptAndHoldUntil(eq(SUGGESTION_ID), eq(tick1.plus(Duration.ofMinutes(15))));
        verify(suggestionResultRepository, never()).markReminded(any(), any(), any(), any());
        verifyNoInteractions(recorder, closeStep);

        // Tick 2: findComment finds the existing reminder -> no second post, property written, row becomes CLOSE_DUE.
        doReturn(Optional.of("comment-900")).when(jira).findComment(JIRA_ACCOUNT, ISSUE_KEY, ReminderText.PREFIX);
        doNothing()
                .when(jira)
                .setIssueProperty(eq(JIRA_ACCOUNT), eq(ISSUE_KEY), eq(AssistIssueProperty.PROPERTY_KEY), any());
        given(suggestionResultRepository.markReminded(SUGGESTION_ID, tick2, "comment-900", closeDueTick2))
                .willReturn(1);

        countdown.tick(tick2);

        verify(jira, times(1)).addComment(any(), any(), anyList(), anyBoolean());
        verify(suggestionResultRepository).markReminded(SUGGESTION_ID, tick2, "comment-900", closeDueTick2);
        verify(recorder)
                .record(
                        ISSUE_KEY,
                        null,
                        null,
                        List.of(new TimelineEvent(
                                TimelineEventType.REMINDED,
                                tick2,
                                ActorType.SYSTEM,
                                null,
                                null,
                                null,
                                null,
                                null,
                                "reminded")));
    }

    @Test
    void postsCustomerVisibleReminderOnServiceDeskProject_TR9_AC_016_4_row_100() {
        SuggestionResult row = reminderDueRow();
        List<String> expectedParagraphs =
                ReminderText.paragraphs(CLOSE_DUE_FROM_NOW, WorkingHoursSettings.DEFAULT.timeZone());

        given(jira.issueProperty(JIRA_ACCOUNT, ISSUE_KEY, AssistIssueProperty.PROPERTY_KEY))
                .willReturn(Optional.empty());
        given(jira.findComment(JIRA_ACCOUNT, ISSUE_KEY, ReminderText.PREFIX)).willReturn(Optional.empty());
        given(jira.addComment(JIRA_ACCOUNT, ISSUE_KEY, expectedParagraphs, true))
                .willReturn("comment-jsm-1");
        given(suggestionResultRepository.markReminded(SUGGESTION_ID, NOW, "comment-jsm-1", CLOSE_DUE_FROM_NOW))
                .willReturn(1);

        reminderStep().run(row, SERVICE_DESK_ISSUE, JIRA_ACCOUNT, AUTO_CLOSE_ON, DEFAULT_WORKING_HOURS, NOW);

        verify(jira).addComment(JIRA_ACCOUNT, ISSUE_KEY, expectedParagraphs, true);
        verify(suggestionResultRepository).markReminded(SUGGESTION_ID, NOW, "comment-jsm-1", CLOSE_DUE_FROM_NOW);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"software", "business"})
    void postsStandardCommentWhenProjectIsNotServiceDesk_TR9_row_100(String projectTypeKey) {
        SuggestionResult row = reminderDueRow();
        TrackerIssueState nonJsmIssue =
                new TrackerIssueState("indeterminate", "Medium", null, "jira-reporter-1", "ITSUP", projectTypeKey);
        List<String> expectedParagraphs =
                ReminderText.paragraphs(CLOSE_DUE_FROM_NOW, WorkingHoursSettings.DEFAULT.timeZone());

        given(jira.issueProperty(JIRA_ACCOUNT, ISSUE_KEY, AssistIssueProperty.PROPERTY_KEY))
                .willReturn(Optional.empty());
        given(jira.findComment(JIRA_ACCOUNT, ISSUE_KEY, ReminderText.PREFIX)).willReturn(Optional.empty());
        given(jira.addComment(JIRA_ACCOUNT, ISSUE_KEY, expectedParagraphs, false))
                .willReturn("comment-std-1");
        given(suggestionResultRepository.markReminded(SUGGESTION_ID, NOW, "comment-std-1", CLOSE_DUE_FROM_NOW))
                .willReturn(1);

        reminderStep().run(row, nonJsmIssue, JIRA_ACCOUNT, AUTO_CLOSE_ON, DEFAULT_WORKING_HOURS, NOW);

        verify(jira).addComment(JIRA_ACCOUNT, ISSUE_KEY, expectedParagraphs, false);
    }

    @Test
    void retriesStepWithoutPostingOrRecordingWhenPropertyReadFails_AC_018_7() {
        SuggestionResult row = reminderDueRow();
        CountdownPauseRepository pauseRepository = mock(CountdownPauseRepository.class);
        JiraServiceAccount serviceAccount = mock(JiraServiceAccount.class);
        IssueAssistPorts ports = mock(IssueAssistPorts.class);
        CountdownStopCheck stopCheck = mock(CountdownStopCheck.class);
        CountdownCloseStep closeStep = mock(CountdownCloseStep.class);

        given(ports.workingHours()).willReturn(Optional.of(DEFAULT_WORKING_HOURS));
        given(ports.isWorkspaceSuspended()).willReturn(false);
        given(ports.autoClose(PROJECT_ID)).willReturn(AUTO_CLOSE_ON);
        given(serviceAccount.current()).willReturn(Optional.of(JIRA_ACCOUNT));
        given(pauseRepository.findBySingletonTrue()).willReturn(Optional.empty());
        given(suggestionResultRepository.findPendingCountdowns(any(Pageable.class)))
                .willReturn(List.of());
        given(suggestionResultRepository.findDueCountdowns(NOW, PageRequest.of(0, 50)))
                .willReturn(List.of(row));
        given(suggestionResultRepository.claimCountdown(
                        SUGGESTION_ID, "REMINDER_DUE", NOW, NOW.plus(Duration.ofMinutes(12))))
                .willReturn(1);
        given(jira.issueState(JIRA_ACCOUNT, ISSUE_KEY)).willReturn(SOFTWARE_ISSUE);
        given(stopCheck.check(row, SOFTWARE_ISSUE, JIRA_ACCOUNT, NOW)).willReturn(false);
        doThrow(new JiraUnavailableException(503))
                .when(jira)
                .issueProperty(JIRA_ACCOUNT, ISSUE_KEY, AssistIssueProperty.PROPERTY_KEY);

        CountdownServiceImpl countdown = new CountdownServiceImpl(
                suggestionResultRepository,
                pauseRepository,
                serviceAccount,
                jira,
                ports,
                stopCheck,
                reminderStep(),
                closeStep,
                new CountdownTransactions(),
                Clock.fixed(NOW, ZoneOffset.UTC));

        countdown.tick(NOW);

        verify(jira, never()).findComment(any(), any(), any());
        verify(jira, never()).addComment(any(), any(), anyList(), anyBoolean());
        verify(jira, never()).setIssueProperty(any(), any(), any(), any());
        verify(suggestionResultRepository)
                .recordAttemptAndHoldUntil(eq(SUGGESTION_ID), eq(NOW.plus(Duration.ofMinutes(15))));
        verify(suggestionResultRepository, never()).markReminded(any(), any(), any(), any());
        verifyNoInteractions(recorder, closeStep);
    }

    @Test
    void propagatesPropertyWriteRejectionWithoutRecording_AC_018_7() {
        SuggestionResult row = reminderDueRow();
        List<String> expectedParagraphs =
                ReminderText.paragraphs(CLOSE_DUE_FROM_NOW, WorkingHoursSettings.DEFAULT.timeZone());

        given(jira.issueProperty(JIRA_ACCOUNT, ISSUE_KEY, AssistIssueProperty.PROPERTY_KEY))
                .willReturn(Optional.empty());
        given(jira.findComment(JIRA_ACCOUNT, ISSUE_KEY, ReminderText.PREFIX)).willReturn(Optional.empty());
        given(jira.addComment(JIRA_ACCOUNT, ISSUE_KEY, expectedParagraphs, false))
                .willReturn("comment-403");
        doThrow(new JiraRejectedException(403))
                .when(jira)
                .setIssueProperty(eq(JIRA_ACCOUNT), eq(ISSUE_KEY), eq(AssistIssueProperty.PROPERTY_KEY), any());

        assertThatThrownBy(() -> reminderStep()
                        .run(row, SOFTWARE_ISSUE, JIRA_ACCOUNT, AUTO_CLOSE_ON, DEFAULT_WORKING_HOURS, NOW))
                .isInstanceOfSatisfying(JiraRejectedException.class, e -> assertThat(e.getStatus())
                        .isEqualTo(403));

        verifyNoInteractions(suggestionResultRepository, recorder);
    }

    @Test
    void pausesCountdownWhenPropertyReadGets401_AC_018_6() {
        SuggestionResult row = reminderDueRow();
        CountdownPauseRepository pauseRepository = mock(CountdownPauseRepository.class);
        JiraServiceAccount serviceAccount = mock(JiraServiceAccount.class);
        IssueAssistPorts ports = mock(IssueAssistPorts.class);
        CountdownStopCheck stopCheck = mock(CountdownStopCheck.class);
        CountdownCloseStep closeStep = mock(CountdownCloseStep.class);

        given(ports.workingHours()).willReturn(Optional.of(DEFAULT_WORKING_HOURS));
        given(ports.isWorkspaceSuspended()).willReturn(false);
        given(ports.autoClose(PROJECT_ID)).willReturn(AUTO_CLOSE_ON);
        given(serviceAccount.current()).willReturn(Optional.of(JIRA_ACCOUNT));
        given(pauseRepository.findBySingletonTrue()).willReturn(Optional.empty());
        given(pauseRepository.findBySingletonTrueForUpdate()).willReturn(Optional.of(CountdownPause.unpaused()));
        given(suggestionResultRepository.findPendingCountdowns(any(Pageable.class)))
                .willReturn(List.of());
        given(suggestionResultRepository.findDueCountdowns(NOW, PageRequest.of(0, 50)))
                .willReturn(List.of(row));
        given(suggestionResultRepository.claimCountdown(
                        SUGGESTION_ID, "REMINDER_DUE", NOW, NOW.plus(Duration.ofMinutes(12))))
                .willReturn(1);
        given(jira.issueState(JIRA_ACCOUNT, ISSUE_KEY)).willReturn(SOFTWARE_ISSUE);
        given(stopCheck.check(row, SOFTWARE_ISSUE, JIRA_ACCOUNT, NOW)).willReturn(false);
        doThrow(new JiraRejectedException(401))
                .when(jira)
                .issueProperty(JIRA_ACCOUNT, ISSUE_KEY, AssistIssueProperty.PROPERTY_KEY);

        CountdownServiceImpl countdown = new CountdownServiceImpl(
                suggestionResultRepository,
                pauseRepository,
                serviceAccount,
                jira,
                ports,
                stopCheck,
                reminderStep(),
                closeStep,
                new CountdownTransactions(),
                Clock.fixed(NOW, ZoneOffset.UTC));

        countdown.tick(NOW);

        ArgumentCaptor<CountdownPause> savedPause = ArgumentCaptor.forClass(CountdownPause.class);
        verify(pauseRepository).save(savedPause.capture());
        assertThat(savedPause.getValue().getJiraLostAt()).isEqualTo(NOW);
        verify(suggestionResultRepository).releaseClaim(SUGGESTION_ID);
        verify(jira, never()).addComment(any(), any(), anyList(), anyBoolean());
        verifyNoInteractions(recorder, closeStep);
    }

    @Test
    void postsNothingAndSkipsClaimWhenAutoCloseOffAtDueTime_AC_018_3() {
        SuggestionResult row = reminderDueRow();
        CountdownPauseRepository pauseRepository = mock(CountdownPauseRepository.class);
        JiraServiceAccount serviceAccount = mock(JiraServiceAccount.class);
        IssueAssistPorts ports = mock(IssueAssistPorts.class);
        CountdownStopCheck stopCheck = mock(CountdownStopCheck.class);
        CountdownCloseStep closeStep = mock(CountdownCloseStep.class);

        given(ports.workingHours()).willReturn(Optional.of(DEFAULT_WORKING_HOURS));
        given(ports.isWorkspaceSuspended()).willReturn(false);
        given(ports.autoClose(PROJECT_ID)).willReturn(AUTO_CLOSE_OFF);
        given(serviceAccount.current()).willReturn(Optional.of(JIRA_ACCOUNT));
        given(pauseRepository.findBySingletonTrue()).willReturn(Optional.empty());
        given(suggestionResultRepository.findPendingCountdowns(any(Pageable.class)))
                .willReturn(List.of());
        given(suggestionResultRepository.findDueCountdowns(NOW, PageRequest.of(0, 50)))
                .willReturn(List.of(row));

        CountdownServiceImpl countdown = new CountdownServiceImpl(
                suggestionResultRepository,
                pauseRepository,
                serviceAccount,
                jira,
                ports,
                stopCheck,
                reminderStep(),
                closeStep,
                new CountdownTransactions(),
                Clock.fixed(NOW, ZoneOffset.UTC));

        countdown.tick(NOW);

        verify(suggestionResultRepository, never()).claimCountdown(any(), any(), any(), any());
        verify(suggestionResultRepository, never()).releaseClaim(any());
        verify(suggestionResultRepository, never()).markReminded(any(), any(), any(), any());
        verifyNoInteractions(jira, stopCheck, recorder, closeStep);
    }

    @Test
    void postsNothingWhenReminderStepCalledDirectlyWithAutoCloseOff_AC_018_3() {
        SuggestionResult row = reminderDueRow();

        reminderStep().run(row, SOFTWARE_ISSUE, JIRA_ACCOUNT, AUTO_CLOSE_OFF, DEFAULT_WORKING_HOURS, NOW);

        verifyNoInteractions(jira, suggestionResultRepository, recorder);
    }

    @Test
    void skipsRecordingRemindedEventWhenRowWasStoppedOrAnsweredConcurrently_AC_018_1() {
        SuggestionResult row = reminderDueRow();
        given(jira.issueProperty(JIRA_ACCOUNT, ISSUE_KEY, AssistIssueProperty.PROPERTY_KEY))
                .willReturn(Optional.of(MAPPER.createObjectNode().put("reminded", NOW.toString())));
        given(suggestionResultRepository.markReminded(SUGGESTION_ID, NOW, null, CLOSE_DUE_FROM_NOW))
                .willReturn(0);

        reminderStep().run(row, SOFTWARE_ISSUE, JIRA_ACCOUNT, AUTO_CLOSE_ON, DEFAULT_WORKING_HOURS, NOW);

        verify(suggestionResultRepository).markReminded(SUGGESTION_ID, NOW, null, CLOSE_DUE_FROM_NOW);
        verifyNoInteractions(recorder);
    }

    @Test
    void logsOnlyIssueKeyAndStateNeverCommentTextSummaryOrToken_AC_021_7(CapturedOutput output) {
        SuggestionResult row = reminderDueRow();
        lenient().when(row.getIssueSummary()).thenReturn("Confidential payroll outage");
        List<String> expectedParagraphs =
                ReminderText.paragraphs(CLOSE_DUE_FROM_NOW, WorkingHoursSettings.DEFAULT.timeZone());

        given(jira.issueProperty(JIRA_ACCOUNT, ISSUE_KEY, AssistIssueProperty.PROPERTY_KEY))
                .willReturn(Optional.empty());
        given(jira.findComment(JIRA_ACCOUNT, ISSUE_KEY, ReminderText.PREFIX)).willReturn(Optional.empty());
        given(jira.addComment(JIRA_ACCOUNT, ISSUE_KEY, expectedParagraphs, false))
                .willReturn("comment-log-1");
        given(suggestionResultRepository.markReminded(SUGGESTION_ID, NOW, "comment-log-1", CLOSE_DUE_FROM_NOW))
                .willReturn(1);

        reminderStep().run(row, SOFTWARE_ISSUE, JIRA_ACCOUNT, AUTO_CLOSE_ON, DEFAULT_WORKING_HOURS, NOW);

        assertThat(output)
                .contains(ISSUE_KEY)
                .contains("CLOSE_DUE")
                .doesNotContain("Confidential payroll outage")
                .doesNotContain("we have not heard back")
                .doesNotContain("jira-reporter-1")
                .doesNotContain("secret-token");
    }

    @Test
    void isNotTransactionalSoJiraCallsRunOutsideDatabaseTransactions_AC_018_1() throws Exception {
        Method run = CountdownReminderStep.class.getDeclaredMethod(
                "run",
                SuggestionResult.class,
                TrackerIssueState.class,
                JiraAccount.class,
                AutoClose.class,
                WorkingHours.class,
                Instant.class);

        assertThat(CountdownReminderStep.class.isAnnotationPresent(Transactional.class))
                .isFalse();
        assertThat(run.isAnnotationPresent(Transactional.class)).isFalse();
        assertThat(AssistIssueProperty.class.isAnnotationPresent(Transactional.class))
                .isFalse();
    }

    private SuggestionResult reminderDueRow() {
        SuggestionResult row = mock(SuggestionResult.class);
        lenient().when(row.getId()).thenReturn(SUGGESTION_ID);
        lenient().when(row.getProjectId()).thenReturn(PROJECT_ID);
        lenient().when(row.getJiraIssueKey()).thenReturn(ISSUE_KEY);
        lenient().when(row.getOutcome()).thenReturn(IssueOutcome.WAITING_FOR_REPORTER);
        lenient().when(row.getCountdownState()).thenReturn("REMINDER_DUE");
        lenient().when(row.getCountdownFrom()).thenReturn(COMMENTED_AT);
        lenient().when(row.getCountdownDueAt()).thenReturn(NOW);
        return row;
    }

    private CountdownReminderStep reminderStep() {
        return new CountdownReminderStep(
                jira, new AssistIssueProperty(jira), suggestionResultRepository, recorder, new CountdownTransactions());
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
}
