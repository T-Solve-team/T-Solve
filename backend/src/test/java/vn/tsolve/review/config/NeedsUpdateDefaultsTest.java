package vn.tsolve.review.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.env.MockEnvironment;

class NeedsUpdateDefaultsTest {

    @Test
    void usesDefaultsWhenVariablesAreUnsetOrBlank_AC_017_5_E12() {
        NeedsUpdateDefaults unset = new NeedsUpdateDefaults(new MockEnvironment());
        assertThat(unset.helpfulRate()).isEqualByComparingTo(new BigDecimal("0.5"));
        assertThat(unset.minRatings()).isEqualTo(5);
        assertThat(unset.wrongMarks()).isEqualTo(2);
        assertThat(unset.wrongDays()).isEqualTo(30);

        MockEnvironment blank = new MockEnvironment()
                .withProperty(NeedsUpdateDefaults.HELPFUL_RATE_VAR, "   ")
                .withProperty(NeedsUpdateDefaults.MIN_RATINGS_VAR, "")
                .withProperty(NeedsUpdateDefaults.WRONG_MARKS_VAR, "\t")
                .withProperty(NeedsUpdateDefaults.WRONG_DAYS_VAR, " ");
        NeedsUpdateDefaults fromBlank = new NeedsUpdateDefaults(blank);
        assertThat(fromBlank.helpfulRate()).isEqualByComparingTo(new BigDecimal("0.5"));
        assertThat(fromBlank.minRatings()).isEqualTo(5);
        assertThat(fromBlank.wrongMarks()).isEqualTo(2);
        assertThat(fromBlank.wrongDays()).isEqualTo(30);
    }

    @Test
    void readsConfiguredValuesFromEnvironment_AC_017_5() {
        MockEnvironment env = new MockEnvironment()
                .withProperty(NeedsUpdateDefaults.HELPFUL_RATE_VAR, " 0.75 ")
                .withProperty(NeedsUpdateDefaults.MIN_RATINGS_VAR, " 10 ")
                .withProperty(NeedsUpdateDefaults.WRONG_MARKS_VAR, " 3 ")
                .withProperty(NeedsUpdateDefaults.WRONG_DAYS_VAR, " 14 ");

        NeedsUpdateDefaults defaults = new NeedsUpdateDefaults(env);
        assertThat(defaults.helpfulRate()).isEqualByComparingTo(new BigDecimal("0.75"));
        assertThat(defaults.minRatings()).isEqualTo(10);
        assertThat(defaults.wrongMarks()).isEqualTo(3);
        assertThat(defaults.wrongDays()).isEqualTo(14);

        MockEnvironment boundaries = new MockEnvironment()
                .withProperty(NeedsUpdateDefaults.HELPFUL_RATE_VAR, "0")
                .withProperty(NeedsUpdateDefaults.MIN_RATINGS_VAR, "1")
                .withProperty(NeedsUpdateDefaults.WRONG_MARKS_VAR, "1")
                .withProperty(NeedsUpdateDefaults.WRONG_DAYS_VAR, "1");
        NeedsUpdateDefaults minValues = new NeedsUpdateDefaults(boundaries);
        assertThat(minValues.helpfulRate()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(minValues.minRatings()).isEqualTo(1);
        assertThat(minValues.wrongMarks()).isEqualTo(1);
        assertThat(minValues.wrongDays()).isEqualTo(1);

        MockEnvironment upperRate = new MockEnvironment().withProperty(NeedsUpdateDefaults.HELPFUL_RATE_VAR, "1");
        assertThat(new NeedsUpdateDefaults(upperRate).helpfulRate()).isEqualByComparingTo(BigDecimal.ONE);
    }

    @ParameterizedTest
    @ValueSource(strings = {"abc", "1.5", "-0.1", "NaN"})
    void failsToStartWhenHelpfulRateIsInvalid_AC_017_5_E12(String value) {
        MockEnvironment env = new MockEnvironment().withProperty(NeedsUpdateDefaults.HELPFUL_RATE_VAR, value);
        assertThatThrownBy(() -> new NeedsUpdateDefaults(env))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(NeedsUpdateDefaults.HELPFUL_RATE_VAR);
    }

    @ParameterizedTest
    @ValueSource(strings = {"abc", "0", "-1", "2.5"})
    void failsToStartWhenMinRatingsIsInvalid_AC_017_5_E12(String value) {
        MockEnvironment env = new MockEnvironment().withProperty(NeedsUpdateDefaults.MIN_RATINGS_VAR, value);
        assertThatThrownBy(() -> new NeedsUpdateDefaults(env))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(NeedsUpdateDefaults.MIN_RATINGS_VAR);
    }

    @ParameterizedTest
    @ValueSource(strings = {"abc", "0", "-2", "1.5"})
    void failsToStartWhenWrongMarksIsInvalid_AC_017_5_E12(String value) {
        MockEnvironment env = new MockEnvironment().withProperty(NeedsUpdateDefaults.WRONG_MARKS_VAR, value);
        assertThatThrownBy(() -> new NeedsUpdateDefaults(env))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(NeedsUpdateDefaults.WRONG_MARKS_VAR);
    }

    @ParameterizedTest
    @ValueSource(strings = {"abc", "0", "-5", "2.5"})
    void failsToStartWhenWrongDaysIsInvalid_AC_017_5_E12(String value) {
        MockEnvironment env = new MockEnvironment().withProperty(NeedsUpdateDefaults.WRONG_DAYS_VAR, value);
        assertThatThrownBy(() -> new NeedsUpdateDefaults(env))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(NeedsUpdateDefaults.WRONG_DAYS_VAR);
    }
}
