package vn.tsolve.wiki.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import vn.tsolve.wiki.entity.WikiDocumentType;

class PassageSplitterTest {
    private static final String PREFIX = "[other] Guide\n";
    private final PassageSplitter splitter = new PassageSplitter();

    @ParameterizedTest
    @MethodSource("plainSplitCases")
    void splitsPlainTextByParagraphWhitespaceAndBoundary_AC_004_14(String content, List<String> expected) {
        assertThat(split(content)).containsExactlyElementsOf(expected);
    }

    private static Stream<Arguments> plainSplitCases() {
        String first = "a".repeat(600);
        String second = "b".repeat(600);
        return Stream.of(
                Arguments.of("  A short guide.  ", List.of(PREFIX + "A short guide.")),
                Arguments.of(" \t\r\n \n", List.of()),
                Arguments.of("", List.of()),
                Arguments.of(first + "\n\n" + second, List.of(PREFIX + first, PREFIX + second)),
                Arguments.of(first + "\r\n\r\n" + second, List.of(PREFIX + first, PREFIX + second)),
                Arguments.of(first + "\n \t\n" + second, List.of(PREFIX + first, PREFIX + second)),
                Arguments.of("a".repeat(1000), List.of(PREFIX + "a".repeat(1000))),
                Arguments.of("a".repeat(1001), List.of(PREFIX + "a".repeat(1000), PREFIX + "a")),
                Arguments.of(
                        "a".repeat(1000) + " " + "b".repeat(1000),
                        List.of(PREFIX + "a".repeat(1000), PREFIX + "b".repeat(1000))),
                Arguments.of(
                        "a".repeat(500) + " " + "b".repeat(499) + " cccc",
                        List.of(PREFIX + "a".repeat(500) + " " + "b".repeat(499), PREFIX + "cccc")),
                Arguments.of(
                        "a".repeat(999) + "\uD83D\uDE00", List.of(PREFIX + "a".repeat(999), PREFIX + "\uD83D\uDE00")));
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

    @ParameterizedTest
    @MethodSource("unfitPrefixCases")
    void rejectsPrefixLeavingNoRoomForText_AC_007_5(String content, String prefix, String expectedMessage) {
        assertThatThrownBy(
                        () -> PassageSplitter.append(new ArrayList<>(), content, content, 10, true, offset -> prefix))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(expectedMessage);
    }

    private static Stream<Arguments> unfitPrefixCases() {
        return Stream.of(
                Arguments.of("body", "0123456789", "Heading path exceeds the passage size"),
                Arguments.of("\uD83D\uDE00", "012345678", "Heading path leaves no space for text"));
    }

    private List<String> split(String content) {
        return splitter.split(WikiDocumentType.OTHER, "Guide", content);
    }
}
