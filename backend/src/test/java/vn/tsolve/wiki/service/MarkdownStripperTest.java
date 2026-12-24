package vn.tsolve.wiki.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class MarkdownStripperTest {
    private final MarkdownStripper stripper = new MarkdownStripper();

    @Test
    void stripsInlineMarkupWhileKeepingTextEscapesAndListMarkers_AC_008_7() {
        String markdown = """
                **bold** __strong__ *italic* _emphasis_ ~~removed~~ file_name `code_name`
                [Read **this**](https://example.test/guide) ![image](https://example.test/image)
                First<br>second<br/>third<BR />fourth
                \\*literal\\* \\[literal\\] \\_word\\_ \\q
                &amp; &lt; &gt; &quot; &#39; &nbsp; &amp;lt; <tag>
                - Dash
                * Star
                + Plus
                1. First
                2) Second""";

        assertThat(stripper.strip(markdown).lines())
                .containsExactly(
                        "bold strong italic emphasis removed file_name code_name",
                        "Read this",
                        "First second third fourth",
                        "*literal* [literal] _word_ \\q",
                        "& < > \" '   &lt; <tag>",
                        "- Dash",
                        "* Star",
                        "+ Plus",
                        "1. First",
                        "2) Second");
    }

    @Test
    @DisplayName("Keeps emphasis within its paragraph (BUG-426)")
    void doesNotPairEmphasisAcrossParagraphs_BUG_426_AC_008_7() {
        assertThat(stripper.strip("a*b\n\nc*d")).isEqualTo("a*b\n\nc*d");
        assertThat(stripper.strip("a*b\n  \nc*d")).isEqualTo("a*b\n\nc*d");
        assertThat(stripper.strip("*one\ntwo*")).isEqualTo("one\ntwo");
    }

    @Test
    @DisplayName("Strips links with brackets in their labels (BUG-427)")
    void stripsLinkWithNestedBracketsInText_BUG_427_AC_008_7() {
        assertThat(stripper.strip("[a [b] c](https://x.y)")).isEqualTo("a [b] c");
        assertThat(stripper.strip("[a [b] c](https://x.y/(path)) after ![a [b] c](https://x.y/image)"))
                .isEqualTo("a [b] c after");
    }

    @Test
    void stripsBlockMarkupButKeepsCodeExactlyAsWritten_AC_008_7() {
        String markdown = """
                # Main heading ###
                > A quoted line
                <!-- layout
                comment -->

                ---
                ****
                ___
                ```java
                # literal
                **literal** <br> <!-- literal -->
                ```
                ~~~~txt
                > keep these characters
                ~~~~
                Closing text.""";

        assertThat(stripper.strip(markdown).lines().filter(line -> !line.isBlank()))
                .containsExactly(
                        "Main heading",
                        "A quoted line",
                        "# literal",
                        "**literal** <br> <!-- literal -->",
                        "> keep these characters",
                        "Closing text.");
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(
            strings = {
                "2*3*4",
                "2**3**4",
                "Xóa /tmp/*.tmp và /var/log/*.gz",
                "src/**/*.ts, lib/**/*.ts",
                "số*lượng*giá",
                "/var/log/app_*.gz /var/log/db_*.gz"
            })
    void keepsALiteralAsteriskAfterALetterDigitOrSlash_BUG_517_AC_008_7(String text) {
        assertThat(stripper.strip(text)).isEqualTo(text);
    }

    @Test
    void stillStripsEmphasisNextToPunctuation_BUG_517_AC_008_7() {
        assertThat(stripper.strip("(**Bước 1**): *mở* \"***VPN***\"; _**tắt**_, rồi **bấm**."))
                .isEqualTo("(Bước 1): mở \"VPN\"; tắt, rồi bấm.");
    }
}
