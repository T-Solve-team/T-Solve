package vn.tsolve.ticket.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import vn.tsolve.identity.TwoTenantDatabases;

/** The review due date the four Ticket writes share, on PostgreSQL (ticket-review D-R8, BUG-581). */
class ReviewDueDateIT {
    private static final String MON_TO_FRI = "1,2,3,4,5";

    private final NamedParameterJdbcTemplate jdbc = new NamedParameterJdbcTemplate(TwoTenantDatabases.tenantA());

    @ParameterizedTest
    @CsvSource(
            nullValues = "null",
            value = {
                // Friday 25 December 2026 plus 3 working days is Wednesday, not Monday.
                "2026-12-25, 3, 2026-12-30",
                "2026-12-26, 1, 2026-12-28",
                "2026-12-21, 5, 2026-12-28",
                "2026-12-25, null, 2026-12-30",
                "2026-12-25, 0, 2026-12-30",
            })
    void skipsTheWeekend_BUG_581_AC_009_11_AC_013_5(LocalDate today, Integer range, LocalDate expected) {
        assertThat(dueDate(today, range, MON_TO_FRI)).isEqualTo(expected);
    }

    @Test
    void matchesCountingDayByDayForEveryStartRangeAndWeek_BUG_581() {
        LocalDate monday = LocalDate.of(2026, 12, 21);
        for (String weekdays : List.of(MON_TO_FRI, "2,6", "7", "1,2,3,4,5,6,7")) {
            Set<DayOfWeek> days = java.util.Arrays.stream(weekdays.split(","))
                    .map(day -> DayOfWeek.of(Integer.parseInt(day)))
                    .collect(Collectors.toSet());
            for (int start = 0; start < 7; start++) {
                for (int range = 1; range <= 15; range++) {
                    LocalDate today = monday.plusDays(start);
                    assertThat(dueDate(today, range, weekdays))
                            .as("%s + %s of %s", today, range, weekdays)
                            .isEqualTo(dayByDay(today, range, days));
                }
            }
        }
    }

    private LocalDate dueDate(LocalDate today, Integer range, String weekdays) {
        Map<String, Object> params = new HashMap<>();
        params.put("today", today);
        params.put("range", range);
        params.put("weekdays", weekdays);
        return jdbc.queryForObject(
                "select " + TicketRepository.REVIEW_DUE_DATE + " from (select cast(:range as int) as review_range) p",
                params,
                LocalDate.class);
    }

    private static LocalDate dayByDay(LocalDate from, int days, Set<DayOfWeek> weekdays) {
        LocalDate date = from;
        for (int left = days; left > 0; ) {
            date = date.plusDays(1);
            if (weekdays.contains(date.getDayOfWeek())) {
                left--;
            }
        }
        return date;
    }
}
