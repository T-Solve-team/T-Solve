package vn.tsolve.review.service.impl;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class WorkingDaysTest {

    @ParameterizedTest
    @CsvSource({
        "2026-12-11, 1, 2026-12-14",
        "2026-12-09, 1, 2026-12-10",
        "2026-12-10, 2, 2026-12-14",
        "2026-12-11, 2, 2026-12-15",
        "2026-12-12, 1, 2026-12-14"
    })
    void AC_020_4_addsWorkingDaysSkippingWeekends(LocalDate from, int days, LocalDate expected) {
        assertThat(WorkingDays.plus(from, days)).isEqualTo(expected);
    }
}
