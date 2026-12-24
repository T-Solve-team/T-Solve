package vn.tsolve.review.service.impl;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import vn.tsolve.common.workspace.WorkingHoursSettings;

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
        assertThat(WorkingDays.plus(from, days, WorkingHoursSettings.DEFAULT.weekdays()))
                .isEqualTo(expected);
    }

    @org.junit.jupiter.api.Test
    void countsOnlyTheWorkspacesWeekdays_BUG_581_D_R8() {
        var weekdays = java.util.Set.of(java.time.DayOfWeek.SATURDAY, java.time.DayOfWeek.TUESDAY);

        // Wednesday 23 December 2026: Saturday 26, Tuesday 29, Saturday 2 January.
        assertThat(WorkingDays.plus(LocalDate.of(2026, 12, 23), 3, weekdays)).isEqualTo(LocalDate.of(2027, 1, 2));
    }
}
