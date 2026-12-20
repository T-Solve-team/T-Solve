package vn.tsolve.wiki.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ConfluenceStorageTextTest {
    private final ConfluenceStorageText text = new ConfluenceStorageText(new TextCleaner());

    @Test
    void putsEachHeadingParagraphAndListItemOnItsOwnLine_AC_009_7() {
        String storage = "<h1>Reset a password</h1><p>Open the <strong>admin</strong> page.</p>"
                + "<ul><li>Pick the user<ul><li>by email</li></ul></li><li>Click Reset</li></ul>";

        assertThat(text.toText(storage))
                .isEqualTo("Reset a password\nOpen the admin page.\nPick the user\nby email\nClick Reset");
    }

    @Test
    void writesTableRowsAsHeaderCellPairs_AC_009_7() {
        String storage = "<table><tbody><tr><th>Code</th><th>Meaning</th></tr>"
                + "<tr><td>E1</td><td>Disk full</td></tr><tr><td>E2</td><td></td></tr></tbody></table>";

        assertThat(text.toText(storage)).isEqualTo("Code: E1; Meaning: Disk full\nCode: E2");
    }

    @Test
    void namesAnEmptyHeaderByItsColumnNumber_AC_009_7() {
        String storage = "<table><tbody><tr><th>Code</th><th></th></tr><tr><td>E1</td><td>x</td></tr></tbody></table>";

        assertThat(text.toText(storage)).isEqualTo("Code: E1; Column 2: x");
    }

    @Test
    void keepsMacroBodiesAndDropsTheirParameters_AC_009_7() {
        String storage = "<ac:structured-macro ac:name=\"code\"><ac:parameter ac:name=\"language\">bash</ac:parameter>"
                + "<ac:plain-text-body><![CDATA[sudo reboot\nexit]]></ac:plain-text-body></ac:structured-macro>"
                + "<ac:structured-macro ac:name=\"info\"><ac:rich-text-body><p>Be careful</p></ac:rich-text-body>"
                + "</ac:structured-macro><p><ac:image><ri:attachment ri:filename=\"a.png\"/></ac:image></p>";

        assertThat(text.toText(storage)).isEqualTo("sudo reboot\nexit\nBe careful");
    }

    @Test
    void decodesHtmlEntitiesAndCleansTheText_AC_009_7() {
        assertThat(text.toText("<p>A&nbsp;&amp;&nbsp;B&hellip;\u200b</p><p>caf\u0065\u0301</p>"))
                .isEqualTo("A & B…\ncafé");
    }

    @Test
    void answersEmptyTextForAnEmptyOrMacroOnlyBody_AC_009_7() {
        assertThat(text.toText("")).isEmpty();
        assertThat(text.toText("<ac:structured-macro ac:name=\"toc\"/>")).isEmpty();
    }
}
