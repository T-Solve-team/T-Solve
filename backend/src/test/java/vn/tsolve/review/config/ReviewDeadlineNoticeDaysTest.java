package vn.tsolve.review.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.env.MockEnvironment;

class ReviewDeadlineNoticeDaysTest {
    private static final String PROPERTY = "tsolve.review.deadline-notice-days";

    @ParameterizedTest
    @MethodSource("validEnvironments")
    void AC_020_4_readsConfiguredValueOrDefaultsToOne(MockEnvironment env, int expected) {
        assertThat(new ReviewDeadlineNoticeDays(env).value()).isEqualTo(expected);
    }

    private static Stream<Arguments> validEnvironments() {
        return Stream.of(
                Arguments.of(new MockEnvironment(), 1),
                Arguments.of(new MockEnvironment().withProperty(PROPERTY, "  "), 1),
                Arguments.of(new MockEnvironment().withProperty(PROPERTY, " 3 "), 3));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "abc", "1.5"})
    void AC_020_4_aValueThatIsNotAPositiveIntegerFailsStartup(String raw) {
        assertThatThrownBy(() -> new ReviewDeadlineNoticeDays(new MockEnvironment().withProperty(PROPERTY, raw)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("REVIEW_DEADLINE_NOTICE_DAYS");
    }
}
