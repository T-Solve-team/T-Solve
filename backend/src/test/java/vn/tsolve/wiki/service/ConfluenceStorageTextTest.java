package vn.tsolve.wiki.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class ConfluenceStorageTextTest {
    private final ConfluenceStorageText text = new ConfluenceStorageText(new TextCleaner());

    @ParameterizedTest
    @MethodSource("cases")
    void convertsConfluenceStorageToPlainText_AC_009_7(String storage, String expected) {
        assertThat(text.toText(storage)).isEqualTo(expected);
    }

    private static Stream<Arguments> cases() {
        return Stream.of(
                Arguments.of(
                        "<h1>Reset a password</h1><p>Open the <strong>admin</strong> page.</p>"
                                + "<ul><li>Pick the user<ul><li>by email</li></ul></li><li>Click Reset</li></ul>",
                        "Reset a password\nOpen the admin page.\nPick the user\nby email\nClick Reset"),
                Arguments.of(
                        "<table><tbody><tr><th>Code</th><th>Meaning</th></tr>"
                                + "<tr><span/><td>E1</td><td>Disk full</td></tr>"
                                + "<tr><td>E2</td><td></td></tr>"
                                + "<tr><td></td><td></td></tr></tbody></table>",
                        "Code: E1; Meaning: Disk full\nCode: E2"),
                Arguments.of(
                        "<table><tbody><tr><th>Code</th><th></th></tr>"
                                + "<tr><td>E1</td><td>x</td><td>extra</td></tr></tbody></table>",
                        "Code: E1; Column 2: x; Column 3: extra"),
                Arguments.of(
                        "<!-- internal note --><pre><code>first\nsecond</code></pre>"
                                + "<ac:structured-macro ac:name=\"code\">"
                                + "<ac:parameter ac:name=\"language\">bash</ac:parameter>"
                                + "<ac:plain-text-body><![CDATA[sudo reboot\nexit]]></ac:plain-text-body>"
                                + "</ac:structured-macro>"
                                + "<ac:structured-macro ac:name=\"info\">"
                                + "<ac:rich-text-body><p>Be careful</p></ac:rich-text-body>"
                                + "</ac:structured-macro>"
                                + "<p><ac:image><ri:attachment ri:filename=\"a.png\"/></ac:image></p>",
                        "first\nsecond\nsudo reboot\nexit\nBe careful"),
                Arguments.of("<p>A&nbsp;&amp;&nbsp;B&hellip;\u200b</p><p>caf\u0065\u0301</p>", "A & B…\ncafé"),
                Arguments.of("", ""),
                Arguments.of("<ac:structured-macro ac:name=\"toc\"/>", ""),
                Arguments.of(null, ""));
    }
}
