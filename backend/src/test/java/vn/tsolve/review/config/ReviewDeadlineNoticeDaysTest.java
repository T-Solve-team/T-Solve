package vn.tsolve.review.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.env.MockEnvironment;

class ReviewDeadlineNoticeDaysTest {
    private static final String PROPERTY = "tsolve.review.deadline-notice-days";

    @Test
    void AC_020_4_defaultsToOneWhenUnsetOrBlank() {
        assertThat(new ReviewDeadlineNoticeDays(new MockEnvironment()).value()).isEqualTo(1);
        assertThat(new ReviewDeadlineNoticeDays(new MockEnvironment().withProperty(PROPERTY, "  ")).value())
                .isEqualTo(1);
    }

    @Test
    void AC_020_4_readsTheConfiguredValue() {
        assertThat(new ReviewDeadlineNoticeDays(new MockEnvironment().withProperty(PROPERTY, " 3 ")).value())
                .isEqualTo(3);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "abc", "1.5"})
    void AC_020_4_aValueThatIsNotAPositiveIntegerFailsStartup(String raw) {
        assertThatThrownBy(() -> new ReviewDeadlineNoticeDays(new MockEnvironment().withProperty(PROPERTY, raw)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("REVIEW_DEADLINE_NOTICE_DAYS");
    }
}
