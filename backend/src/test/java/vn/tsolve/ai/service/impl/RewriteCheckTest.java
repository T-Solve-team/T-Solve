package vn.tsolve.ai.service.impl;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class RewriteCheckTest {
    private static final String STEPS = "cam nut vao usb bo thu, cho den trang, rut ra, cam laptop, bam nut";

    @Test
    void keepsTheOriginalWhenTheModelChangesAnAction_AC_005_1_BUG_635() {
        String answer = "Cắm nút vào USB bộ thu. Chờ đến trang. Rút ra. Tắt laptop. Bấm nút.";

        assertThat(RewriteCheck.keepMeaning(STEPS, answer)).isEqualTo(STEPS);
    }

    @Test
    void keepsPunctuationAndCapitalsWithoutGuessedAccents_AC_005_1_BUG_635() {
        String answer = "Cắm nút vào USB bộ thu. Chờ đến trang. Rút ra. Cắm laptop. Bấm nút.";

        assertThat(RewriteCheck.keepMeaning(STEPS, answer))
                .isEqualTo("Cam nut vao USB bo thu. Cho den trang. Rut ra. Cam laptop. Bam nut.");
    }

    @Test
    void countsDistinctWordsOnlyInTheirOwnSentence_AC_005_1_BUG_635() {
        String original = "VPN login fails; VPN drops drops every hour";

        assertThat(RewriteCheck.keepMeaning(original, "VPN login fails.")).isEqualTo(original);
        String oneThird = "VPN login fails and the connection drops.";
        assertThat(RewriteCheck.keepMeaning(original, oneThird)).isEqualTo(oneThird);
    }

    @Test
    void checksLinesButIgnoresShortSentences_AC_005_1_BUG_635() {
        String original = "Restart the client\nSave the new password first";

        assertThat(RewriteCheck.keepMeaning(original, "Restart the client.")).isEqualTo(original);
        String answer = "Save the new password first.";
        assertThat(RewriteCheck.keepMeaning(original, answer)).isEqualTo(answer);
    }
}
