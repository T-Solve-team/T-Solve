package vn.tsolve.tracker.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.dao.DataAccessResourceFailureException;
import vn.tsolve.tracker.dto.ComplexReason;
import vn.tsolve.tracker.dto.IssueSuggestion;
import vn.tsolve.tracker.dto.PossibleDuplicate;
import vn.tsolve.tracker.dto.SuggestionClassification;
import vn.tsolve.tracker.dto.SuggestionSource;
import vn.tsolve.tracker.entity.SuggestionResult;
import vn.tsolve.tracker.exception.JiraUnavailableException;
import vn.tsolve.tracker.exception.SuggestionJobFailedException;
import vn.tsolve.tracker.repository.SuggestionResultRepository;
import vn.tsolve.tracker.service.SuggestionCommentService;
import vn.tsolve.tracker.service.SuggestionSearch;

@ExtendWith({MockitoExtension.class, OutputCaptureExtension.class})
class SuggestionJobServiceImplTest {

    private static final UUID PROJECT = UUID.fromString("5b0e7a1c-3f2d-4e8b-9c11-2a7d4f6e8b01");
    private static final UUID SUGGESTION_ID = UUID.fromString("0c9f3e52-6a41-4d7b-8e2f-91b3c5d7a640");
    private static final SuggestionResult RESULT = new SuggestionResult(
            PROJECT,
            "ITSUP-1",
            "VPN drops every hour",
            "Reconnect fails after sleep.",
            Instant.parse("2026-11-07T01:00:00Z"));

    @Mock
    private SuggestionResultRepository repository;

    @Mock
    private SuggestionSearch search;

    @Mock
    private SuggestionCommentService comments;

    @Mock
    private ReporterEmailReader reporterEmail;

    @Test
    void asksSearchWithTheProjectAndTheIssueTextStoredInTheRow_AC_011_3() {
        given(repository.findById(SUGGESTION_ID)).willReturn(Optional.of(RESULT));
        given(search.suggest(PROJECT, "ITSUP-1", "VPN drops every hour", "Reconnect fails after sleep.", false))
                .willReturn(Optional.empty());

        service().run(SUGGESTION_ID);

        verify(search).suggest(PROJECT, "ITSUP-1", "VPN drops every hour", "Reconnect fails after sleep.", false);
    }

    @Test
    void asksSearchWithEmptyTextForARowRecordedBeforeTheTextWasStored_AC_011_3() {
        UUID olderId = UUID.fromString("7e21a4b8-0d5c-4f39-a6e1-c48b2d9f0e17");
        SuggestionResult older =
                new SuggestionResult(PROJECT, "ITSUP-2", null, null, Instant.parse("2026-11-01T01:00:00Z"));
        given(repository.findById(olderId)).willReturn(Optional.of(older));
        given(search.suggest(PROJECT, "ITSUP-2", "", "", false)).willReturn(Optional.empty());

        service().run(olderId);

        verify(search).suggest(PROJECT, "ITSUP-2", "", "", false);
    }

    @Test
    void storesTheSourcesAndTheSuggestedSolution_AC_011_4() {
        given(repository.findById(SUGGESTION_ID)).willReturn(Optional.of(RESULT));
        given(search.suggest(any(UUID.class), anyString(), anyString(), anyString(), anyBoolean()))
                .willReturn(Optional.of(new IssueSuggestion(
                        List.of(
                                new SuggestionSource("TICKET", "ITSUP-7", "VPN reconnect loop", 0.91),
                                new SuggestionSource("WIKI", "42", "VPN client setup", 0.83)),
                        "Update the VPN client to 5.2 and turn off Wi-Fi power saving.")));
        given(fill()).willReturn(1);

        service().run(SUGGESTION_ID);

        verify(repository)
                .fillSuggestion(
                        "ITSUP-1",
                        "[{\"type\":\"TICKET\",\"id\":\"ITSUP-7\",\"title\":\"VPN reconnect loop\",\"similarity\":0.91},"
                                + "{\"type\":\"WIKI\",\"id\":\"42\",\"title\":\"VPN client setup\",\"similarity\":0.83}]",
                        "Update the VPN client to 5.2 and turn off Wi-Fi power saving.",
                        null,
                        null,
                        null,
                        "SIMPLE",
                        null,
                        null,
                        null);
    }

    @Test
    void storesNothingWhenSearchHasNoSuggestion_AC_011_5() {
        given(repository.findById(SUGGESTION_ID)).willReturn(Optional.of(RESULT));
        given(search.suggest(any(UUID.class), anyString(), anyString(), anyString(), anyBoolean())).willReturn(Optional.empty());

        service().run(SUGGESTION_ID);

        verifyNeverFilled();
    }

    @Test
    void storesNothingWhenTheSuggestedSolutionIsBlank_AC_011_5() {
        given(repository.findById(SUGGESTION_ID)).willReturn(Optional.of(RESULT));
        given(search.suggest(any(UUID.class), anyString(), anyString(), anyString(), anyBoolean()))
                .willReturn(Optional.of(new IssueSuggestion(List.of(), "   ")));

        service().run(SUGGESTION_ID);

        verifyNeverFilled();
    }

    @Test
    void failsForARetryWithOnlyKeyAndErrorTypeWhenSearchFails_AC_011_6(CapturedOutput output) {
        given(repository.findById(SUGGESTION_ID)).willReturn(Optional.of(RESULT));
        given(search.suggest(any(UUID.class), anyString(), anyString(), anyString(), anyBoolean()))
                .willThrow(new IllegalStateException("model said: VPN drops every hour"));

        assertThatThrownBy(() -> service().run(SUGGESTION_ID))
                .isInstanceOf(SuggestionJobFailedException.class)
                .hasNoCause()
                .hasMessageContaining("ITSUP-1")
                .hasMessageContaining("IllegalStateException")
                .hasMessageNotContaining("VPN drops");
        verifyNeverFilled();
        assertThat(output).contains("ITSUP-1").doesNotContain("VPN drops").doesNotContain("Reconnect fails");
    }

    @Test
    void failsForARetryWhenTheResultCannotBeRead_AC_011_6() {
        given(repository.findById(SUGGESTION_ID))
                .willThrow(new DataAccessResourceFailureException("connection lost while reading VPN drops"));

        assertThatThrownBy(() -> service().run(SUGGESTION_ID))
                .isInstanceOf(SuggestionJobFailedException.class)
                .hasNoCause()
                .hasMessageContaining("DataAccessResourceFailureException")
                .hasMessageNotContaining("VPN drops");
        verifyNoInteractions(search);
    }

    @Test
    void failsForARetryWhenTheSuggestionCannotBeStored_AC_011_6() {
        given(repository.findById(SUGGESTION_ID)).willReturn(Optional.of(RESULT));
        given(search.suggest(any(UUID.class), anyString(), anyString(), anyString(), anyBoolean()))
                .willReturn(Optional.of(new IssueSuggestion(List.of(), "Restart the VPN service.")));
        given(fill())
                .willThrow(new DataAccessResourceFailureException("could not store: Restart the VPN service."));

        assertThatThrownBy(() -> service().run(SUGGESTION_ID))
                .isInstanceOf(SuggestionJobFailedException.class)
                .hasNoCause()
                .hasMessageContaining("ITSUP-1")
                .hasMessageNotContaining("Restart the VPN service");
    }

    @Test
    void changesNothingWhenTheResultNoLongerExists_AC_011_7() {
        given(repository.findById(SUGGESTION_ID)).willReturn(Optional.empty());

        service().run(SUGGESTION_ID);

        verifyNoInteractions(search);
        verifyNeverFilled();
    }

    @Test
    void postsAMissingCommentWithoutAskingSearchAgain_AC_011_7_AC_012_3() {
        SuggestionResult filled = mock(SuggestionResult.class);
        given(filled.getJiraIssueKey()).willReturn("ITSUP-1");
        given(filled.hasSuggestion()).willReturn(true);
        given(filled.getSuggestedSolution()).willReturn("Restart the VPN service.");
        given(repository.findById(SUGGESTION_ID)).willReturn(Optional.of(filled));

        service().run(SUGGESTION_ID);

        verifyNoInteractions(search);
        verifyNeverFilled();
        verify(comments).post(SUGGESTION_ID, "ITSUP-1", "Restart the VPN service.");
    }

    @Test
    void changesNothingWhenTheCommentIsAlreadyPosted_AC_012_4() {
        SuggestionResult commented = mock(SuggestionResult.class);
        given(commented.getJiraIssueKey()).willReturn("ITSUP-1");
        given(commented.hasComment()).willReturn(true);
        given(repository.findById(SUGGESTION_ID)).willReturn(Optional.of(commented));

        service().run(SUGGESTION_ID);

        verifyNoInteractions(search, comments);
        verifyNeverFilled();
    }

    @Test
    void postsTheCommentAfterStoringTheSuggestion_AC_012_1() {
        given(repository.findById(SUGGESTION_ID)).willReturn(Optional.of(RESULT));
        given(search.suggest(any(UUID.class), anyString(), anyString(), anyString(), anyBoolean()))
                .willReturn(Optional.of(new IssueSuggestion(List.of(), "Restart the VPN service.")));
        given(fill()).willReturn(1);

        service().run(SUGGESTION_ID);

        verify(comments).post(SUGGESTION_ID, "ITSUP-1", "Restart the VPN service.");
    }

    @Test
    void postsNoCommentWhenThereIsNoSuggestion_AC_012_6() {
        given(repository.findById(SUGGESTION_ID)).willReturn(Optional.of(RESULT));
        given(search.suggest(any(UUID.class), anyString(), anyString(), anyString(), anyBoolean())).willReturn(Optional.empty());

        service().run(SUGGESTION_ID);

        verifyNoInteractions(comments);
    }

    @Test
    void postsNoCommentWhenAnotherRunStoredTheSuggestionMeanwhile_AC_012_4() {
        given(repository.findById(SUGGESTION_ID)).willReturn(Optional.of(RESULT));
        given(search.suggest(any(UUID.class), anyString(), anyString(), anyString(), anyBoolean()))
                .willReturn(Optional.of(new IssueSuggestion(List.of(), "Restart the VPN service.")));
        given(fill()).willReturn(0);

        service().run(SUGGESTION_ID);

        verifyNoInteractions(comments);
    }

    @Test
    void failsForARetryWhenJiraIsUnavailable_AC_012_7(CapturedOutput output) {
        given(repository.findById(SUGGESTION_ID)).willReturn(Optional.of(RESULT));
        given(search.suggest(any(UUID.class), anyString(), anyString(), anyString(), anyBoolean()))
                .willReturn(Optional.of(new IssueSuggestion(List.of(), "Restart the VPN service.")));
        given(fill()).willReturn(1);
        doThrow(new JiraUnavailableException(503)).when(comments).post(eq(SUGGESTION_ID), eq("ITSUP-1"), anyString());

        assertThatThrownBy(() -> service().run(SUGGESTION_ID))
                .isInstanceOf(SuggestionJobFailedException.class)
                .hasNoCause()
                .hasMessageContaining("ITSUP-1")
                .hasMessageContaining("JiraUnavailableException");
        assertThat(output).doesNotContain("Restart the VPN service.");
    }

    @Test
    void storesEveryFieldOfTheNewShape_AC_011_4() {
        UUID bestTicket = UUID.fromString("3a7c1e90-5b2d-4f6a-8c13-9e0d2b4f6a71");
        given(repository.findById(SUGGESTION_ID)).willReturn(Optional.of(RESULT));
        given(search.suggest(any(UUID.class), anyString(), anyString(), anyString(), anyBoolean()))
                .willReturn(Optional.of(new IssueSuggestion(
                        List.of(),
                        "Restart the VPN service.",
                        0.8765,
                        bestTicket,
                        "DEPARTMENT",
                        SuggestionClassification.COMPLEX,
                        ComplexReason.POSSIBLE_DUPLICATE,
                        new PossibleDuplicate("ITSUP-9", 0.93))));
        given(fill()).willReturn(1);

        service().run(SUGGESTION_ID);

        verify(repository)
                .fillSuggestion(
                        "ITSUP-1",
                        "[]",
                        "Restart the VPN service.",
                        new BigDecimal("0.877"),
                        bestTicket,
                        "DEPARTMENT",
                        "COMPLEX",
                        "POSSIBLE_DUPLICATE",
                        "ITSUP-9",
                        new BigDecimal("0.930"));
    }

    @Test
    void storesAClassificationWithNoSuggestionAndPostsNothing_AC_011_5() {
        given(repository.findById(SUGGESTION_ID)).willReturn(Optional.of(RESULT));
        given(search.suggest(any(UUID.class), anyString(), anyString(), anyString(), anyBoolean()))
                .willReturn(Optional.of(new IssueSuggestion(
                        List.of(),
                        null,
                        0.31,
                        null,
                        null,
                        SuggestionClassification.COMPLEX,
                        ComplexReason.BELOW_THRESHOLD,
                        null)));
        given(fill()).willReturn(1);

        service().run(SUGGESTION_ID);

        verify(repository)
                .fillSuggestion(
                        "ITSUP-1",
                        "[]",
                        null,
                        new BigDecimal("0.310"),
                        null,
                        null,
                        "COMPLEX",
                        "BELOW_THRESHOLD",
                        null,
                        null);
        verifyNoInteractions(comments);
    }

    @Test
    void treatsASuggestionWithNoClassificationAsSimple_E121() {
        given(repository.findById(SUGGESTION_ID)).willReturn(Optional.of(RESULT));
        given(search.suggest(any(UUID.class), anyString(), anyString(), anyString(), anyBoolean()))
                .willReturn(Optional.of(new IssueSuggestion(List.of(), "Restart the VPN service.")));
        given(fill()).willReturn(1);

        service().run(SUGGESTION_ID);

        verify(repository)
                .fillSuggestion(
                        eq("ITSUP-1"), any(), any(), any(), any(), any(), eq("SIMPLE"), any(), any(), any());
        verify(comments).post(SUGGESTION_ID, "ITSUP-1", "Restart the VPN service.");
    }

    @Test
    void passesAskedBeforeFromTheRow_AC_011_8() {
        SuggestionResult asked = mock(SuggestionResult.class);
        given(asked.getJiraIssueKey()).willReturn("ITSUP-3");
        given(asked.getProjectId()).willReturn(PROJECT);
        given(asked.getIssueSummary()).willReturn("VPN drops");
        given(asked.getIssueDescription()).willReturn("Again.");
        given(asked.isAskedBefore()).willReturn(true);
        given(repository.findById(SUGGESTION_ID)).willReturn(Optional.of(asked));
        given(search.suggest(PROJECT, "ITSUP-3", "VPN drops", "Again.", true)).willReturn(Optional.empty());

        service().run(SUGGESTION_ID);

        verify(search).suggest(PROJECT, "ITSUP-3", "VPN drops", "Again.", true);
    }

    @Test
    void storesAnAskedIssueWithNoClassificationAsComplexAskedBeforeAndPostsNothing_AC_011_8() {
        SuggestionResult asked = mock(SuggestionResult.class);
        given(asked.getJiraIssueKey()).willReturn("ITSUP-3");
        given(asked.getProjectId()).willReturn(PROJECT);
        given(asked.isAskedBefore()).willReturn(true);
        given(repository.findById(SUGGESTION_ID)).willReturn(Optional.of(asked));
        given(search.suggest(any(UUID.class), anyString(), anyString(), anyString(), anyBoolean()))
                .willReturn(Optional.of(new IssueSuggestion(List.of(), "Restart the VPN service.")));
        given(fill()).willReturn(1);

        service().run(SUGGESTION_ID);

        verify(repository)
                .fillSuggestion(
                        eq("ITSUP-3"),
                        any(),
                        eq("Restart the VPN service."),
                        any(),
                        any(),
                        any(),
                        eq("COMPLEX"),
                        eq("ASKED_BEFORE"),
                        any(),
                        any());
        verifyNoInteractions(comments);
    }

    @Test
    void postsNothingForAComplexSuggestion_AC_016_2() {
        given(repository.findById(SUGGESTION_ID)).willReturn(Optional.of(RESULT));
        given(search.suggest(any(UUID.class), anyString(), anyString(), anyString(), anyBoolean()))
                .willReturn(Optional.of(new IssueSuggestion(
                        List.of(),
                        "Restart the VPN service.",
                        0.9,
                        null,
                        null,
                        SuggestionClassification.COMPLEX,
                        ComplexReason.RESTRICTED_SOURCE,
                        null)));
        given(fill()).willReturn(1);

        service().run(SUGGESTION_ID);

        verifyNoInteractions(comments);
    }

    @Test
    void aRerunPostsNothingForAStoredAskedOrComplexIssue_AC_011_8_AC_016_2() {
        SuggestionResult asked = mock(SuggestionResult.class);
        given(asked.getJiraIssueKey()).willReturn("ITSUP-3");
        given(asked.hasSuggestion()).willReturn(true);
        given(asked.getSuggestedSolution()).willReturn("Restart the VPN service.");
        given(asked.isAskedBefore()).willReturn(true);
        SuggestionResult complex = mock(SuggestionResult.class);
        given(complex.getJiraIssueKey()).willReturn("ITSUP-4");
        given(complex.hasSuggestion()).willReturn(true);
        given(complex.getSuggestedSolution()).willReturn("Restart the VPN service.");
        given(complex.getClassification()).willReturn("COMPLEX");
        UUID complexId = UUID.fromString("9d2b6f14-7a3e-4c58-b1d0-5e8f2a4c6b93");
        given(repository.findById(SUGGESTION_ID)).willReturn(Optional.of(asked));
        given(repository.findById(complexId)).willReturn(Optional.of(complex));

        service().run(SUGGESTION_ID);
        service().run(complexId);

        verifyNoInteractions(search, comments);
    }

    @Test
    void readsTheReporterEmailBeforeSearchWhileNoneIsStored_AC_011_12() {
        given(repository.findById(SUGGESTION_ID)).willReturn(Optional.of(RESULT));
        given(search.suggest(any(UUID.class), anyString(), anyString(), anyString(), anyBoolean()))
                .willReturn(Optional.empty());

        service().run(SUGGESTION_ID);

        InOrder order = inOrder(reporterEmail, search);
        order.verify(reporterEmail).read(SUGGESTION_ID, "ITSUP-1");
        order.verify(search).suggest(any(UUID.class), anyString(), anyString(), anyString(), anyBoolean());
    }

    @Test
    void doesNotReadTheReporterEmailAgainOnceStored_AC_011_12() {
        SuggestionResult withEmail = mock(SuggestionResult.class);
        given(withEmail.getJiraIssueKey()).willReturn("ITSUP-1");
        given(withEmail.getReporterEmail()).willReturn("an@example.test");
        given(withEmail.hasComment()).willReturn(true);
        given(repository.findById(SUGGESTION_ID)).willReturn(Optional.of(withEmail));

        service().run(SUGGESTION_ID);

        verifyNoInteractions(reporterEmail);
    }

    @Test
    void doesNotAskSearchAgainWhenAClassificationIsStored_AC_011_7() {
        SuggestionResult classified = mock(SuggestionResult.class);
        given(classified.getJiraIssueKey()).willReturn("ITSUP-1");
        given(classified.getClassification()).willReturn("COMPLEX");
        given(repository.findById(SUGGESTION_ID)).willReturn(Optional.of(classified));

        service().run(SUGGESTION_ID);

        verifyNoInteractions(search, comments);
        verifyNeverFilled();
    }

    @Test
    void theDefaultFiveArgumentSuggestCallsTheOldOne_AC_011_8() {
        SuggestionSearch old = (projectId, summary, description) ->
                Optional.of(new IssueSuggestion(List.of(), summary + "/" + description));

        assertThat(old.suggest(PROJECT, "ITSUP-1", "VPN drops", "Again.", true))
                .map(IssueSuggestion::suggestedSolution)
                .contains("VPN drops/Again.");
        assertThat(old.suggest(PROJECT, "ITSUP-1", "VPN drops", "Again.", true))
                .map(IssueSuggestion::classification)
                .isEmpty();
    }

    private int fill() {
        return repository.fillSuggestion(anyString(), any(), any(), any(), any(), any(), any(), any(), any(), any());
    }

    private void verifyNeverFilled() {
        verify(repository, never())
                .fillSuggestion(anyString(), any(), any(), any(), any(), any(), any(), any(), any(), any());
    }

    private SuggestionJobServiceImpl service() {
        return new SuggestionJobServiceImpl(repository, search, comments, reporterEmail, new ObjectMapper());
    }
}
