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
import java.util.function.Consumer;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;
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
        when(embeddings.embedInJob(anyList())).thenReturn(List.of(VECTOR));
        when(issues.upsert("VPN-1", PROJECT, VECTOR)).thenReturn(true);
        when(tickets.nearestInProjectDepartment(any(), any(), anyDouble(), anyInt()))
                .thenReturn(List.of());
        when(wiki.nearest(any(), anyDouble(), anyInt())).thenReturn(List.of());
        when(llm.chatInJob(anyList(), any())).thenReturn("Restart the VPN client.");
    }

    @Test
    void waitsForAFreeSlotInsteadOfFailing_AC_009_9_BUG_632() {
        hits(ticket(0.9));

        suggest(false);

        verify(embeddings).embedInJob(List.of("VPN drops"));
        verify(llm).chatInJob(anyList(), eq(null));
        verify(embeddings, never()).embed(anyList());
        verify(llm, never()).chat(anyList(), any());
    }

    @Test
    void asksForEveryStepOfTheBestSolution_AC_005_5_BUG_733() {
        hits(ticket(0.9));

        suggest(false);

        assertThat(prompt().getFirst().content().replaceAll("\\s+", " "))
                .contains(
                        "give all of its resolution steps",
                        "as a numbered list",
                        "Never stop after the first step",
                        "Skip the greeting, introduction, background and closing sentence",
                        "Do not repeat the issue");
    }

    @Test
    void rewritesDetailsOfTheSourceCase_AC_005_5_BUG_738() {
        hits(ticket(0.9));

        suggest(false);

        assertThat(prompt().getFirst().content().replaceAll("\\s+", " "))
                .contains(
                        "Write each step as an instruction to the reporter to do on their own",
                        "keep the action and replace the detail with general wording or leave the detail out",
                        "never drop the step",
                        "Keep such a detail only when the issue itself states it");
    }

    @Test
    void sendsNoEmailAddressOfASource_AC_005_6_BUG_733() {
        hits(new RetrievedTicketSolution(
                UUID.randomUUID(),
                "Seen by a1@bluefin.vn",
                "Set by nguyễn.văn@bluefin.vn",
                "Sign in as minh.nt@bluefin.vn",
                "Ask b2@bluefin.vn",
                "Only c3@mail.bluefin.vn",
                "DEPARTMENT",
                0.9));

        suggest(false);

        assertThat(userPrompt())
                .contains("Seen by [email]", "Set by [email]", "Sign in as [email]", "Ask [email]", "Only [email]")
                .doesNotContain("@");
    }

    @Test
    void returnsPlainCharactersInsteadOfEntities_AC_005_5_BUG_733() {
        hits(ticket(0.9));
        when(llm.chatInJob(anyList(), any())).thenReturn("1. Settings &gt; Devices &amp;gt; more");

        assertThat(suggest(false).suggestedSolution()).isEqualTo("1. Settings > Devices &gt; more");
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

    @ParameterizedTest
    @MethodSource("unexpectedStageFailures")
    @ExtendWith(OutputCaptureExtension.class)
    void AC_006_5_E3_AC_011_1_AC_007_8_wrapsAndLogsUnexpectedStageFailureWithoutLeakingText_BUG_515(
            Consumer<SuggestionGeneratorTest> stubFailure,
            Class<? extends RuntimeException> failureType,
            Consumer<SuggestionGeneratorTest> verifyAfter,
            CapturedOutput output) {
        stubFailure.accept(this);

        assertThatThrownBy(() -> generator.suggest(PROJECT, "VPN-1", "VPN drops", "Private description", false))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Cannot generate issue suggestion")
                .hasNoCause();
        assertThat(output.getAll())
                .contains("WARN", failureType.getName(), "VPN-1")
                .doesNotContain("VPN drops", "Private description", "[1.0, 0.0]", "private");
        verifyAfter.accept(this);
    }

    private static Stream<Arguments> unexpectedStageFailures() {
        return Stream.of(
                Arguments.of(
                        (Consumer<SuggestionGeneratorTest>)
                                t -> when(t.settings.of(PROJECT)).thenThrow(new IllegalStateException("private issue")),
                        IllegalStateException.class,
                        (Consumer<SuggestionGeneratorTest>)
                                t -> verifyNoInteractions(t.embeddings, t.issues, t.tickets, t.wiki, t.llm)),
                Arguments.of(
                        (Consumer<SuggestionGeneratorTest>)
                                t -> when(t.tickets.nearestInProjectDepartment(PROJECT, VECTOR, 0, 5))
                                        .thenThrow(new IllegalArgumentException("VPN drops [1.0, 0.0]")),
                        IllegalArgumentException.class,
                        (Consumer<SuggestionGeneratorTest>)
                                t -> verifyNoInteractions(t.issues, t.events, t.wiki, t.llm)),
                Arguments.of(
                        (Consumer<SuggestionGeneratorTest>) t -> doThrow(new IllegalStateException("private SQL"))
                                .when(t.issues)
                                .upsert("VPN-1", PROJECT, VECTOR),
                        IllegalStateException.class,
                        (Consumer<SuggestionGeneratorTest>) t -> {
                            verify(t.tickets).nearestInProjectDepartment(PROJECT, VECTOR, 0, 5);
                            verify(t.issues).upsert("VPN-1", PROJECT, VECTOR);
                            verifyNoMoreInteractions(t.issues);
                            verifyNoInteractions(t.events, t.wiki, t.llm);
                        }),
                Arguments.of(
                        (Consumer<SuggestionGeneratorTest>)
                                t -> doThrow(new IllegalStateException("VPN drops [1.0, 0.0]"))
                                        .when(t.events)
                                        .publishEvent(any(TriageKnowledgeGapEvent.class)),
                        IllegalStateException.class,
                        (Consumer<SuggestionGeneratorTest>) t -> {
                            verify(t.issues, never()).mostSimilarOpen(any(), any(), any());
                            verifyNoInteractions(t.wiki, t.llm);
                        }));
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
        assertThat(event.toString()).isEqualTo("TriageKnowledgeGapEvent[issueKey=VPN-1]");
        assertThat(event.getClass().getRecordComponents())
                .extracting(java.lang.reflect.RecordComponent::getName)
                .containsExactlyInAnyOrder(
                        "issueKey", "projectId", "departmentIds", "summary", "issueVector", "occurredAt");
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

    @ParameterizedTest
    @MethodSource("nonQualifyingGapCases")
    void AC_011_1_AC_007_10_AC_005_7_AC_007_6_E1_E2_publishesGapWithoutChatWhenNotQualifyingOrAssistOff(
            boolean assistOn,
            Double threshold,
            double score,
            boolean askedBefore,
            double expectedConfidence,
            ComplexReason expectedReason) {
        when(settings.of(PROJECT)).thenReturn(new AssistSetting(assistOn, threshold));
        hits(ticket(score));
        when(wiki.nearest(VECTOR, 0.7, 5)).thenReturn(List.of(document(0.9)));

        var result = suggest(askedBefore);

        assertThat(result.suggestedSolution()).isNull();
        assertThat(result.sources()).isEmpty();
        assertThat(result.confidence()).isEqualTo(expectedConfidence);
        assertThat(result.classification()).isEqualTo(SuggestionClassification.COMPLEX);
        assertThat(result.complexReason()).isEqualTo(expectedReason);
        assertThat(onlyGap().issueKey()).isEqualTo("VPN-1");
        verifyNoInteractions(wiki, llm);
    }

    private static Stream<Arguments> nonQualifyingGapCases() {
        return Stream.of(
                Arguments.of(false, 0.75, 0.72, true, 0.72, ComplexReason.ASSIST_OFF),
                Arguments.of(true, null, 0.6, true, 0.6, ComplexReason.ASKED_BEFORE),
                Arguments.of(true, null, 0.6996, false, 0.700, ComplexReason.BELOW_THRESHOLD));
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

    private TriageKnowledgeGapEvent onlyGap() {
        var event = ArgumentCaptor.forClass(TriageKnowledgeGapEvent.class);
        verify(events).publishEvent(event.capture());
        verifyNoMoreInteractions(events);
        return event.getValue();
    }

    @Test
    void AC_007_2_AC_007_3_AC_007_6_AC_011_1_returnsDuplicateAndPublishesGapEvenWithNoEligibleTicket() {
        var duplicate = duplicate(0.85);
        var result = suggest(false);
        var gap = ArgumentCaptor.forClass(TriageKnowledgeGapEvent.class);
        var order = inOrder(settings, embeddings, tickets, issues, events);
        order.verify(settings).of(PROJECT);
        order.verify(embeddings).embedInJob(List.of("VPN drops"));
        order.verify(tickets).nearestInProjectDepartment(PROJECT, VECTOR, 0, 5);
        order.verify(issues).upsert("VPN-1", PROJECT, VECTOR);
        order.verify(events).publishEvent(gap.capture());
        order.verify(issues).mostSimilarOpen(PROJECT, "VPN-1", VECTOR);
        verifyNoMoreInteractions(events);
        assertThat(gap.getValue().departmentIds()).isEmpty();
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

    @ParameterizedTest
    @MethodSource("qualifyingClassifications")
    void AC_007_1_AC_007_3_AC_007_10_AC_006_4_E6_classifiesQualifyingIssueByPrecedenceAndKeepsSolution(
            double score,
            String scope,
            double duplicateScore,
            boolean askedBefore,
            SuggestionClassification expectedClassification,
            ComplexReason expectedReason,
            PossibleDuplicate expectedDuplicate) {
        hits(ticket(score, scope));
        duplicate(duplicateScore);

        var result = suggest(askedBefore);

        assertThat(result.bestTicketScope()).isEqualTo(scope);
        assertThat(result.confidence()).isEqualTo(score);
        assertThat(result.classification()).isEqualTo(expectedClassification);
        assertThat(result.complexReason()).isEqualTo(expectedReason);
        assertThat(result.possibleDuplicate()).isEqualTo(expectedDuplicate);
        assertThat(result.sources()).hasSize(1);
        assertThat(result.suggestedSolution()).isEqualTo("Restart the VPN client.");
        verifyNoInteractions(events);
    }

    private static Stream<Arguments> qualifyingClassifications() {
        return Stream.of(
                Arguments.of(
                        0.95,
                        "PROJECT",
                        0.92,
                        true,
                        SuggestionClassification.COMPLEX,
                        ComplexReason.ASKED_BEFORE,
                        new PossibleDuplicate("VPN-2", 0.92)),
                Arguments.of(
                        0.93,
                        "PROJECT",
                        0.92,
                        false,
                        SuggestionClassification.COMPLEX,
                        ComplexReason.RESTRICTED_SOURCE,
                        new PossibleDuplicate("VPN-2", 0.92)),
                Arguments.of(
                        0.8,
                        "COMPANY",
                        0.85,
                        false,
                        SuggestionClassification.COMPLEX,
                        ComplexReason.POSSIBLE_DUPLICATE,
                        new PossibleDuplicate("VPN-2", 0.85)),
                Arguments.of(0.8, "COMPANY", 0.84999, false, SuggestionClassification.SIMPLE, null, null));
    }

    @ParameterizedTest
    @MethodSource("lowerRankedRestrictedCases")
    void AC_005_15_leavesLowerRankedRestrictedTicketsOutOfThePromptAndSources_BUG_485(
            Optional<PossibleDuplicate> duplicateMatch,
            SuggestionClassification expectedClassification,
            ComplexReason expectedReason) {
        var open = ticket(0.92);
        var restricted = ticket(0.85, "PROJECT");
        var company = ticket(0.8, "COMPANY");
        hits(open, restricted, company);
        when(issues.mostSimilarOpen(PROJECT, "VPN-1", VECTOR)).thenReturn(duplicateMatch);

        var result = suggest(false);

        assertThat(result.classification()).isEqualTo(expectedClassification);
        assertThat(result.complexReason()).isEqualTo(expectedReason);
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

    private static Stream<Arguments> lowerRankedRestrictedCases() {
        return Stream.of(
                Arguments.of(Optional.empty(), SuggestionClassification.SIMPLE, null),
                Arguments.of(
                        Optional.of(new PossibleDuplicate("VPN-2", 0.9)),
                        SuggestionClassification.COMPLEX,
                        ComplexReason.POSSIBLE_DUPLICATE));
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

    @ParameterizedTest
    @MethodSource("embeddedTexts")
    void embedsSummaryBlankLineAndDescriptionCutTo8000_AC_005_3(String description, String expected) {
        generator.suggest(PROJECT, "VPN drops", description);

        verify(embeddings).embedInJob(List.of(expected));
    }

    private static Stream<Arguments> embeddedTexts() {
        String longDescription = "x".repeat(9000);
        return Stream.of(
                Arguments.of("Every 10 minutes", "VPN drops\n\nEvery 10 minutes"),
                Arguments.of("  ", "VPN drops"),
                Arguments.of(null, "VPN drops"),
                Arguments.of(longDescription, ("VPN drops\n\n" + longDescription).substring(0, 8000)));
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
    void returnsTheKeptTicketSourcesAndChatAnswerWithoutWiki_AC_005_5_AC_005_12() {
        RetrievedTicketSolution solution = ticket(0.9);
        when(tickets.nearestInProjectDepartment(any(), any(), anyDouble(), anyInt()))
                .thenReturn(List.of(solution));

        IssueSuggestion suggestion =
                generator.suggest(PROJECT, "VPN drops", "Every 10 minutes").orElseThrow();

        assertThat(suggestion.suggestedSolution()).isEqualTo("Restart the VPN client.");
        assertThat(suggestion.sources()).hasSize(1).allMatch(source -> source.type()
                .equals("TICKET"));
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
    void storesIdsCapsWikiAndHandlesOptionalFieldsInPrompt_AC_005_6() {
        RetrievedTicketSolution withWorkaround = ticket(0.9);
        RetrievedTicketSolution withoutOptionalFields = new RetrievedTicketSolution(
                UUID.randomUUID(), "Symptoms 85", "Root cause 85", "Steps 85", null, null, "DEPARTMENT", 0.85);
        WikiSource longDoc = new WikiSource("doc-80", "VPN guide", "w".repeat(2500), 0.8);
        WikiSource emptyDoc = new WikiSource("doc-75", "Empty guide", null, 0.75);
        hits(withWorkaround, withoutOptionalFields);
        when(wiki.nearest(any(), anyDouble(), anyInt())).thenReturn(List.of(longDoc, emptyDoc));

        IssueSuggestion suggestion =
                generator.suggest(PROJECT, "VPN drops", null).orElseThrow();

        assertThat(suggestion.sources())
                .containsExactly(
                        new SuggestionSource("TICKET", withWorkaround.ticketId().toString(), null, 0.9),
                        new SuggestionSource(
                                "TICKET", withoutOptionalFields.ticketId().toString(), null, 0.85),
                        new SuggestionSource("WIKI", longDoc.documentId(), longDoc.title(), 0.8),
                        new SuggestionSource("WIKI", emptyDoc.documentId(), emptyDoc.title(), 0.75));
        String prompt = userPrompt();
        assertThat(prompt)
                .doesNotContain(
                        withWorkaround.ticketId().toString(),
                        withoutOptionalFields.ticketId().toString(),
                        longDoc.documentId(),
                        emptyDoc.documentId(),
                        "w".repeat(2001))
                .contains(
                        "Solution 1",
                        "Workaround: " + withWorkaround.workaround(),
                        "Solution 2",
                        "Scope of applicability: </solution>",
                        longDoc.title(),
                        "w".repeat(2000),
                        "<wiki title=\"Empty guide\"></wiki>");
        assertThat(prompt.indexOf("Workaround:")).isEqualTo(prompt.lastIndexOf("Workaround:"));
    }

    @Test
    void AC_011_1_callsNoChatModelAndStoresNothingWithoutSources_AC_005_7() {
        when(wiki.nearest(VECTOR, 0.7, 5)).thenReturn(List.of(document(0.9)));
        assertThat(generator.suggest(PROJECT, "VPN drops", "Every 10 minutes")).isEmpty();
        verifyNoInteractions(issues, events, wiki, llm);
    }

    @ParameterizedTest
    @MethodSource("modelFailures")
    void failsWithoutTextWhenAModelFailsOrAnswersBlank_AC_005_8(
            Consumer<SuggestionGeneratorTest> stubFailure, Class<? extends Throwable> expectedType) {
        hits(ticket(0.9));
        stubFailure.accept(this);

        assertThatThrownBy(() -> generator.suggest(PROJECT, "VPN drops secret", null))
                .isInstanceOf(expectedType)
                .message()
                .doesNotContain("VPN", "secret", "Symptoms");
    }

    private static Stream<Arguments> modelFailures() {
        return Stream.of(
                Arguments.of(
                        (Consumer<SuggestionGeneratorTest>)
                                t -> when(t.llm.chatInJob(anyList(), any())).thenReturn(null),
                        IllegalStateException.class),
                Arguments.of(
                        (Consumer<SuggestionGeneratorTest>)
                                t -> when(t.llm.chatInJob(anyList(), any())).thenReturn("  "),
                        IllegalStateException.class),
                Arguments.of(
                        (Consumer<SuggestionGeneratorTest>)
                                t -> when(t.llm.chatInJob(anyList(), any())).thenThrow(new AiUnavailableException()),
                        AiUnavailableException.class),
                Arguments.of(
                        (Consumer<SuggestionGeneratorTest>)
                                t -> when(t.embeddings.embedInJob(anyList())).thenThrow(new AiUnavailableException()),
                        AiUnavailableException.class));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   "})
    void callsNoModelForABlankSummary_AC_005_13(String summary) {
        assertThat(generator.suggest(PROJECT, summary, "Every 10 minutes")).isEmpty();
        assertThat(generator.suggest(PROJECT, "VPN-1", summary, null, true)).isEmpty();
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
        return prompt().get(1).content();
    }

    private List<ChatMessage> prompt() {
        ArgumentCaptor<List<ChatMessage>> messages = ArgumentCaptor.captor();
        verify(llm).chatInJob(messages.capture(), eq(null));
        assertThat(messages.getValue())
                .extracting(ChatMessage::role)
                .containsExactly(ChatMessage.Role.SYSTEM, ChatMessage.Role.USER);
        return messages.getValue();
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
