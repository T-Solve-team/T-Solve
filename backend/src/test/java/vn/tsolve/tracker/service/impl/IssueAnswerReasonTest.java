package vn.tsolve.tracker.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ApplicationEventPublisher;
import vn.tsolve.common.exception.CodedException;
import vn.tsolve.tracker.client.TicketTrackerClient;
import vn.tsolve.tracker.dto.AnswerKind;
import vn.tsolve.tracker.dto.IssueOutcome;
import vn.tsolve.tracker.dto.JiraAccount;
import vn.tsolve.tracker.dto.TimelineEvent;
import vn.tsolve.tracker.dto.TimelineEventType;
import vn.tsolve.tracker.dto.TrackerIssueState;
import vn.tsolve.tracker.entity.IssueAnswerToken;
import vn.tsolve.tracker.entity.IssueAssistEvent;
import vn.tsolve.tracker.entity.SuggestionResult;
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
class IssueAnswerReasonTest {

    private static final UUID SUGGESTION_ID = UUID.fromString("0c9f3e52-6a41-4d7b-8e2f-91b3c5d7a640");
    private static final String KEY = "ITSUP-1";
    private static final String TOKEN = "n".repeat(43);
    private static final String REASON = "Still drops after the update.";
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
        token(AnswerKind.NOT_SOLVED, Instant.parse("2026-12-14T09:00:00Z"));
        row = mock(SuggestionResult.class);
        given(row.getId()).willReturn(SUGGESTION_ID);
        given(row.getJiraIssueKey()).willReturn(KEY);
        given(row.getOutcome()).willReturn(IssueOutcome.HANDED_TO_PERSON);
        given(repository.findById(SUGGESTION_ID)).willReturn(Optional.of(row));
        given(repository.markReasonGiven(eq(SUGGESTION_ID), any())).willReturn(1);
        given(serviceAccount.current()).willReturn(Optional.of(ACCOUNT));
        given(jira.findComment(ACCOUNT, KEY, IssueAnswerServiceImpl.REASON_COMMENT_PREFIX))
                .willReturn(Optional.empty());
        given(jira.issueState(ACCOUNT, KEY))
                .willReturn(new TrackerIssueState("indeterminate", "Medium", null, "acc", "ITSUP", "service_desk"));
    }

    @Test
    void storesTheReasonOnceOnTheTimelineAndPostsIt_AC_017_3() {
        service().reason(TOKEN, REASON);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<TimelineEvent>> recorded = ArgumentCaptor.forClass(List.class);
        verify(recorder).record(eq(KEY), eq(null), eq(null), recorded.capture());
        assertThat(recorded.getValue()).singleElement().satisfies(event -> {
            assertThat(event.type()).isEqualTo(TimelineEventType.ANSWERED);
            assertThat(event.reason()).isEqualTo("REPORTER_REASON");
            assertThat(event.text()).isEqualTo(REASON);
        });
        verify(jira).addComment(ACCOUNT, KEY, List.of("Reporter's reason (via T-Solve): \"" + REASON + "\""), true);
    }

    @Test
    void refusesASolvedToken_E116() {
        token(AnswerKind.SOLVED, Instant.parse("2026-12-14T09:00:00Z"));

        assertThatThrownBy(() -> service().reason(TOKEN, REASON)).isInstanceOf(IssueAnswerException.class);
        verifyNoInteractions(recorder, jira);
    }

    @Test
    void refusesATokenNotOpenedYet_E116() {
        token(AnswerKind.NOT_SOLVED, null);

        assertThatThrownBy(() -> service().reason(TOKEN, REASON)).isInstanceOf(IssueAnswerException.class);
        verifyNoInteractions(recorder, jira);
    }

    @Test
    void refusesASecondReasonAlsoWhenTwoArriveAtOnce_E116() {
        given(row.getReasonAt()).willReturn(Instant.parse("2026-12-14T09:05:00Z"), (Instant) null);
        given(repository.markReasonGiven(eq(SUGGESTION_ID), any())).willReturn(0);

        assertThatThrownBy(() -> service().reason(TOKEN, REASON)).isInstanceOf(IssueAnswerException.class);
        assertThatThrownBy(() -> service().reason(TOKEN, REASON)).isInstanceOf(IssueAnswerException.class);

        verifyNoInteractions(recorder, jira);
    }

    @Test
    void refusesAnEmptyOrTooLongReason_AC_017_3() {
        for (String empty : new String[] {null, "  \n "}) {
            assertThatThrownBy(() -> service().reason(TOKEN, empty))
                    .isInstanceOfSatisfying(
                            CodedException.class, e -> assertThat(e.getCode()).isEqualTo("MSG01"));
        }
        assertThatThrownBy(() -> service().reason(TOKEN, "x".repeat(501)))
                .isInstanceOfSatisfying(
                        CodedException.class, e -> assertThat(e.getCode()).isEqualTo("MSG02"));
        assertThat(IssueAnswerServiceImpl.oneLine("x".repeat(500))).hasSize(500);
        verifyNoInteractions(recorder);
    }

    @Test
    void joinsLinesIntoOneAndKeepsMarkupAsText_E115() {
        assertThat(IssueAnswerServiceImpl.oneLine("  First line\r\n\n  second <b>line</b>  "))
                .isEqualTo("First line second <b>line</b>");
    }

    @Test
    void keepsTheReasonWhenJiraIsDownOrRefusesAndNeverLogsIt_AC_017_3_AC_021_7(CapturedOutput output) {
        given(jira.issueState(ACCOUNT, KEY))
                .willThrow(new JiraUnavailableException(503))
                .willThrow(new JiraRejectedException(403));

        service().reason(TOKEN, REASON);
        service().reason(TOKEN, REASON);

        verify(recorder, times(2)).record(eq(KEY), eq(null), eq(null), any());
        verify(followUps).enqueue(SUGGESTION_ID, KEY);
        assertThat(output).contains(KEY).doesNotContain(REASON).doesNotContain(TOKEN);
    }

    @Test
    void theFollowUpPostsAStoredReasonOnlyOnce_AC_017_3() {
        given(row.getReasonAt()).willReturn(Instant.parse("2026-12-14T09:05:00Z"));
        IssueAssistEvent answered = mock(IssueAssistEvent.class);
        IssueAssistEvent stored = mock(IssueAssistEvent.class);
        given(stored.getReason()).willReturn("REPORTER_REASON");
        given(stored.getText()).willReturn(REASON);
        given(eventRepository.findBySuggestionIdOrderByOccurredAtAscIdAsc(SUGGESTION_ID))
                .willReturn(List.of(answered, stored));

        service().finish(SUGGESTION_ID);
        given(jira.findComment(ACCOUNT, KEY, IssueAnswerServiceImpl.REASON_COMMENT_PREFIX))
                .willReturn(Optional.of("10050"));
        service().finish(SUGGESTION_ID);
        given(serviceAccount.current()).willReturn(Optional.empty());
        service().finish(SUGGESTION_ID);

        verify(jira).addComment(eq(ACCOUNT), eq(KEY), any(), anyBoolean());
        verifyNoInteractions(handover);
    }

    private void token(AnswerKind kind, Instant usedAt) {
        IssueAnswerToken token = mock(IssueAnswerToken.class);
        given(token.getSuggestionId()).willReturn(SUGGESTION_ID);
        given(token.getKind()).willReturn(kind);
        given(token.getUsedAt()).willReturn(usedAt);
        given(tokens.find(TOKEN)).willReturn(Optional.of(token));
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
