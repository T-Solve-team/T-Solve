package vn.tsolve.tracker.service.impl;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.withSettings;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import vn.tsolve.tracker.dto.IssueOutcome;
import vn.tsolve.tracker.entity.SuggestionResult;
import vn.tsolve.tracker.exception.JiraUnavailableException;
import vn.tsolve.tracker.repository.SuggestionResultRepository;
import vn.tsolve.tracker.service.IssueAssistRecorder;
import vn.tsolve.tracker.service.IssueHandover;

@ExtendWith(MockitoExtension.class)
class IssueAssistRoutingTest {

    private static final UUID SUGGESTION_ID = UUID.fromString("0c9f3e52-6a41-4d7b-8e2f-91b3c5d7a640");
    private static final String KEY = "ITSUP-1";

    @Mock
    private SuggestionResultRepository repository;

    @Mock
    private IssueAssistPorts ports;

    @Mock
    private IssueHandover handover;

    @Mock
    private IssueAssistRecorder recorder;

    @Mock
    private IssueStatusChangesImpl statusChanges;

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"SIMPLE"})
    void postsTheAutomaticCommentForASimpleIssueOrASuggestionStoredBeforeClassifications_AC_016_1_E121(
            String classification) {
        stored(row(classification, null, true, false));

        routing().route(SUGGESTION_ID);

        verify(ports).postAutomaticComment(SUGGESTION_ID, KEY);
        verifyNoInteractions(handover, recorder);
    }

    @Test
    void recordsNoSuggestionWithoutAHandOverWhenAssistIsOff_AC_016_2() {
        stored(row("COMPLEX", "ASSIST_OFF", false, false));

        routing().route(SUGGESTION_ID);

        verify(recorder).record(KEY, IssueOutcome.NO_SUGGESTION, null, List.of());
        verifyNoInteractions(handover, statusChanges);
        verify(ports, never()).postAutomaticComment(any(), any());
    }

    @ParameterizedTest
    @CsvSource({
        "BELOW_THRESHOLD, NO_SUGGESTION, COMPLEX_BELOW_THRESHOLD",
        "RESTRICTED_SOURCE, HANDED_TO_PERSON, COMPLEX_RESTRICTED_SOURCE",
        "POSSIBLE_DUPLICATE, HANDED_TO_PERSON, COMPLEX_POSSIBLE_DUPLICATE",
        "ASKED_BEFORE, HANDED_TO_PERSON, COMPLEX_ASKED_BEFORE"
    })
    void handsEveryOtherComplexIssueToAResolverWithItsOutcome_AC_016_2_E120(
            String reason, IssueOutcome outcome, String cause) {
        stored(row("COMPLEX", reason, true, false));

        routing().route(SUGGESTION_ID);

        verify(handover).handOver(KEY, outcome, cause);
        verifyNoInteractions(recorder);
        verify(ports, never()).postAutomaticComment(any(), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"BELOW_THRESHOLD", "RESTRICTED_SOURCE", "POSSIBLE_DUPLICATE", "ASKED_BEFORE"})
    void handsAComplexIssueAlreadyDoneToNoOne_AC_016_7_BUG_637(String reason) {
        stored(row("COMPLEX", reason, true, false));
        given(statusChanges.isDoneInJira(KEY)).willReturn(true);

        routing().route(SUGGESTION_ID);

        verify(recorder).record(KEY, IssueOutcome.NO_SUGGESTION, null, List.of());
        verifyNoInteractions(handover, ports);
    }

    @Test
    void failsTheJobWhenTheStatusCannotBeRead_AC_016_7() {
        stored(row("COMPLEX", "BELOW_THRESHOLD", true, false));
        given(statusChanges.isDoneInJira(KEY)).willThrow(new JiraUnavailableException(503));

        assertThatThrownBy(() -> routing().route(SUGGESTION_ID)).isInstanceOf(JiraUnavailableException.class);
        verifyNoInteractions(handover, recorder);
    }

    @Test
    void neverPostsForAnIssueAskedFirstEvenWhenStoredSimple_AC_011_8() {
        stored(row("SIMPLE", null, true, true));

        routing().route(SUGGESTION_ID);

        verify(handover).handOver(KEY, IssueOutcome.HANDED_TO_PERSON, "COMPLEX_ASKED_BEFORE");
        verify(ports, never()).postAutomaticComment(any(), any());
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = "NOT_A_REASON")
    void handsOverAComplexIssueStoredWithNoKnownReason_AC_016_2(String reason) {
        stored(row("COMPLEX", reason, true, false));

        routing().route(SUGGESTION_ID);

        verify(handover).handOver(KEY, IssueOutcome.HANDED_TO_PERSON, "COMPLEX");
    }

    @Test
    void failsTheJobWhenTheHandOverCannotReachJira_AC_011_6() {
        stored(row("COMPLEX", "POSSIBLE_DUPLICATE", true, false));
        given(handover.handOver(KEY, IssueOutcome.HANDED_TO_PERSON, "COMPLEX_POSSIBLE_DUPLICATE"))
                .willThrow(new JiraUnavailableException(503));

        assertThatThrownBy(() -> routing().route(SUGGESTION_ID)).isInstanceOf(JiraUnavailableException.class);
    }

    @Test
    void doesNothingForARowAlreadyRoutedOrCommented_AC_012_4() {
        SuggestionResult routed = row("COMPLEX", "POSSIBLE_DUPLICATE", true, false);
        given(routed.getOutcome()).willReturn(IssueOutcome.HANDED_TO_PERSON);
        SuggestionResult commented = row("SIMPLE", null, true, false);
        given(commented.hasComment()).willReturn(true);
        given(repository.findById(SUGGESTION_ID)).willReturn(Optional.of(routed), Optional.of(commented));

        routing().route(SUGGESTION_ID);
        routing().route(SUGGESTION_ID);

        verifyNoInteractions(handover, recorder, ports);
    }

    @Test
    void doesNothingWithoutASuggestionOrAClassification_AC_011_5() {
        stored(row(null, null, false, false));

        routing().route(SUGGESTION_ID);

        verifyNoInteractions(handover, recorder, ports);
    }

    @Test
    void doesNothingWhenTheRowIsGone_AC_011_7() {
        given(repository.findById(SUGGESTION_ID)).willReturn(Optional.empty());

        routing().route(SUGGESTION_ID);

        verifyNoInteractions(handover, recorder, ports);
    }

    private void stored(SuggestionResult row) {
        given(repository.findById(SUGGESTION_ID)).willReturn(Optional.of(row));
    }

    private static SuggestionResult row(
            String classification, String complexReason, boolean hasSuggestion, boolean askedBefore) {
        SuggestionResult row = mock(SuggestionResult.class, withSettings().lenient());
        given(row.getJiraIssueKey()).willReturn(KEY);
        given(row.getClassification()).willReturn(classification);
        given(row.getComplexReason()).willReturn(complexReason);
        given(row.hasSuggestion()).willReturn(hasSuggestion);
        given(row.isAskedBefore()).willReturn(askedBefore);
        return row;
    }

    private IssueAssistRouting routing() {
        return new IssueAssistRouting(repository, ports, handover, recorder, statusChanges);
    }
}
