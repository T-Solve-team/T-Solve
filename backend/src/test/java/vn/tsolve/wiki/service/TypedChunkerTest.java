package vn.tsolve.wiki.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import vn.tsolve.wiki.entity.WikiDocumentType;

class TypedChunkerTest {
    private final TypedChunker chunker = new TypedChunker(new MarkdownStripper());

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

    @Test
    void stripsNestedEmphasis_BUG_370() {
        assertThat(chunker.split(WikiDocumentType.RUNBOOK, "Manual", "*italic **bold** more*"))
                .containsExactly("[runbook] Manual\nitalic bold more");
        assertThat(chunker.split(WikiDocumentType.RUNBOOK, "Manual", "**Lưu ý: _quan trọng_**"))
                .containsExactly("[runbook] Manual\nLưu ý: quan trọng");
        assertThat(chunker.split(WikiDocumentType.RUNBOOK, "Manual", "~~a **b**~~"))
                .containsExactly("[runbook] Manual\na b");
    }

    @ParameterizedTest
    @EnumSource(
            value = WikiDocumentType.class,
            names = {"RUNBOOK", "GUIDE", "SPEC", "RECORD"})
    void usesNearestHeadingSectionAndRetainsItsParents_AC_007_4_AC_007_6(WikiDocumentType type) {
        String prefix = "[" + type.name().toLowerCase(Locale.ROOT) + "] Manual";
        assertThat(chunker.split(type, "Manual", """
                Intro
                # Platform
                ## Linux
                First
                ### Startup
                Second
                ## Windows
                Third
                """))
                .containsExactly(
                        prefix + "\nIntro",
                        prefix + " > Platform > Linux\nFirst",
                        prefix + " > Platform > Linux > Startup\nSecond",
                        prefix + " > Platform > Windows\nThird");
    }

    @Test
    void splitsPolicyArticlesWithinTheHeading_AC_007_4() {
        assertThat(chunker.split(WikiDocumentType.POLICY, "Policy", """
                # Chapter
                Introduction
                Điều 1. Access
                Request access.
                Article 2: Removal
                Revoke access.
                """))
                .containsExactly(
                        "[policy] Policy > Chapter\nIntroduction",
                        "[policy] Policy > Chapter\nĐiều 1. Access\nRequest access.",
                        "[policy] Policy > Chapter\nArticle 2: Removal\nRevoke access.");
    }

    @Test
    void splitsBoldPolicyArticlesAndStripsTheMarks_AC_007_4_AC_008_7() {
        assertThat(chunker.split(WikiDocumentType.POLICY, "Policy", """
                **Điều 1.** Access
                Request access.
                __Article 2:__ Removal
                Revoke access.
                """))
                .containsExactly(
                        "[policy] Policy\nĐiều 1. Access\nRequest access.",
                        "[policy] Policy\nArticle 2: Removal\nRevoke access.");
    }

    @Test
    void keepsAListThatCitesArticlesWithItsArticle_AC_007_4() {
        assertThat(chunker.split(WikiDocumentType.POLICY, "Policy", """
                Điều 3. Scope
                - Article 5 of Decree 13 applies.
                - Article 6 of Decree 13 applies.
                """))
                .containsExactly(
                        "[policy] Policy\nĐiều 3. Scope\n- Article 5 of Decree 13 applies.\n- Article 6 of Decree 13 applies.");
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
    void convertsReferenceTableRowsAndKeepsTextInOrder_AC_007_4() {
        assertThat(chunker.split(WikiDocumentType.REFERENCE, "Catalog", """
                # Codes
                An introduction.
                | Code |   | Description |
                | --- | --- | :---: |
                | A | Shared | Alpha |
                | B | Shared | One \\| two |
                Text after the table.
                """))
                .containsExactly(
                        "[reference] Catalog > Codes\nAn introduction.",
                        "[reference] Catalog > Codes\nCode: A; Column 2: Shared; Description: Alpha",
                        "[reference] Catalog > Codes\nCode: B; Column 2: Shared; Description: One | two",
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

    @Test
    void stripsSyntaxEvenWhenAnInlineSpanOrFenceCrossesACut_AC_008_7() {
        String nearLimit = "word ".repeat(300).strip();
        var emphasized = chunker.split(WikiDocumentType.GUIDE, "Manual", "**" + nearLimit + "**");
        assertThat(emphasized).hasSize(2).allSatisfy(passage -> assertThat(passage)
                .startsWith("[guide] Manual\n")
                .doesNotContain("**")
                .hasSizeLessThanOrEqualTo(1500));
        var fenced = chunker.split(WikiDocumentType.GUIDE, "Manual", "```txt\n" + nearLimit + "\n# code\n```");
        assertThat(fenced).hasSize(2).allSatisfy(passage -> assertThat(passage).doesNotContain("```"));
        assertThat(fenced.getLast()).endsWith("# code");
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
        String markdown = "# First\nSome content.\n## Second\nMore content.";
        assertThat(chunker.split(type, "Title", markdown))
                .containsExactly("[" + type.name().toLowerCase(Locale.ROOT)
                        + "] Title\nFirst\nSome content.\nSecond\nMore content.");
    }

    @Test
    void prefersListThenParagraphThenWhitespaceAndRepeatsPrefix_AC_007_5_AC_007_6() {
        String prefix = "[runbook] Manual > Steps\n";
        String item = "1. " + "a ".repeat(460).strip();
        String second = "2. " + "b ".repeat(460).strip();
        assertThat(chunker.split(WikiDocumentType.RUNBOOK, "Manual", "# Steps\n" + item + "\n" + second))
                .containsExactly(prefix + item, prefix + second);

        String paragraph = "c ".repeat(460).strip();
        String next = "d ".repeat(460).strip();
        assertThat(chunker.split(WikiDocumentType.RUNBOOK, "Manual", "# Steps\n" + paragraph + "\n\n" + next))
                .containsExactly(prefix + paragraph, prefix + next);

        String text = "rest ".repeat(400).strip();
        var passages = chunker.split(WikiDocumentType.RUNBOOK, "Manual", "# Steps\n" + text);
        assertThat(passages)
                .hasSize(2)
                .allSatisfy(passage -> assertThat(passage).startsWith(prefix).hasSizeLessThanOrEqualTo(1500));
        assertThat(passages.stream().map(p -> p.substring(prefix.length())).collect(Collectors.joining(" ")))
                .isEqualTo(text);
    }

    @ParameterizedTest
    @EnumSource(
            value = WikiDocumentType.class,
            mode = EnumSource.Mode.EXCLUDE,
            names = {"OTHER"})
    void skipsHeadingOnlyUnits_AC_007_5(WikiDocumentType type) {
        assertThat(chunker.split(type, "Manual", "# Chapter\n## Empty\n\n### Also empty"))
                .isEmpty();
    }

    @ParameterizedTest
    @EnumSource(
            value = WikiDocumentType.class,
            names = {"ANNOUNCEMENT", "FORM"})
    void skipsWholeDocumentUnitsWithOnlyHeadingsAndFormatting_AC_007_5(WikiDocumentType type) {
        String markdown = "# Administrative updates\n\n<!-- layout -->\n\n---\n\n" + "```java\n```";
        assertThat(chunker.split(type, "Manual", markdown)).isEmpty();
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
