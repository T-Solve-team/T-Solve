package vn.tsolve.triage.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AssignableTypeFilter;
import vn.tsolve.ai.client.ChatMessage;
import vn.tsolve.ai.client.EmbeddingClient;
import vn.tsolve.ai.client.LlmClient;
import vn.tsolve.ai.exception.AiUnavailableException;
import vn.tsolve.common.config.TriageProperties;
import vn.tsolve.search.retrieval.dto.RetrievedTicketSolution;
import vn.tsolve.search.retrieval.service.SolutionRetrieval;
import vn.tsolve.tracker.dto.ComplexReason;
import vn.tsolve.tracker.dto.IssueSuggestion;
import vn.tsolve.tracker.dto.PossibleDuplicate;
import vn.tsolve.tracker.dto.SuggestionClassification;
import vn.tsolve.tracker.dto.SuggestionSource;
import vn.tsolve.tracker.service.SuggestionSearch;
import vn.tsolve.triage.dto.AssistSetting;
import vn.tsolve.triage.dto.WikiSource;
import vn.tsolve.triage.event.TriageKnowledgeGapEvent;
import vn.tsolve.triage.repository.IssueEmbeddingRepository;
import vn.tsolve.triage.service.AssistSettings;
import vn.tsolve.triage.service.WikiSourceRetrieval;

class SuggestionGeneratorTest {
    private static final UUID PROJECT = UUID.randomUUID();
    private static final Instant NOW = Instant.parse("2026-12-15T12:00:00Z");
    private static final float[] VECTOR = new float[EmbeddingClient.DIMENSIONS];

    private final EmbeddingClient embeddings = mock(EmbeddingClient.class);
    private final LlmClient llm = mock(LlmClient.class);
    private final SolutionRetrieval tickets = mock(SolutionRetrieval.class);
    private final WikiSourceRetrieval wiki = mock(WikiSourceRetrieval.class);
    private final AssistSettings settings = mock(AssistSettings.class);
    private final IssueEmbeddingRepository issues = mock(IssueEmbeddingRepository.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final SuggestionSearch generator = new SuggestionGenerator(
            embeddings,
            llm,
            tickets,
            wiki,
            new TriageProperties(0.7),
            settings,
            issues,
            new IssueEmbeddingWriter(issues, events, Clock.fixed(NOW, ZoneOffset.UTC)));

    @BeforeEach
    void defaults() {
        when(settings.of(PROJECT)).thenReturn(new AssistSetting(true, null));
        when(embeddings.embed(anyList())).thenReturn(List.of(VECTOR));
        when(issues.upsert("VPN-1", PROJECT, VECTOR)).thenReturn(true);
        when(tickets.nearestInProjectDepartment(any(), any(), anyDouble(), anyInt()))
                .thenReturn(List.of());
        when(wiki.nearest(any(), anyDouble(), anyInt())).thenReturn(List.of());
        when(llm.chat(anyList(), any())).thenReturn("Restart the VPN client.");
    }

    @Test
    void AC_006_2_usesStandInOnlyWithoutAProjectProvider() {
        var runner = new ApplicationContextRunner().withUserConfiguration(StandInAssistSettings.Fallback.class);
        runner.run(context ->
                assertThat(context.getBean(AssistSettings.class).of(PROJECT)).isEqualTo(new AssistSetting(true, null)));
        runner.withBean(AssistSettings.class, () -> settings)
                .run(context ->
                        assertThat(context.getBean(AssistSettings.class)).isSameAs(settings));
    }

    @Test
    void AC_006_5_E3_failsSafelyBeforeEmbeddingIfSettingsAreUnavailable() {
        when(settings.of(PROJECT)).thenThrow(new IllegalStateException("private issue"));
        assertThatThrownBy(() -> suggest(false))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageNotContaining("private")
                .hasNoCause();
        verifyNoInteractions(embeddings, issues, tickets, wiki, llm);
    }

    @ParameterizedTest
    @ValueSource(doubles = {1.5, Double.NaN, -0.1})
    @ExtendWith(OutputCaptureExtension.class)
    void AC_006_6_AC_005_11_E4_defaultsInvalidSettingsAndWarnsWithProjectOnly(double bad, CapturedOutput output) {
        when(settings.of(PROJECT)).thenReturn(new AssistSetting(true, bad));
        hits(ticket(0.7), ticket(0.69));
        assertThat(suggest(false).sources()).hasSize(1);
        verify(wiki).nearest(VECTOR, 0.7, 5);
        assertThat(output.getAll())
                .contains("WARN", "Invalid Assist threshold for project " + PROJECT)
                .doesNotContain("VPN drops", "VPN-1");
    }

    @Test
    void AC_005_4_AC_006_2_appliesProjectThresholdToBothTypesAndRetrievesTicketsOnce() {
        when(settings.of(PROJECT)).thenReturn(new AssistSetting(true, 0.6));
        var best = ticket(0.6);
        hits(best, ticket(0.5999));
        var page = document(0.65);
        when(wiki.nearest(VECTOR, 0.6, 5)).thenReturn(List.of(page));
        assertThat(suggest(false).sources())
                .extracting(SuggestionSource::id)
                .containsExactly(page.documentId(), best.ticketId().toString());
        verify(tickets).nearestInProjectDepartment(PROJECT, VECTOR, 0, 5);
        verifyNoMoreInteractions(tickets);
    }

    @Test
    void AC_011_1_AC_011_3_publishesOnlySummaryAndGapMetadataBelowProjectThreshold() {
        var department = UUID.randomUUID();
        when(issues.departmentIds(PROJECT)).thenReturn(List.of(department));
        when(settings.of(PROJECT)).thenReturn(new AssistSetting(true, 0.8));
        hits(ticket(0.7996));

        generator.suggest(PROJECT, "VPN-1", "VPN drops", "Private description", false);

        var event = onlyGap();
        assertThat(event.issueKey()).isEqualTo("VPN-1");
        assertThat(event.projectId()).isEqualTo(PROJECT);
        assertThat(event.departmentIds()).containsExactly(department);
        assertThat(event.summary()).isEqualTo("VPN drops");
        assertThat(event.issueVector()).containsExactly(VECTOR);
        assertThat(event.occurredAt()).isEqualTo(NOW);
        assertThat(event.getClass().getRecordComponents())
                .extracting(java.lang.reflect.RecordComponent::getName)
                .containsExactlyInAnyOrder(
                        "issueKey", "projectId", "departmentIds", "summary", "issueVector", "occurredAt");
    }

    @Test
    void AC_011_1_publishesWithNoHitAndNoDepartment() {
        assertThat(suggest(false).confidence()).isNull();
        assertThat(onlyGap().departmentIds()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(doubles = {0.6, 0.9})
    void AC_011_1_skipsGapAtOrAboveProjectThreshold(double score) {
        when(settings.of(PROJECT)).thenReturn(new AssistSetting(true, 0.6));
        hits(ticket(score));
        suggest(false);
        verify(issues).upsert("VPN-1", PROJECT, VECTOR);
        verify(issues, never()).departmentIds(any());
        verifyNoInteractions(events);
    }

    @Test
    void AC_011_1_publishesBelowThresholdEvenWithAssistOff() {
        when(settings.of(PROJECT)).thenReturn(new AssistSetting(false, 0.75));
        hits(ticket(0.72));
        assertThat(suggest(true).complexReason()).isEqualTo(ComplexReason.ASSIST_OFF);
        assertThat(onlyGap().issueKey()).isEqualTo("VPN-1");
    }

    @Test
    void AC_011_2_retryStillChecksDuplicatesWithoutPublishing() {
        when(issues.upsert("VPN-1", PROJECT, VECTOR)).thenReturn(false);
        var duplicate = duplicate(0.9);
        assertThat(suggest(false).possibleDuplicate()).isEqualTo(duplicate);
        verify(issues).upsert("VPN-1", PROJECT, VECTOR);
        verify(issues, never()).departmentIds(any());
        verifyNoInteractions(events);
    }

    @Test
    void AC_011_1_legacyCallDoesNotStoreOrPublish() {
        assertThat(generator.suggest(PROJECT, "VPN drops", null)).isEmpty();
        verifyNoInteractions(issues, events);
    }

    @Test
    void AC_011_1_AC_007_8_publicationFailureHidesIssueAndVector() {
        doThrow(new IllegalStateException("VPN drops [1.0, 0.0]"))
                .when(events)
                .publishEvent(any(TriageKnowledgeGapEvent.class));
        assertThatThrownBy(() -> suggest(false))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageNotContaining("VPN")
                .hasMessageNotContaining("1.0")
                .hasNoCause();
        verify(issues, never()).mostSimilarOpen(any(), any(), any());
    }

    @Test
    void AC_011_1_retrievalFailureHidesVectorAndLeavesNoRowForRetry() {
        when(tickets.nearestInProjectDepartment(PROJECT, VECTOR, 0, 5))
                .thenThrow(new IllegalStateException("VPN drops [1.0, 0.0]"));
        assertThatThrownBy(() -> suggest(false))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageNotContaining("VPN")
                .hasMessageNotContaining("1.0")
                .hasNoCause();
        verifyNoInteractions(issues, events);
    }

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void logsFailureClassAndIssueKeyWithoutText_BUG_515(CapturedOutput output) {
        when(tickets.nearestInProjectDepartment(PROJECT, VECTOR, 0, 5))
                .thenThrow(new IllegalArgumentException("VPN drops [1.0, 0.0]"));

        assertThatThrownBy(() -> generator.suggest(PROJECT, "VPN-1", "VPN drops", "Private description", false))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Cannot generate issue suggestion")
                .hasNoCause();
        assertThat(output.getAll())
                .contains("WARN", IllegalArgumentException.class.getName(), "VPN-1")
                .doesNotContain("VPN drops", "Private description", "[1.0, 0.0]");
    }

    private TriageKnowledgeGapEvent onlyGap() {
        var event = ArgumentCaptor.forClass(TriageKnowledgeGapEvent.class);
        verify(events).publishEvent(event.capture());
        verifyNoMoreInteractions(events);
        return event.getValue();
    }

    @Test
    void AC_007_2_AC_007_3_AC_007_6_returnsDuplicateEvenWithNoEligibleTicket() {
        var duplicate = duplicate(0.85);
        var result = suggest(false);
        var order = inOrder(settings, embeddings, tickets, issues, events);
        order.verify(settings).of(PROJECT);
        order.verify(embeddings).embed(List.of("VPN drops"));
        order.verify(tickets).nearestInProjectDepartment(PROJECT, VECTOR, 0, 5);
        order.verify(issues).upsert("VPN-1", PROJECT, VECTOR);
        order.verify(events).publishEvent(any(TriageKnowledgeGapEvent.class));
        order.verify(issues).mostSimilarOpen(PROJECT, "VPN-1", VECTOR);
        assertThat(result.possibleDuplicate()).isEqualTo(duplicate);
        assertThat(result.complexReason()).isEqualTo(ComplexReason.BELOW_THRESHOLD);
        assertThat(result.confidence()).isNull();
        assertThat(result.bestTicketId()).isNull();
        assertThat(result.bestTicketScope()).isNull();
        assertThat(result.suggestedSolution()).isNull();
        assertThat(result.sources()).isEmpty();
        verifyNoInteractions(wiki, llm);
    }

    @Test
    void AC_007_8_noDuplicateCheckOrPrivateTextOnStoreFailure() {
        doThrow(new IllegalStateException("private SQL")).when(issues).upsert("VPN-1", PROJECT, VECTOR);
        assertThatThrownBy(() -> suggest(false))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageNotContaining("private")
                .hasNoCause();
        verify(issues).upsert("VPN-1", PROJECT, VECTOR);
        verifyNoMoreInteractions(issues);
        verify(tickets).nearestInProjectDepartment(PROJECT, VECTOR, 0, 5);
        verifyNoInteractions(events, wiki, llm);
    }

    @Test
    void AC_007_1_AC_011_1_assistOffWinsButStillStoresAndComputesBothScores() {
        when(settings.of(PROJECT)).thenReturn(new AssistSetting(false, 0.75));
        hits(ticket(0.9));
        var duplicate = duplicate(0.88);
        var result = suggest(true);
        verify(issues).upsert("VPN-1", PROJECT, VECTOR);
        assertThat(result.classification()).isEqualTo(SuggestionClassification.COMPLEX);
        assertThat(result.complexReason()).isEqualTo(ComplexReason.ASSIST_OFF);
        assertThat(result.possibleDuplicate()).isEqualTo(duplicate);
        assertThat(result.confidence()).isEqualTo(0.9);
        assertThat(result.sources()).isEmpty();
        assertThat(result.suggestedSolution()).isNull();
        verifyNoInteractions(llm, wiki, events);
    }

    @Test
    void AC_007_10_askedBeforeWinsOverRestrictedAndDuplicateButKeepsSolution() {
        hits(ticket(0.95, "PROJECT"));
        var duplicate = duplicate(0.92);
        var result = suggest(true);
        assertThat(result.classification()).isEqualTo(SuggestionClassification.COMPLEX);
        assertThat(result.complexReason()).isEqualTo(ComplexReason.ASKED_BEFORE);
        assertThat(result.possibleDuplicate()).isEqualTo(duplicate);
        assertThat(result.confidence()).isEqualTo(0.95);
        assertThat(result.sources()).hasSize(1);
        assertThat(result.suggestedSolution()).isEqualTo("Restart the VPN client.");
    }

    @Test
    void AC_007_10_AC_005_7_askedBeforeWinsBelowThresholdWithoutChat() {
        hits(ticket(0.6));
        var result = suggest(true);
        assertThat(result.complexReason()).isEqualTo(ComplexReason.ASKED_BEFORE);
        assertThat(onlyGap().issueKey()).isEqualTo("VPN-1");
        assertThat(result.suggestedSolution()).isNull();
        verifyNoInteractions(llm, wiki);
    }

    @Test
    void AC_007_1_AC_006_4_E6_restrictedSourceWinsOverDuplicateAndKeepsSolution() {
        hits(ticket(0.93, "PROJECT"));
        var duplicate = duplicate(0.92);
        var result = suggest(false);
        assertThat(result.bestTicketScope()).isEqualTo("PROJECT");
        assertThat(result.complexReason()).isEqualTo(ComplexReason.RESTRICTED_SOURCE);
        assertThat(result.possibleDuplicate()).isEqualTo(duplicate);
        assertThat(result.suggestedSolution()).isEqualTo("Restart the VPN client.");
    }

    @Test
    void AC_007_3_onlyDuplicatesAtOrAboveTheConfiguredLimitMakeAnOtherwiseSimpleIssueComplex() {
        hits(ticket(0.8, "COMPANY"));
        duplicate(0.84999);
        assertThat(suggest(false).possibleDuplicate()).isNull();
        var duplicate = duplicate(0.85);
        var result = suggest(false);
        assertThat(result.complexReason()).isEqualTo(ComplexReason.POSSIBLE_DUPLICATE);
        assertThat(result.possibleDuplicate()).isEqualTo(duplicate);
        assertThat(result.suggestedSolution()).isNotBlank();
    }

    @Test
    void AC_005_15_leavesLowerRankedRestrictedTicketsOutOfThePromptAndSources_BUG_485() {
        var open = ticket(0.92);
        var restricted = ticket(0.85, "PROJECT");
        var company = ticket(0.8, "COMPANY");
        hits(open, restricted, company);

        var result = suggest(false);

        assertThat(result.classification()).isEqualTo(SuggestionClassification.SIMPLE);
        assertThat(result.sources())
                .extracting(SuggestionSource::id)
                .containsExactly(open.ticketId().toString(), company.ticketId().toString());
        assertThat(userPrompt())
                .contains(open.resolutionSteps(), company.resolutionSteps())
                .doesNotContain(
                        restricted.symptoms(),
                        restricted.rootCause(),
                        restricted.resolutionSteps(),
                        restricted.workaround());
    }

    @Test
    void AC_005_15_dismissableDuplicateHoldsNoRestrictedSource_BUG_485() {
        var open = ticket(0.92);
        hits(open, ticket(0.85, "PROJECT"));
        duplicate(0.9);

        var result = suggest(false);

        // The tracker posts this text when a Resolver dismisses the duplicate.
        assertThat(result.complexReason()).isEqualTo(ComplexReason.POSSIBLE_DUPLICATE);
        assertThat(result.sources())
                .extracting(SuggestionSource::id)
                .containsExactly(open.ticketId().toString());
    }

    @Test
    void AC_005_15_keepsRestrictedSourcesWhenTheBestTicketIsRestricted() {
        hits(ticket(0.93, "PROJECT"), ticket(0.85, "PROJECT"), ticket(0.8));

        var result = suggest(false);

        assertThat(result.complexReason()).isEqualTo(ComplexReason.RESTRICTED_SOURCE);
        assertThat(result.sources()).hasSize(3);
    }

    private IssueSuggestion suggest(boolean askedBefore) {
        return generator
                .suggest(PROJECT, "VPN-1", "VPN drops", null, askedBefore)
                .orElseThrow();
    }

    private PossibleDuplicate duplicate(double score) {
        var duplicate = new PossibleDuplicate("VPN-2", score);
        when(issues.mostSimilarOpen(PROJECT, "VPN-1", VECTOR)).thenReturn(Optional.of(duplicate));
        return duplicate;
    }

    private void hits(RetrievedTicketSolution... solutions) {
        when(tickets.nearestInProjectDepartment(PROJECT, VECTOR, 0, 5)).thenReturn(List.of(solutions));
    }

    @Test
    void AC_006_1_AC_007_1_returnsBestTicketAndRoundedConfidenceEvenWhenWikiRanksFirst() {
        var best = ticket(0.8115);
        when(tickets.nearestInProjectDepartment(any(), any(), anyDouble(), anyInt()))
                .thenReturn(List.of(best));
        when(wiki.nearest(VECTOR, 0.7, 5)).thenReturn(List.of(document(0.95)));

        var result =
                generator.suggest(PROJECT, "VPN-1", "VPN drops", null, false).orElseThrow();

        assertThat(result.confidence()).isEqualTo(0.812);
        assertThat(result.bestTicketId()).isEqualTo(best.ticketId());
        assertThat(result.bestTicketScope()).isEqualTo("DEPARTMENT");
        assertThat(result.classification()).isEqualTo(SuggestionClassification.SIMPLE);
        assertThat(result.complexReason()).isNull();
        assertThat(result.possibleDuplicate()).isNull();
        verify(tickets).nearestInProjectDepartment(PROJECT, VECTOR, 0, 5);
    }

    @Test
    void AC_005_7_AC_007_6_E1_E2_usesRawScoreAndNeverLetsWikiQualifyAlone() {
        var best = ticket(0.6996);
        when(tickets.nearestInProjectDepartment(any(), any(), anyDouble(), anyInt()))
                .thenReturn(List.of(best));
        when(wiki.nearest(VECTOR, 0.7, 5)).thenReturn(List.of(document(0.9)));
        var result =
                generator.suggest(PROJECT, "VPN-1", "VPN drops", null, false).orElseThrow();

        assertThat(result.suggestedSolution()).isNull();
        assertThat(result.sources()).isEmpty();
        assertThat(result.confidence()).isEqualTo(0.700);
        assertThat(result.classification()).isEqualTo(SuggestionClassification.COMPLEX);
        assertThat(result.complexReason()).isEqualTo(ComplexReason.BELOW_THRESHOLD);
        verifyNoInteractions(wiki, llm);
    }

    @Test
    void embedsSummaryBlankLineAndDescriptionCutTo8000_AC_005_3() {
        generator.suggest(PROJECT, "VPN drops", "Every 10 minutes");
        verify(embeddings).embed(List.of("VPN drops\n\nEvery 10 minutes"));

        generator.suggest(PROJECT, "VPN drops", "  ");
        generator.suggest(PROJECT, "VPN drops", null);
        verify(embeddings, org.mockito.Mockito.times(2)).embed(List.of("VPN drops"));

        String longDescription = "x".repeat(9000);
        generator.suggest(PROJECT, "VPN drops", longDescription);
        verify(embeddings).embed(List.of(("VPN drops\n\n" + longDescription).substring(0, 8000)));
    }

    @Test
    void keepsAtMostFiveOfBothAtTheThresholdMostSimilarFirst_AC_005_4() {
        RetrievedTicketSolution t90 = ticket(0.9);
        RetrievedTicketSolution t80 = ticket(0.8);
        RetrievedTicketSolution t75 = ticket(0.75);
        RetrievedTicketSolution t70 = ticket(0.7);
        hits(t90, t80, t75, t70);
        WikiSource w85 = document(0.85);
        WikiSource w80 = document(0.8);
        WikiSource w72 = document(0.72);
        when(wiki.nearest(VECTOR, 0.7, 5)).thenReturn(List.of(w85, w80, w72));

        IssueSuggestion suggestion =
                generator.suggest(PROJECT, "VPN drops", null).orElseThrow();

        // Equal similarity (0.8): the ticket comes before the Wiki document.
        assertThat(suggestion.sources())
                .extracting(SuggestionSource::id)
                .containsExactly(
                        t90.ticketId().toString(),
                        w85.documentId(),
                        t80.ticketId().toString(),
                        w80.documentId(),
                        t75.ticketId().toString());
        // AC-005.5: the dropped sources never reach the model.
        assertThat(userPrompt()).doesNotContain(t70.symptoms(), w72.title());
    }

    @Test
    void cutsTextWithoutSplittingASurrogatePair_AC_005_3() {
        String emoji = new String(Character.toChars(0x1F600));
        assertThat(SuggestionGenerator.cut("ab" + emoji, 3)).isEqualTo("ab");
        assertThat(SuggestionGenerator.cut("ab" + emoji, 4)).isEqualTo("ab" + emoji);
        assertThat(SuggestionGenerator.cut("abcd", 3)).isEqualTo("abc");
    }

    @Test
    void returnsTheKeptSourcesAndTheChatAnswer_AC_005_5() {
        RetrievedTicketSolution solution = ticket(0.9);
        when(tickets.nearestInProjectDepartment(any(), any(), anyDouble(), anyInt()))
                .thenReturn(List.of(solution));

        IssueSuggestion suggestion =
                generator.suggest(PROJECT, "VPN drops", "Every 10 minutes").orElseThrow();

        assertThat(suggestion.suggestedSolution()).isEqualTo("Restart the VPN client.");
        assertThat(suggestion.sources()).hasSize(1);
        String prompt = userPrompt();
        assertThat(prompt).contains("VPN drops\n\nEvery 10 minutes");
        assertThat(prompt)
                .contains(
                        solution.symptoms(),
                        solution.rootCause(),
                        solution.resolutionSteps(),
                        solution.workaround(),
                        solution.scopeOfApplicability());
    }

    @Test
    void storesIdsButGivesTheModelNoTicketIdAndWikiByTitle_AC_005_6() {
        RetrievedTicketSolution solution = ticket(0.9);
        WikiSource document = document(0.8);
        when(tickets.nearestInProjectDepartment(any(), any(), anyDouble(), anyInt()))
                .thenReturn(List.of(solution));
        when(wiki.nearest(any(), anyDouble(), anyInt())).thenReturn(List.of(document));

        IssueSuggestion suggestion =
                generator.suggest(PROJECT, "VPN drops", null).orElseThrow();

        assertThat(suggestion.sources())
                .containsExactly(
                        new SuggestionSource("TICKET", solution.ticketId().toString(), null, 0.9),
                        new SuggestionSource("WIKI", document.documentId(), document.title(), 0.8));
        String prompt = userPrompt();
        assertThat(prompt).doesNotContain(solution.ticketId().toString(), document.documentId());
        assertThat(prompt).contains("Solution 1", document.title(), document.content());
    }

    @Test
    void capsWikiContentAt2000InThePrompt_AC_005_6() {
        hits(ticket(0.9));
        WikiSource document = new WikiSource("doc-1", "VPN guide", "w".repeat(2500), 0.8);
        when(wiki.nearest(any(), anyDouble(), anyInt())).thenReturn(List.of(document));

        generator.suggest(PROJECT, "VPN drops", null);

        assertThat(userPrompt()).contains("w".repeat(2000)).doesNotContain("w".repeat(2001));
    }

    @Test
    void callsNoChatModelWithoutSources_AC_005_7() {
        when(wiki.nearest(VECTOR, 0.7, 5)).thenReturn(List.of(document(0.9)));
        assertThat(generator.suggest(PROJECT, "VPN drops", "Every 10 minutes")).isEmpty();
        verifyNoInteractions(issues, wiki);
        verify(llm, never()).chat(anyList(), any());
    }

    @Test
    void failsWithoutTextWhenAModelFailsOrAnswersBlank_AC_005_8() {
        when(tickets.nearestInProjectDepartment(any(), any(), anyDouble(), anyInt()))
                .thenReturn(List.of(ticket(0.9)));

        when(llm.chat(anyList(), any())).thenReturn("  ");
        assertThatThrownBy(() -> generator.suggest(PROJECT, "VPN drops secret", null))
                .isInstanceOf(IllegalStateException.class)
                .message()
                .doesNotContain("VPN", "secret", "Symptoms");

        when(llm.chat(anyList(), any())).thenThrow(new AiUnavailableException());
        assertThatThrownBy(() -> generator.suggest(PROJECT, "VPN drops", null))
                .isInstanceOf(AiUnavailableException.class);

        when(embeddings.embed(anyList())).thenThrow(new AiUnavailableException());
        assertThatThrownBy(() -> generator.suggest(PROJECT, "VPN drops", null))
                .isInstanceOf(AiUnavailableException.class);
    }

    @Test
    void generatesFromTicketsWhenWikiReturnsNoDocument_AC_005_12() {
        when(tickets.nearestInProjectDepartment(any(), any(), anyDouble(), anyInt()))
                .thenReturn(List.of(ticket(0.9)));

        IssueSuggestion suggestion =
                generator.suggest(PROJECT, "VPN drops", null).orElseThrow();

        assertThat(suggestion.sources()).hasSize(1).allMatch(source -> source.type()
                .equals("TICKET"));
    }

    @Test
    void callsNoModelForABlankSummary_AC_005_13() {
        for (String summary : new String[] {null, "", "   "}) {
            assertThat(generator.suggest(PROJECT, summary, "Every 10 minutes")).isEmpty();
            assertThat(generator.suggest(PROJECT, "VPN-1", summary, null, true)).isEmpty();
        }
        verifyNoInteractions(settings, issues, embeddings, llm, tickets, wiki);
    }

    @Test
    void isTheOnlySuggestionSearch_AC_005_14() {
        var scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AssignableTypeFilter(SuggestionSearch.class));
        assertThat(scanner.findCandidateComponents("vn.tsolve"))
                .extracting(bean -> bean.getBeanClassName())
                .containsExactly(SuggestionGenerator.class.getName());
    }

    private String userPrompt() {
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<ChatMessage>> messages = ArgumentCaptor.forClass(List.class);
        verify(llm).chat(messages.capture(), eq(null));
        assertThat(messages.getValue())
                .extracting(ChatMessage::role)
                .containsExactly(ChatMessage.Role.SYSTEM, ChatMessage.Role.USER);
        return messages.getValue().get(1).content();
    }

    private static RetrievedTicketSolution ticket(double similarity) {
        return ticket(similarity, "DEPARTMENT");
    }

    private static RetrievedTicketSolution ticket(double similarity, String scope) {
        int n = (int) Math.round(similarity * 100);
        return new RetrievedTicketSolution(
                UUID.randomUUID(),
                "Symptoms " + n,
                "Root cause " + n,
                "Steps " + n,
                "Workaround " + n,
                "Scope " + n,
                scope,
                similarity);
    }

    private static WikiSource document(double similarity) {
        int n = (int) Math.round(similarity * 100);
        return new WikiSource("doc-" + n, "Wiki title " + n, "Wiki content " + n, similarity);
    }

    static {
        IntStream.range(0, VECTOR.length).forEach(i -> VECTOR[i] = i == 0 ? 1 : 0);
    }
}
