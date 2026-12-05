package vn.tsolve.wiki.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import vn.tsolve.wiki.entity.WikiDocumentType;

class PassageSplitterTest {
    private static final String PREFIX = "[other] Guide\n";
    private final PassageSplitter splitter = new PassageSplitter();

    @Test
    void keepsShortTextAndIgnoresBlankText_AC_004_14() {
        assertThat(split("  A short guide.  ")).containsExactly(PREFIX + "A short guide.");
        assertThat(split(" \t\r\n \n")).isEmpty();
        assertThat(split("")).isEmpty();
    }

    @Test
    void prefersParagraphBreaksWithoutOverlap_AC_004_14() {
        String first = "a".repeat(600);
        String second = "b".repeat(600);
        assertThat(split(first + "\n\n" + second)).containsExactly(PREFIX + first, PREFIX + second);
        assertThat(split(first + "\r\n\r\n" + second)).containsExactly(PREFIX + first, PREFIX + second);
        assertThat(split(first + "\n \t\n" + second)).containsExactly(PREFIX + first, PREFIX + second);
    }

    @Test
    void cutsAtWhitespaceAndKeepsAllWordsInOrder_AC_004_14() {
        String content = "guide ".repeat(400).strip();
        List<String> passages = split(content).stream()
                .map(passage -> passage.substring(PREFIX.length()))
                .toList();
        assertThat(passages).hasSize(3).allSatisfy(passage -> {
            assertThat(passage.length()).isBetween(1, 1000);
            assertThat(passage).doesNotStartWith(" ").doesNotEndWith(" ");
        });
        assertThat(String.join(" ", passages)).isEqualTo(content);
    }

    @Test
    void hardCutsLongTokensAndKeepsTheExactBoundary_AC_004_14() {
        assertThat(split("a".repeat(1000))).containsExactly(PREFIX + "a".repeat(1000));
        assertThat(split("a".repeat(1001))).containsExactly(PREFIX + "a".repeat(1000), PREFIX + "a");
        assertThat(split("a".repeat(1000) + " " + "b".repeat(1000)))
                .containsExactly(PREFIX + "a".repeat(1000), PREFIX + "b".repeat(1000));
    }

    @Test
    void keepsOnlyTheFirstTwoHundredPassages_AC_004_14() {
        String content = IntStream.range(0, 201)
                .mapToObj(number ->
                        number + "a".repeat(999 - Integer.toString(number).length()) + "z")
                .collect(Collectors.joining("\n\n"));
        var candidates = split(content);

        assertThat(candidates).hasSize(201);
        assertThat(splitter.keepForIndex(WikiDocumentType.OTHER, "Guide", candidates))
                .containsExactlyElementsOf(candidates.subList(0, 200));
    }

    private List<String> split(String content) {
        return splitter.split(WikiDocumentType.OTHER, "Guide", content);
    }
}
