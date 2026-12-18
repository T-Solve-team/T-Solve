package vn.tsolve.knowledgegap.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class GapTitleTest {

    @ParameterizedTest(name = "{0}")
    @MethodSource("titles")
    void trimsAndKeepsAtMost120CodePointsCuttingLongerTitlesTo119PlusEllipsis_Edge11_AC_002_3(
            String label, String text, String expected, int expectedCodePoints) {
        if (text == null) {
            assertThatThrownBy(() -> GapTitle.of(null)).isInstanceOf(NullPointerException.class);
            return;
        }

        String title = GapTitle.of(text);

        assertThat(title).isEqualTo(expected);
        assertThat(title.codePointCount(0, title.length())).isEqualTo(expectedCodePoints);
        assertNoLoneSurrogates(title);
    }

    private static Stream<Arguments> titles() {
        String exact120 = "a".repeat(120);
        String mixed = "Hướng dẫn cấu hình VPN 🔒🚀 cho nhân viên mới! ".repeat(8);
        String mixedExpected = mixed.strip();
        mixedExpected = mixedExpected.substring(0, mixedExpected.offsetByCodePoints(0, 119)) + "…";
        String rocket = "🚀";
        String lock = "🔒";
        return Stream.of(
                Arguments.of("null text is rejected", null, null, 0),
                Arguments.of("trims whitespace", "  \tHow do I reset my VPN?\n ", "How do I reset my VPN?", 22),
                Arguments.of("exactly 120 after trim", "   " + exact120 + "\t ", exact120, 120),
                Arguments.of("121 code points", "a".repeat(121), "a".repeat(119) + "…", 120),
                Arguments.of("300 code points after trim", "  " + "b".repeat(300) + "  ", "b".repeat(119) + "…", 120),
                Arguments.of("Vietnamese diacritics and emoji", "  " + mixed + "  ", mixedExpected, 120),
                Arguments.of(
                        "emoji kept whole at code point 119",
                        "a".repeat(118) + rocket + "bc",
                        "a".repeat(118) + rocket + "…",
                        120),
                Arguments.of("emoji exactly at 120", "a".repeat(119) + rocket, "a".repeat(119) + rocket, 120),
                Arguments.of("emoji cut before it", "a".repeat(119) + rocket + "x", "a".repeat(119) + "…", 120),
                Arguments.of("125 emojis", lock.repeat(125), lock.repeat(119) + "…", 120));
    }

    private static void assertNoLoneSurrogates(String text) {
        for (int i = 0; i < text.length(); i++) {
            char current = text.charAt(i);
            if (Character.isHighSurrogate(current)) {
                assertThat(i + 1).isLessThan(text.length());
                assertThat(Character.isLowSurrogate(text.charAt(i + 1))).isTrue();
                i++;
            } else {
                assertThat(Character.isLowSurrogate(current)).isFalse();
            }
        }
    }
}
