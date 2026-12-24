package vn.tsolve.wiki.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import vn.tsolve.wiki.entity.WikiDocumentType;

class TypedChunkerTest {
    private final TypedChunker chunker = new TypedChunker(new MarkdownStripper());

    @Test
    void rejectsOtherDocumentType_AC_007_4() {
        assertThatThrownBy(() -> chunker.split(WikiDocumentType.OTHER, "Manual", "Plain text"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("OTHER uses plain text");
    }

    @Test
    void keepsBoldFact_BUG_370() {
        assertThat(chunker.split(WikiDocumentType.RUNBOOK, "Manual", """
                # **Contacts**
                **Số máy lẻ trực:** 7742
                * __Main__ or *backup*: `on_call` (~~old~~)
                * Use _today's_ list and keep snake_case.
                """)).containsExactly("""
                        [runbook] Manual > Contacts
                        Số máy lẻ trực: 7742
                        * Main or backup: on_call (old)
                        * Use today's list and keep snake_case.""");
    }

    @Test
    void stripsInlineMarksFromReferenceRows_BUG_370() {
        assertThat(chunker.split(WikiDocumentType.REFERENCE, "Catalog", """
                | **Key** | Value |
                | --- | --- |
                | `on_call` | _7742_ |
                """))
                .containsExactly("[reference] Catalog\nKey: on_call; Value: 7742");
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = '>',
            value = {
                "*italic **bold** more* > italic bold more",
                "**Lưu ý: _quan trọng_** > Lưu ý: quan trọng",
                "~~a **b**~~ > a b"
            })
    void stripsNestedEmphasis_BUG_370(String markdown, String expected) {
        assertThat(chunker.split(WikiDocumentType.RUNBOOK, "Manual", markdown))
                .containsExactly("[runbook] Manual\n" + expected);
    }

    @ParameterizedTest
    @EnumSource(
            value = WikiDocumentType.class,
            names = {"RUNBOOK", "GUIDE", "SPEC", "RECORD"})
    void usesNearestHeadingSectionAndRetainsItsParents_AC_007_4_AC_007_6(WikiDocumentType type) {
        String prefix = "[" + type.name().toLowerCase(Locale.ROOT) + "] Manual";
        assertThat(chunker.split(type, "Manual", """
                Intro
                Platform
                ===
                Linux
                ---
                First
                ### Startup
                Second
                ##
                Cleared
                ## Windows
                Third
                """))
                .containsExactly(
                        prefix + "\nIntro",
                        prefix + " > Platform > Linux\nFirst",
                        prefix + " > Platform > Linux > Startup\nSecond",
                        prefix + " > Platform\nCleared",
                        prefix + " > Platform > Windows\nThird");
    }

    @ParameterizedTest
    @MethodSource("policyCases")
    void splitsPolicyArticlesAndKeepsArticleCitations_AC_007_4_AC_008_7(String markdown, List<String> expected) {
        assertThat(chunker.split(WikiDocumentType.POLICY, "Policy", markdown)).containsExactlyElementsOf(expected);
    }

    private static Stream<Arguments> policyCases() {
        return Stream.of(
                Arguments.of(
                        """
                        # Chapter
                        Introduction
                        Điều 1. Access
                        Request access.
                        Article 2: Removal
                        Revoke access.
                        """,
                        List.of(
                                "[policy] Policy > Chapter\nIntroduction",
                                "[policy] Policy > Chapter\nĐiều 1. Access\nRequest access.",
                                "[policy] Policy > Chapter\nArticle 2: Removal\nRevoke access.")),
                Arguments.of(
                        """
                        **Điều 1.** Access
                        Request access.
                        __Article 2:__ Removal
                        Revoke access.
                        """,
                        List.of(
                                "[policy] Policy\nĐiều 1. Access\nRequest access.",
                                "[policy] Policy\nArticle 2: Removal\nRevoke access.")),
                Arguments.of(
                        """
                        Điều 3. Scope
                        - Article 5 of Decree 13 applies.
                        - Article 6 of Decree 13 applies.
                        """,
                        List.of("[policy] Policy\nĐiều 3. Scope\n- Article 5 of Decree 13 applies."
                                + "\n- Article 6 of Decree 13 applies.")));
    }

    @Test
    void splitsFaqHeadingsAndQuestionMarkers_AC_007_4() {
        assertThat(chunker.split(WikiDocumentType.FAQ, "Help", """
                # Access
                Q: First?
                Answer one.
                Hỏi: Second?
                Answer two.
                Câu hỏi three
                Answer three.
                Fourth?
                Continued question?
                Answer four.
                ## Billing
                Contact Finance.
                """))
                .containsExactly(
                        "[faq] Help > Access\nQ: First?\nAnswer one.",
                        "[faq] Help > Access\nHỏi: Second?\nAnswer two.",
                        "[faq] Help > Access\nCâu hỏi three\nAnswer three.",
                        "[faq] Help > Access\nFourth?\nContinued question?\nAnswer four.",
                        "[faq] Help > Access > Billing\nContact Finance.");
    }

    @Test
    void convertsReferenceTableRowsAndKeepsNonTablesInOrder_AC_007_4() {
        assertThat(chunker.split(WikiDocumentType.REFERENCE, "Catalog", """
                # Codes
                An introduction.
                | Code |   | Description |
                | --- | --- | :---: |
                | A | Shared | Alpha |
                | B | path\\\\dir | One \\| \\a |
                | C |
                not \\| a table
                a | b\\
                | X | Y |
                | --- |
                | P | Q |
                | R | S |
                Key | Value
                --- | ---
                K1 | V1
                Text after the table.
                """))
                .containsExactly(
                        "[reference] Catalog > Codes\nAn introduction.",
                        "[reference] Catalog > Codes\nCode: A; Column 2: Shared; Description: Alpha",
                        "[reference] Catalog > Codes\nCode: B; Column 2: path\\dir; Description: One | \\a",
                        "[reference] Catalog > Codes\nCode: C; Column 2: ; Description:",
                        "[reference] Catalog > Codes\nnot | a table\na | b\\\n| X | Y |\n| --- |\n| P | Q |\n| R | S |",
                        "[reference] Catalog > Codes\nKey: K1; Value: V1",
                        "[reference] Catalog > Codes\nText after the table.");
    }

    @ParameterizedTest
    @EnumSource(
            value = WikiDocumentType.class,
            mode = EnumSource.Mode.EXCLUDE,
            names = {"REFERENCE", "OTHER"})
    void linearizesTableRowsInPlaceForEveryOtherTypedUnit_AC_008_6(WikiDocumentType type) {
        String markdown = """
                Introduction before the table.
                | Code | Description |
                | --- | :---: |
                | A | **Alpha** |
                | B | One \\| two |
                Final text after table.""";
        String prefix = "[" + type.name().toLowerCase(Locale.ROOT) + "] Manual\n";

        assertThat(chunker.split(type, "Manual", markdown)).containsExactly(prefix + """
                        Introduction before the table.
                        Code: A; Description: Alpha
                        Code: B; Description: One | two
                        Final text after table.""");
    }

    @ParameterizedTest
    @MethodSource("crossingSyntaxCases")
    void stripsSyntaxEvenWhenAnInlineSpanOrFenceCrossesACut_AC_008_7(
            String markdown, String forbidden, String expectedEnding) {
        var passages = chunker.split(WikiDocumentType.GUIDE, "Manual", markdown);
        assertThat(passages).hasSize(2).allSatisfy(passage -> assertThat(passage)
                .startsWith("[guide] Manual\n")
                .doesNotContain(forbidden)
                .hasSizeLessThanOrEqualTo(1500));
        assertThat(passages.getLast()).endsWith(expectedEnding).doesNotEndWith("```");
    }

    private static Stream<Arguments> crossingSyntaxCases() {
        String nearLimit = "word ".repeat(300).strip();
        return Stream.of(
                Arguments.of("**" + nearLimit + "**", "**", "word"),
                Arguments.of("```txt\n" + nearLimit + "\n~~~\n```java\n# code\n```", "```txt", "~~~\n```java\n# code"));
    }

    @Test
    void removesMultilineCommentsThatContainHeadingAndQuestionMarkers_AC_008_7() {
        String markdown = """
                # Actual section
                First visible answer.
                <!-- internal notes
                ## Hidden section
                Q: Hidden question?
                -->
                Final visible answer.""";

        assertThat(chunker.split(WikiDocumentType.FAQ, "Manual", markdown))
                .containsExactly("[faq] Manual > Actual section\nFirst visible answer.\n\nFinal visible answer.");
    }

    @ParameterizedTest
    @EnumSource(
            value = WikiDocumentType.class,
            names = {"ANNOUNCEMENT", "FORM"})
    void keepsTheWholeDocumentAsOneUnit_AC_007_4(WikiDocumentType type) {
        String markdown = "# First\nSome content.\nSecond\n---\nMore content.";
        assertThat(chunker.split(type, "Title", markdown))
                .containsExactly("[" + type.name().toLowerCase(Locale.ROOT)
                        + "] Title\nFirst\nSome content.\nSecond\nMore content.");
    }

    @ParameterizedTest
    @MethodSource("boundarySplitCases")
    void prefersListThenParagraphThenWhitespaceAndRepeatsPrefix_AC_007_5_AC_007_6(
            String markdown, List<String> expectedPassages) {
        String prefix = "[runbook] Manual > Steps\n";
        var passages = chunker.split(WikiDocumentType.RUNBOOK, "Manual", "# Steps\n" + markdown);
        assertThat(passages)
                .hasSize(2)
                .allSatisfy(passage -> assertThat(passage).startsWith(prefix).hasSizeLessThanOrEqualTo(1500))
                .containsExactlyElementsOf(expectedPassages);
    }

    private static Stream<Arguments> boundarySplitCases() {
        String prefix = "[runbook] Manual > Steps\n";
        String item = "1. " + "a ".repeat(460).strip();
        String second = "2. " + "b ".repeat(460).strip();
        String paragraph = "c ".repeat(460).strip();
        String next = "d ".repeat(460).strip();
        String text = "rest ".repeat(400).strip();
        return Stream.of(
                Arguments.of(item + "\n" + second, List.of(prefix + item, prefix + second)),
                Arguments.of(paragraph + "\n\n" + next, List.of(prefix + paragraph, prefix + next)),
                Arguments.of(
                        text,
                        List.of(
                                prefix + "rest ".repeat(295).strip(),
                                prefix + "rest ".repeat(105).strip())));
    }

    @ParameterizedTest
    @MethodSource("emptyUnitCases")
    void skipsHeadingAndFormattingOnlyUnits_AC_007_5(WikiDocumentType type, String markdown) {
        assertThat(chunker.split(type, "Manual", markdown)).isEmpty();
    }

    private static Stream<Arguments> emptyUnitCases() {
        var headingsOnly = Stream.of(WikiDocumentType.values())
                .filter(type -> type != WikiDocumentType.OTHER)
                .map(type -> Arguments.of(type, "# Chapter\n## Empty\n\n### Also empty"));
        var formattingOnly = Stream.of(WikiDocumentType.ANNOUNCEMENT, WikiDocumentType.FORM)
                .map(type -> Arguments.of(type, "# Administrative updates\n\n<!-- layout -->\n\n---\n\n```java\n```"));
        return Stream.concat(headingsOnly, formattingOnly);
    }

    @Test
    void producesCandidatesBeyondTwoHundredBeforeTheIndexCap_AC_007_6() {
        String markdown = IntStream.range(0, 201)
                .mapToObj(i -> "# Heading " + i + "\nText " + i)
                .collect(Collectors.joining("\n"));
        List<String> passages = chunker.split(WikiDocumentType.GUIDE, "Manual", markdown);
        assertThat(passages).hasSize(201);
        assertThat(passages.getFirst()).isEqualTo("[guide] Manual > Heading 0\nText 0");
        assertThat(passages.getLast()).isEqualTo("[guide] Manual > Heading 200\nText 200");
    }
}
