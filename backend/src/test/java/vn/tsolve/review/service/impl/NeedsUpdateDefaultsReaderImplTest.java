package vn.tsolve.review.service.impl;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.mock.env.MockEnvironment;
import vn.tsolve.review.config.NeedsUpdateDefaults;
import vn.tsolve.review.dto.NeedsUpdateDefaultValues;

class NeedsUpdateDefaultsReaderImplTest {

    @ParameterizedTest
    @MethodSource("environments")
    void exposesValidatedValuesOrFallbacks_AC_017_5(MockEnvironment env, NeedsUpdateDefaultValues expected) {
        NeedsUpdateDefaultValues values = new NeedsUpdateDefaultsReaderImpl(new NeedsUpdateDefaults(env)).defaults();

        assertThat(values).isEqualTo(expected);
    }

    private static Stream<Arguments> environments() {
        return Stream.of(
                Arguments.of(
                        new MockEnvironment()
                                .withProperty(NeedsUpdateDefaults.HELPFUL_RATE_VAR, "0.6")
                                .withProperty(NeedsUpdateDefaults.MIN_RATINGS_VAR, "8")
                                .withProperty(NeedsUpdateDefaults.WRONG_MARKS_VAR, "4")
                                .withProperty(NeedsUpdateDefaults.WRONG_DAYS_VAR, "45"),
                        new NeedsUpdateDefaultValues(new BigDecimal("0.6"), 8, 4, 45)),
                Arguments.of(
                        new MockEnvironment(),
                        new NeedsUpdateDefaultValues(
                                NeedsUpdateDefaults.DEFAULT_HELPFUL_RATE,
                                NeedsUpdateDefaults.DEFAULT_MIN_RATINGS,
                                NeedsUpdateDefaults.DEFAULT_WRONG_MARKS,
                                NeedsUpdateDefaults.DEFAULT_WRONG_DAYS)));
    }
}
