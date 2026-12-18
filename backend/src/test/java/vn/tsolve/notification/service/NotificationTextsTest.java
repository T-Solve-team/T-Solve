package vn.tsolve.notification.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class NotificationTextsTest {

    private static final int MAX = 1000;

    @Test
    void AC_001_5_keepsNullAndFittingTextUnchanged() {
        assertThat(NotificationTexts.fit(null)).isNull();
        assertThat(NotificationTexts.fit("short\nreason")).isEqualTo("short\nreason");
        String exact = "a".repeat(MAX);
        assertThat(NotificationTexts.fit(exact)).isEqualTo(exact);
    }

    @Test
    void AC_001_5_cutsLongTextAtAWordBoundaryAndEndsWithAnEllipsis() {
        String text = "word ".repeat(300);

        String fitted = NotificationTexts.fit(text);

        assertThat(fitted.length()).isLessThanOrEqualTo(MAX);
        assertThat(fitted).endsWith("word…").doesNotContain(" …");
        assertThat(text).startsWith(fitted.substring(0, fitted.length() - 1));
    }

    @Test
    void AC_001_5_cutsAWordlessTextAtTheLimitWithoutSplittingASurrogatePair() {
        String text = "😀".repeat(800);

        String fitted = NotificationTexts.fit(text);

        assertThat(fitted.length()).isLessThanOrEqualTo(MAX);
        assertThat(fitted).endsWith("…");
        String body = fitted.substring(0, fitted.length() - 1);
        assertThat(body).isNotEmpty();
        assertThat(body.codePoints().allMatch(cp -> cp == 0x1F600)).isTrue();
    }
}
