package vn.tsolve.review.service.impl;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import vn.tsolve.review.config.NeedsUpdateDefaults;
import vn.tsolve.review.dto.NeedsUpdateDefaultValues;

class NeedsUpdateDefaultsReaderImplTest {

    @Test
    void exposesTheValidatedEnvironmentValues_AC_017_5() {
        MockEnvironment env = new MockEnvironment()
                .withProperty(NeedsUpdateDefaults.HELPFUL_RATE_VAR, "0.6")
                .withProperty(NeedsUpdateDefaults.MIN_RATINGS_VAR, "8")
                .withProperty(NeedsUpdateDefaults.WRONG_MARKS_VAR, "4")
                .withProperty(NeedsUpdateDefaults.WRONG_DAYS_VAR, "45");

        NeedsUpdateDefaultValues values = new NeedsUpdateDefaultsReaderImpl(new NeedsUpdateDefaults(env)).defaults();

        assertThat(values).isEqualTo(new NeedsUpdateDefaultValues(new BigDecimal("0.6"), 8, 4, 45));
    }

    @Test
    void exposesTheFallbacksWhenUnset_AC_017_5() {
        NeedsUpdateDefaultValues values =
                new NeedsUpdateDefaultsReaderImpl(new NeedsUpdateDefaults(new MockEnvironment())).defaults();

        assertThat(values)
                .isEqualTo(new NeedsUpdateDefaultValues(
                        NeedsUpdateDefaults.DEFAULT_HELPFUL_RATE,
                        NeedsUpdateDefaults.DEFAULT_MIN_RATINGS,
                        NeedsUpdateDefaults.DEFAULT_WRONG_MARKS,
                        NeedsUpdateDefaults.DEFAULT_WRONG_DAYS));
    }
}
