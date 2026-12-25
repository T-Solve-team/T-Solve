package vn.tsolve.chatbot.answer.service.impl;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.RecordComponent;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import vn.tsolve.chatbot.answer.dto.ChatbotCitation;
import vn.tsolve.chatbot.answer.dto.CitedSolution;
import vn.tsolve.chatbot.answer.dto.TicketSolutionCitation;
import vn.tsolve.chatbot.answer.dto.WikiDocumentCitation;
import vn.tsolve.chatbot.source.service.WikiSources.WikiPassage;
import vn.tsolve.search.retrieval.dto.RetrievedSolution;
import vn.tsolve.search.retrieval.dto.RetrievedTicketSolution;

class CitationsTest {
    private static final UUID DOCUMENT = UUID.fromString("80000000-0000-0000-0000-000000000001");
    private final List<ChatbotSource> kept = List.of(
            ChatbotSource.of(solution("first", "workaround")).numbered(1),
            ChatbotSource.of(new WikiPassage(DOCUMENT, "Policy", "passage", 0.8))
                    .numbered(2),
            ChatbotSource.of(solution("third", "workaround")).numbered(3));

    @Test
    void listsOnlyCitedSourcesInOrder_AC_006_1() {
        var citations = Citations.of("See [3], then [1] and [3] again.", kept);

        assertThat(citations.text()).isEqualTo("See [3], then [1] and [3] again.");
        assertThat(citations.citations()).extracting(ChatbotCitation::number).containsExactly(1, 3);
        assertThat(((TicketSolutionCitation) citations.citations().get(1))
                        .solution()
                        .symptoms())
                .isEqualTo("third");
    }

    @Test
    void showsTheCharactersOfTheSource_BUG_628() {
        var citations = Citations.of("Enable &quot;Keep connection alive&quot; for &lt;R&amp;D&gt; [1].", kept);

        assertThat(citations.text()).isEqualTo("Enable \"Keep connection alive\" for <R&D> [1].");
        assertThat(citations.citations()).extracting(ChatbotCitation::number).containsExactly(1);
        assertThat(Citations.of("&amp;quot;", kept).text()).isEqualTo("&quot;");
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {
                "Reconnect [1].|true",
                "[1] 2FA|true",
                "Bước 1 [2]|true",
                "[1]|false",
                "' [1][3]. '|false",
                "[1], [2]!|false",
                "No marker|false",
                "args[1]|false",
                "Unknown [9]|false"
            })
    void answersOnlyWithAKeptMarkerAndALetterOrDigitOutsideMarkers_AC_005_5_BUG_364(String text, boolean answers) {
        assertThat(Citations.of(text, kept).answers()).isEqualTo(answers);
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {
                "Can Tho [1,2] and Hai Phong [3, 1].|Can Tho [1][2] and Hai Phong [3][1].|1;2;3",
                "All of them [1,2,3].|All of them [1][2][3].|1;2;3",
                "Keep [1, 9] and drop [9,42].|Keep [1] and drop.|1",
                "Code args[1,2] and [n=1,n=2] are text [2].|Code args[1,2] and [n=1,n=2] are text [2].|2"
            })
    void readsGroupMarkersAsSingleMarkers_AC_006_8_BUG_348(String text, String expected, String numbers) {
        var citations = Citations.of(text, kept);

        assertThat(citations.text()).isEqualTo(expected);
        assertThat(citations.citations())
                .extracting(ChatbotCitation::number)
                .containsExactly(
                        Arrays.stream(numbers.split(";")).map(Integer::valueOf).toArray(Integer[]::new));
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {
                "Restart [9] the service [1].|Restart the service [1].|1",
                "Restart the service [1] [42].|Restart the service [1].|1",
                "Restart [4][1] now.|Restart [1] now.|1",
                "Restart [99]|Restart|''",
                "[9]. Restart [1].|. Restart [1].|1",
                "Keep [n=9] as text [1].|Keep [n=9] as text [1].|1",
                "Unknown [9] only.|Unknown only.|''"
            })
    void removesUnknownMarkers_AC_006_2(String text, String expected, String numbers) {
        var citations = Citations.of(text, kept);

        assertThat(citations.text()).isEqualTo(expected);
        assertThat(citations.citations())
                .extracting(citation -> String.valueOf(citation.number()))
                .containsExactly(numbers.isEmpty() ? new String[0] : numbers.split(" "));
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {
                "Read args[1] first.|Read args[1] first.|''",
                "Use args[9] here [1].|Use args[9] here [1].|1",
                "Set list_[2] and map2[3], see [3].|Set list_[2] and map2[3], see [3].|3",
                "Both [1][2] and (see [3]).|Both [1][2] and (see [3]).|1 2 3",
                "Both [1][2]; not [01], [ 3 ], [0] or [n=3].|Both [1][2]; not [01], [ 3 ], [0] or [n=3].|1 2"
            })
    void leavesIndexingAfterAWordAndOtherFormsAsText_AC_006_1_BUG_185(String text, String expected, String numbers) {
        var citations = Citations.of(text, kept);

        assertThat(citations.text()).isEqualTo(expected);
        assertThat(citations.citations())
                .extracting(citation -> String.valueOf(citation.number()))
                .containsExactly(numbers.isEmpty() ? new String[0] : numbers.split(" "));
    }

    @Test
    void mapsTicketSourceToFiveSections_AC_006_3() {
        var citation = (TicketSolutionCitation)
                ChatbotSource.of(solution("symptoms", "  ")).numbered(1).citation();

        assertThat(citation.number()).isEqualTo(1);
        assertThat(citation.solution())
                .isEqualTo(new CitedSolution("symptoms", "cause", "steps", null, "scope", "PUBLISHED"));
        assertThat(TicketSolutionCitation.class.getRecordComponents())
                .extracting(RecordComponent::getName)
                .containsExactly("number", "solution");
        assertThat(CitedSolution.class.getRecordComponents())
                .extracting(RecordComponent::getName)
                .containsExactly(
                        "symptoms", "rootCause", "resolutionSteps", "workaround", "scopeOfApplicability", "status");
    }

    @Test
    void copiesNeedsUpdateStatusWithoutMarkingPromptText_AC_019_1_AC_019_2() {
        var published = ChatbotSource.of(solution("symptoms", null, "PUBLISHED"));
        var needsUpdate = ChatbotSource.of(solution("symptoms", null, "NEEDS_UPDATE"));

        assertThat(((TicketSolutionCitation) published.citation()).solution().status())
                .isEqualTo("PUBLISHED");
        assertThat(((TicketSolutionCitation) needsUpdate.citation()).solution().status())
                .isEqualTo("NEEDS_UPDATE");
        assertThat(needsUpdate.text()).isEqualTo(published.text()).doesNotContain("NEEDS_UPDATE", "Needs update");
    }

    @Test
    void setsPublishedStatusForProjectDepartmentSource_AC_019_5() {
        var source = ChatbotSource.of(new RetrievedTicketSolution(
                UUID.randomUUID(), "symptoms", "cause", "steps", null, "scope", "DEPARTMENT", 0.9));

        assertThat(((TicketSolutionCitation) source.citation()).solution().status())
                .isEqualTo("PUBLISHED");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = " ")
    void defaultsMissingStatusToPublished_AC_019_4(String status) {
        assertThat(new CitedSolution("symptoms", "cause", "steps", null, "scope", status).status())
                .isEqualTo("PUBLISHED");
    }

    @Test
    void mapsWikiSourceToDocument_AC_006_4() {
        var citation = (WikiDocumentCitation)
                Citations.of("Policy [2]", kept).citations().getFirst();

        assertThat(citation).isEqualTo(new WikiDocumentCitation(2, DOCUMENT, "Policy"));
    }

    private static RetrievedSolution solution(String symptoms, String workaround) {
        return solution(symptoms, workaround, "PUBLISHED");
    }

    private static RetrievedSolution solution(String symptoms, String workaround, String status) {
        return new RetrievedSolution(UUID.randomUUID(), symptoms, "cause", "steps", workaround, "scope", status, 0.9);
    }
}
