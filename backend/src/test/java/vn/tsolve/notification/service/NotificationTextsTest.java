package vn.tsolve.notification.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class NotificationTextsTest {

    private static final int MAX = 1000;

    @ParameterizedTest
    @MethodSource("cases")
    void AC_001_5_fitsNotificationTextWithinLimit(String input, String expected) {
        assertThat(NotificationTexts.fit(input)).isEqualTo(expected);
    }

    private static Stream<Arguments> cases() {
        String exact = "a".repeat(MAX);
        return Stream.of(
                Arguments.of(null, null),
                Arguments.of("short\nreason", "short\nreason"),
                Arguments.of(exact, exact),
                Arguments.of("word ".repeat(300), "word ".repeat(199) + "word…"),
                Arguments.of("😀".repeat(800), "😀".repeat(499) + "…"));
    }
}
