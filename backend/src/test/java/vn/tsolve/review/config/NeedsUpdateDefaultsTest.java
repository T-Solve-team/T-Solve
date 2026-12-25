package vn.tsolve.review.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.mock.env.MockEnvironment;

class NeedsUpdateDefaultsTest {

    @ParameterizedTest
    @MethodSource("validEnvironments")
    void readsConfiguredValuesOrFallbacks_AC_017_5_E12(
            MockEnvironment env, BigDecimal helpfulRate, int minRatings, int wrongMarks, int wrongDays) {
        NeedsUpdateDefaults defaults = new NeedsUpdateDefaults(env);
        assertThat(defaults.helpfulRate()).isEqualByComparingTo(helpfulRate);
        assertThat(defaults.minRatings()).isEqualTo(minRatings);
        assertThat(defaults.wrongMarks()).isEqualTo(wrongMarks);
        assertThat(defaults.wrongDays()).isEqualTo(wrongDays);
    }

    private static Stream<Arguments> validEnvironments() {
        return Stream.of(
                Arguments.of(new MockEnvironment(), new BigDecimal("0.5"), 5, 2, 30),
                Arguments.of(
                        new MockEnvironment()
                                .withProperty(NeedsUpdateDefaults.HELPFUL_RATE_VAR, "   ")
                                .withProperty(NeedsUpdateDefaults.MIN_RATINGS_VAR, "")
                                .withProperty(NeedsUpdateDefaults.WRONG_MARKS_VAR, "\t")
                                .withProperty(NeedsUpdateDefaults.WRONG_DAYS_VAR, " "),
                        new BigDecimal("0.5"),
                        5,
                        2,
                        30),
                Arguments.of(
                        new MockEnvironment()
                                .withProperty(NeedsUpdateDefaults.HELPFUL_RATE_VAR, " 0.75 ")
                                .withProperty(NeedsUpdateDefaults.MIN_RATINGS_VAR, " 10 ")
                                .withProperty(NeedsUpdateDefaults.WRONG_MARKS_VAR, " 3 ")
                                .withProperty(NeedsUpdateDefaults.WRONG_DAYS_VAR, " 14 "),
                        new BigDecimal("0.75"),
                        10,
                        3,
                        14),
                Arguments.of(
                        new MockEnvironment()
                                .withProperty(NeedsUpdateDefaults.HELPFUL_RATE_VAR, "0")
                                .withProperty(NeedsUpdateDefaults.MIN_RATINGS_VAR, "1")
                                .withProperty(NeedsUpdateDefaults.WRONG_MARKS_VAR, "1")
                                .withProperty(NeedsUpdateDefaults.WRONG_DAYS_VAR, "1"),
                        BigDecimal.ZERO,
                        1,
                        1,
                        1),
                Arguments.of(
                        new MockEnvironment().withProperty(NeedsUpdateDefaults.HELPFUL_RATE_VAR, "1"),
                        BigDecimal.ONE,
                        5,
                        2,
                        30),
                Arguments.of(
                        new MockEnvironment()
                                .withProperty("tsolve.review.needs-update.helpful-rate", "0.8")
                                .withProperty(NeedsUpdateDefaults.HELPFUL_RATE_VAR, "0.2")
                                .withProperty("tsolve.review.needs-update.min-ratings", "   ")
                                .withProperty(NeedsUpdateDefaults.MIN_RATINGS_VAR, "7"),
                        new BigDecimal("0.8"),
                        7,
                        2,
                        30));
    }

    @ParameterizedTest
    @CsvSource({
        "REVIEW_NEEDS_UPDATE_HELPFUL_RATE, abc",
        "REVIEW_NEEDS_UPDATE_HELPFUL_RATE, 1.5",
        "REVIEW_NEEDS_UPDATE_HELPFUL_RATE, -0.1",
        "REVIEW_NEEDS_UPDATE_HELPFUL_RATE, NaN",
        "REVIEW_NEEDS_UPDATE_MIN_RATINGS, abc",
        "REVIEW_NEEDS_UPDATE_MIN_RATINGS, 0",
        "REVIEW_NEEDS_UPDATE_MIN_RATINGS, -1",
        "REVIEW_NEEDS_UPDATE_MIN_RATINGS, 2.5",
        "REVIEW_NEEDS_UPDATE_WRONG_MARKS, abc",
        "REVIEW_NEEDS_UPDATE_WRONG_MARKS, 0",
        "REVIEW_NEEDS_UPDATE_WRONG_MARKS, -2",
        "REVIEW_NEEDS_UPDATE_WRONG_MARKS, 1.5",
        "REVIEW_NEEDS_UPDATE_WRONG_DAYS, abc",
        "REVIEW_NEEDS_UPDATE_WRONG_DAYS, 0",
        "REVIEW_NEEDS_UPDATE_WRONG_DAYS, -5",
        "REVIEW_NEEDS_UPDATE_WRONG_DAYS, 2.5"
    })
    void failsToStartWhenVariableIsInvalid_AC_017_5_E12(String variable, String value) {
        MockEnvironment env = new MockEnvironment().withProperty(variable, value);
        assertThatThrownBy(() -> new NeedsUpdateDefaults(env))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(variable);
    }
}
