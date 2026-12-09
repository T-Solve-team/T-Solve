package vn.tsolve.review.service.impl;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class WorkingDaysTest {
    // 2026-12-11 is a Friday.
    private static final LocalDate FRIDAY = LocalDate.of(2026, 12, 11);

    @Test
    void AC_020_4_oneWorkingDayFromFridayIsMonday() {
        assertThat(WorkingDays.plus(FRIDAY, 1)).isEqualTo(LocalDate.of(2026, 12, 14));
    }

    @Test
    void AC_020_4_oneWorkingDayFromMidWeekIsTheNextDay() {
        assertThat(WorkingDays.plus(LocalDate.of(2026, 12, 9), 1)).isEqualTo(LocalDate.of(2026, 12, 10));
    }

    @Test
    void AC_020_4_twoWorkingDaysFromThursdayIsMonday() {
        assertThat(WorkingDays.plus(LocalDate.of(2026, 12, 10), 2)).isEqualTo(LocalDate.of(2026, 12, 14));
    }

    @Test
    void AC_020_4_twoWorkingDaysFromFridayIsTuesday() {
        assertThat(WorkingDays.plus(FRIDAY, 2)).isEqualTo(LocalDate.of(2026, 12, 15));
    }

    @Test
    void AC_020_4_fromASaturdayCountingStartsOnMonday() {
        assertThat(WorkingDays.plus(LocalDate.of(2026, 12, 12), 1)).isEqualTo(LocalDate.of(2026, 12, 14));
    }
}
