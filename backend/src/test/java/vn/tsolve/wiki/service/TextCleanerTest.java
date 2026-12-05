package vn.tsolve.wiki.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class TextCleanerTest {
    private final TextCleaner cleaner = new TextCleaner();

    @Test
    void normalizesUnicodeInvisiblesAndWhitespace_AC_008_2() {
        String raw = "Tie\u0302\u0301ng\u0000\u0001\u007f\u0085\u200b\u200c\u200d\u2060\ufeff\u00ad"
                + "\t\u00a0  Việt  \r\n \r\n\rDòng sau\t ";
        assertThat(cleaner.clean(raw)).isEqualTo("Tiếng Việt\n\nDòng sau");
    }

    @Test
    @DisplayName("Preserves indent when collapsing spaces (BUG-428)")
    void keepsLineIndentationWhenCollapsingSpaces_BUG_428_AC_008_2() {
        assertThat(cleaner.clean("    # step\n  - nested   item")).isEqualTo("    # step\n  - nested item");
        assertThat(cleaner.clean("\t\u00a0# step   \n    \n  - nested   item  "))
                .isEqualTo("  # step\n\n  - nested item");
    }

    @Test
    void joinsOnlyHyphenatedWordsAndRemovesContentsLeaders_AC_008_3() {
        String raw = """
                Contents .... 10
                Chapter … … 12
                Detail · · · · 14
                infor-
                mation
                học-
                tập
                Keep-
                Capital
                Three ... 8
                A sentence wraps
                naturally here""";
        assertThat(cleaner.clean(raw))
                .isEqualTo("information\nhọctập\nKeep-\nCapital\nThree ... 8\nA sentence wraps\nnaturally here");
    }
}
