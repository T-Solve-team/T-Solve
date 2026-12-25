package vn.tsolve.tracker.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import vn.tsolve.tracker.client.TicketTrackerClient;
import vn.tsolve.tracker.dto.CommentRun;
import vn.tsolve.tracker.dto.IssueOutcome;
import vn.tsolve.tracker.dto.JiraAccount;
import vn.tsolve.tracker.dto.TimelineEvent;
import vn.tsolve.tracker.dto.TimelineEventType;
import vn.tsolve.tracker.dto.TrackerIssueState;
import vn.tsolve.tracker.entity.SuggestionResult;
import vn.tsolve.tracker.exception.JiraUnavailableException;
import vn.tsolve.tracker.repository.SuggestionResultRepository;
import vn.tsolve.tracker.service.IssueAssistRecorder;
import vn.tsolve.tracker.service.JiraServiceAccount;

@ExtendWith({MockitoExtension.class, OutputCaptureExtension.class})
@MockitoSettings(strictness = Strictness.LENIENT)
class AutomaticCommentPosterImplTest {

    private static final UUID SUGGESTION_ID = UUID.fromString("0c9f3e52-6a41-4d7b-8e2f-91b3c5d7a640");
    private static final String KEY = "ITSUP-1";
    private static final JiraAccount ACCOUNT =
            new JiraAccount("https://acme.atlassian.net", "1324a887-45db-1bf4-1e99-ef0ff456d421", "secret-token");
    private static final String SOLVED_TOKEN = "s".repeat(43);
    private static final String NOT_SOLVED_TOKEN = "n".repeat(43);
    private static final AssistIssueProperty.State EMPTY_PROPERTY =
            new AssistIssueProperty.State(Optional.empty(), false, Optional.empty(), false);

    @Mock
    private SuggestionResultRepository repository;

    @Mock
    private JiraServiceAccount serviceAccount;

    @Mock
    private TicketTrackerClient jira;

    @Mock
    private AssistIssueProperty assistProperty;

    @Mock
    private AnswerTokens answerTokens;

    @Mock
    private AnswerLinkBuilder links;

    @Mock
    private IssueAssistRecorder recorder;

    private SuggestionResult row;

    @BeforeEach
    void setUp() {
        row = mock(SuggestionResult.class);
        given(row.getId()).willReturn(SUGGESTION_ID);
        given(row.getJiraIssueKey()).willReturn(KEY);
        given(row.hasSuggestion()).willReturn(true);
        given(row.getSuggestedSolution()).willReturn("Restart the VPN service.");
        given(repository.findById(SUGGESTION_ID)).willReturn(Optional.of(row));
        given(serviceAccount.current()).willReturn(Optional.of(ACCOUNT));
        given(assistProperty.read(ACCOUNT, KEY)).willReturn(EMPTY_PROPERTY);
        given(jira.findComment(ACCOUNT, KEY, Msg80.PREFIX)).willReturn(Optional.empty());
        given(jira.issueState(ACCOUNT, KEY)).willReturn(state("software"));
        given(answerTokens.issue(SUGGESTION_ID)).willReturn(new AnswerTokens.Issued(SOLVED_TOKEN, NOT_SOLVED_TOKEN));
        given(links.link(SOLVED_TOKEN)).willReturn("https://acme.tsolve.io.vn/answer/" + SOLVED_TOKEN);
        given(links.link(NOT_SOLVED_TOKEN)).willReturn("https://acme.tsolve.io.vn/answer/" + NOT_SOLVED_TOKEN);
        given(jira.addLinkedComment(eq(ACCOUNT), eq(KEY), any(), anyBoolean())).willReturn("10042");
        given(repository.markCommented(eq(SUGGESTION_ID), eq("10042"), any())).willReturn(1);
    }

    @Test
    void postsTheCommentWithTheTwoAnswerLinksThenRecordsWaitingForReporter_AC_016_1_AC_016_6_E113(
            CapturedOutput output) {
        poster().post(SUGGESTION_ID);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<List<CommentRun>>> paragraphs = ArgumentCaptor.forClass(List.class);
        verify(jira).addLinkedComment(eq(ACCOUNT), eq(KEY), paragraphs.capture(), eq(false));
        assertThat(paragraphs.getValue().get(paragraphs.getValue().size() - 1))
                .extracting(CommentRun::href)
                .containsExactly(
                        "https://acme.tsolve.io.vn/answer/" + SOLVED_TOKEN,
                        null,
                        "https://acme.tsolve.io.vn/answer/" + NOT_SOLVED_TOKEN);
        InOrder order = inOrder(jira, assistProperty, repository);
        order.verify(jira).addLinkedComment(any(), any(), any(), anyBoolean());
        order.verify(assistProperty).writeCommented(eq(ACCOUNT), eq(KEY), eq(Optional.empty()), any());
        order.verify(repository).markCommented(eq(SUGGESTION_ID), eq("10042"), any());
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<TimelineEvent>> events = ArgumentCaptor.forClass(List.class);
        verify(recorder).record(eq(KEY), eq(IssueOutcome.WAITING_FOR_REPORTER), eq(null), events.capture());
        assertThat(events.getValue()).singleElement().satisfies(event -> {
            assertThat(event.type()).isEqualTo(TimelineEventType.COMMENTED);
            assertThat(event.dedupeKey()).isEqualTo(AutomaticCommentPosterImpl.DEDUPE_COMMENTED);
        });
        assertThat(output)
                .doesNotContain(SOLVED_TOKEN)
                .doesNotContain(NOT_SOLVED_TOKEN)
                .doesNotContain("Restart the VPN service.");
    }

    @Test
    void postsNothingWhenAStoredTicketSourceIsRestrictedToItsProject_BUG_527_AC_005_15() {
        given(repository.hasProjectScopeSource(SUGGESTION_ID)).willReturn(true);

        poster().post(SUGGESTION_ID);

        verify(jira, never()).addLinkedComment(any(), any(), any(), anyBoolean());
        verify(answerTokens, never()).issue(any());
        verify(repository, never()).markCommented(any(), any(), any());
        verifyNoInteractions(recorder);
    }

    @Test
    void postsCustomerVisibleOnAServiceProject_AC_016_4() {
        given(jira.issueState(ACCOUNT, KEY)).willReturn(state("service_desk"));

        poster().post(SUGGESTION_ID);

        verify(jira).addLinkedComment(eq(ACCOUNT), eq(KEY), any(), eq(true));
    }

    @Test
    void adoptsTheCommentWhenThePropertySaysCommented_AC_016_3_E117() {
        given(assistProperty.read(ACCOUNT, KEY))
                .willReturn(new AssistIssueProperty.State(
                        Optional.of(mock(JsonNode.class)), false, Optional.empty(), true));
        given(jira.findComment(ACCOUNT, KEY, Msg80.PREFIX)).willReturn(Optional.of("10007"));

        poster().post(SUGGESTION_ID);

        verify(repository).markCommented(eq(SUGGESTION_ID), eq("10007"), any());
        verify(jira, never()).addLinkedComment(any(), any(), any(), anyBoolean());
        verify(assistProperty, never()).writeCommented(any(), any(), any(), any());
        verifyNoInteractions(answerTokens, recorder);
    }

    @Test
    void failsForARetryWhenThePropertyCannotBeRead_AC_016_5() {
        given(assistProperty.read(ACCOUNT, KEY)).willThrow(new JiraUnavailableException(503));

        assertThatThrownBy(() -> poster().post(SUGGESTION_ID)).isInstanceOf(JiraUnavailableException.class);
        verify(jira, never()).addLinkedComment(any(), any(), any(), anyBoolean());
        verifyNoInteractions(answerTokens, recorder);
    }

    @Test
    void failsForARetryWhenThePropertyCannotBeWrittenAndTheRetryPostsNothing_AC_016_5_E118() {
        willThrow(new JiraUnavailableException(503)).given(assistProperty).writeCommented(any(), any(), any(), any());

        assertThatThrownBy(() -> poster().post(SUGGESTION_ID)).isInstanceOf(JiraUnavailableException.class);
        verify(repository, never()).markCommented(any(), anyString(), any());

        // The retry finds the comment the first run posted, by its prefix, and only records it.
        willThrow(new RuntimeException("unused")).given(answerTokens).issue(any());
        reset(assistProperty);
        given(assistProperty.read(ACCOUNT, KEY)).willReturn(EMPTY_PROPERTY);
        given(jira.findComment(ACCOUNT, KEY, Msg80.PREFIX)).willReturn(Optional.of("10042"));

        poster().post(SUGGESTION_ID);

        verify(jira).addLinkedComment(any(), any(), any(), anyBoolean());
        verify(repository).markCommented(eq(SUGGESTION_ID), eq("10042"), any());
        verify(recorder).record(eq(KEY), eq(IssueOutcome.WAITING_FOR_REPORTER), eq(null), any());
    }

    @Test
    void doesNothingForARowGoneWithItsCommentOrWithoutASuggestion_AC_012_4() {
        SuggestionResult commented = mock(SuggestionResult.class);
        given(commented.hasComment()).willReturn(true);
        SuggestionResult empty = mock(SuggestionResult.class);
        given(repository.findById(SUGGESTION_ID))
                .willReturn(Optional.empty(), Optional.of(commented), Optional.of(empty));

        for (int run = 0; run < 3; run++) {
            poster().post(SUGGESTION_ID);
        }

        verifyNoInteractions(jira, assistProperty, answerTokens, recorder);
    }

    @Test
    void recordsNothingWhenAnotherRunRecordedTheCommentMeanwhile_AC_012_4() {
        given(repository.markCommented(eq(SUGGESTION_ID), eq("10042"), any())).willReturn(0);

        poster().post(SUGGESTION_ID);

        verifyNoInteractions(recorder);
    }

    @Test
    void postsNothingWithoutAServiceAccount_AC_016_1(CapturedOutput output) {
        given(serviceAccount.current()).willReturn(Optional.empty());

        poster().post(SUGGESTION_ID);

        verifyNoInteractions(jira, answerTokens, recorder);
        assertThat(output).contains(KEY);
    }

    @Test
    void postsNothingWhenTheLinkCannotBeBuilt_E119() {
        given(links.link(any())).willThrow(new IllegalStateException("TSOLVE_SITE_ORIGIN_TEMPLATE must be set"));

        assertThatThrownBy(() -> poster().post(SUGGESTION_ID)).isInstanceOf(IllegalStateException.class);
        verify(jira, never()).addLinkedComment(any(), any(), any(), anyBoolean());
        verifyNoInteractions(recorder);
    }

    @Test
    void postsNothingOnAnIssueAlreadyDoneAndRecordsNoSuggestion_AC_016_7_BUG_637() {
        given(jira.issueState(ACCOUNT, KEY)).willReturn(doneState());

        poster().post(SUGGESTION_ID);

        verifyNothingPosted();
        verify(recorder).record(KEY, IssueOutcome.NO_SUGGESTION, null, List.of());
    }

    @Test
    void keepsTheOutcomeWhenADuplicateIsDismissedOnADoneIssue_AC_016_7_E131() {
        given(jira.issueState(ACCOUNT, KEY)).willReturn(doneState());
        given(row.getOutcome()).willReturn(IssueOutcome.HANDED_TO_PERSON);

        poster().post(SUGGESTION_ID);

        verifyNothingPosted();
        verifyNoInteractions(recorder);
    }

    @Test
    void stillAdoptsAnEarlierCommentOnADoneIssue_AC_016_7_E130() {
        given(jira.issueState(ACCOUNT, KEY)).willReturn(doneState());
        given(jira.findComment(ACCOUNT, KEY, Msg80.PREFIX)).willReturn(Optional.of("10042"));

        poster().post(SUGGESTION_ID);

        verify(jira, never()).addLinkedComment(any(), any(), any(), anyBoolean());
        verify(repository).markCommented(eq(SUGGESTION_ID), eq("10042"), any());
        verify(recorder).record(eq(KEY), eq(IssueOutcome.WAITING_FOR_REPORTER), eq(null), any());
    }

    private void verifyNothingPosted() {
        verify(jira, never()).addLinkedComment(any(), any(), any(), anyBoolean());
        verify(assistProperty, never()).writeCommented(any(), any(), any(), any());
        verify(repository, never()).markCommented(any(), any(), any());
        verifyNoInteractions(answerTokens);
    }

    private AutomaticCommentPosterImpl poster() {
        return new AutomaticCommentPosterImpl(
                repository,
                serviceAccount,
                jira,
                assistProperty,
                answerTokens,
                links,
                recorder,
                new CountdownTransactions());
    }

    private static TrackerIssueState doneState() {
        return new TrackerIssueState("done", "Medium", null, "acc-reporter", "ITSUP", "software");
    }

    private static TrackerIssueState state(String projectType) {
        return new TrackerIssueState("new", "Medium", null, "acc-reporter", "ITSUP", projectType);
    }
}
