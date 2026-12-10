package vn.tsolve.knowledgegap.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class GapTitleTest {

    @Test
    void trimsWhitespaceAndKeepsTitleUpTo120CodePoints_AC_002_3() {
        assertThat(GapTitle.of("  \tHow do I reset my VPN?\n ")).isEqualTo("How do I reset my VPN?");

        String exact120 = "a".repeat(120);
        assertThat(GapTitle.of("   " + exact120 + "\t ")).isEqualTo(exact120);
        assertThat(GapTitle.of(exact120).codePointCount(0, exact120.length())).isEqualTo(120);
    }

    @Test
    void truncatesTitlesOver120CodePointsTo119PlusEllipsis_AC_002_3() {
        String title121 = "a".repeat(121);
        String result121 = GapTitle.of(title121);
        assertThat(result121).isEqualTo("a".repeat(119) + "\u2026");
        assertThat(result121.codePointCount(0, result121.length())).isEqualTo(120);

        String title300 = "b".repeat(300);
        String result300 = GapTitle.of("  " + title300 + "  ");
        assertThat(result300).isEqualTo("b".repeat(119) + "\u2026");
        assertThat(result300.codePointCount(0, result300.length())).isEqualTo(120);
    }

    @Test
    void truncatesEmojiAndVietnameseDiacriticsByCodePointsWithoutSplittingSurrogates_Edge11_AC_002_3() {
        String longMixed = "  " + "Hướng dẫn cấu hình VPN 🔒🚀 cho nhân viên mới! ".repeat(8) + "  ";
        assertThat(longMixed.strip().codePointCount(0, longMixed.strip().length()))
                .isGreaterThan(300);

        String cut = GapTitle.of(longMixed);
        assertThat(cut.codePointCount(0, cut.length())).isEqualTo(120);
        assertThat(cut).endsWith("\u2026");
        assertNoLoneSurrogates(cut);

        String emojiAt119 = "a".repeat(118) + "\uD83D\uDE80" + "bc";
        String cutWithEmoji = GapTitle.of(emojiAt119);
        assertThat(cutWithEmoji).isEqualTo("a".repeat(118) + "\uD83D\uDE80\u2026");
        assertThat(cutWithEmoji.codePointCount(0, cutWithEmoji.length())).isEqualTo(120);
        assertNoLoneSurrogates(cutWithEmoji);

        String emojiAt120Exact = "a".repeat(119) + "\uD83D\uDE80";
        assertThat(GapTitle.of(emojiAt120Exact)).isEqualTo(emojiAt120Exact);

        String emojiAt120Overflow = "a".repeat(119) + "\uD83D\uDE80x";
        String cutBeforeEmoji = GapTitle.of(emojiAt120Overflow);
        assertThat(cutBeforeEmoji).isEqualTo("a".repeat(119) + "\u2026");
        assertThat(cutBeforeEmoji.codePointCount(0, cutBeforeEmoji.length())).isEqualTo(120);
        assertNoLoneSurrogates(cutBeforeEmoji);

        String allEmojis = "\uD83D\uDD12".repeat(125);
        String cutEmojis = GapTitle.of(allEmojis);
        assertThat(cutEmojis).isEqualTo("\uD83D\uDD12".repeat(119) + "\u2026");
        assertThat(cutEmojis.codePointCount(0, cutEmojis.length())).isEqualTo(120);
        assertNoLoneSurrogates(cutEmojis);
    }

    @Test
    void rejectsNullText_AC_002_3() {
        assertThatThrownBy(() -> GapTitle.of(null)).isInstanceOf(NullPointerException.class);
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
