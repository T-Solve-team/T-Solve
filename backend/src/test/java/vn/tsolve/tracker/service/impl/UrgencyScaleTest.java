package vn.tsolve.tracker.service.impl;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import vn.tsolve.common.workspace.WorkingHours;
import vn.tsolve.common.workspace.WorkingHoursSettings;
import vn.tsolve.tracker.dto.TrackerUrgencyFields;
import vn.tsolve.tracker.dto.Urgency;
import vn.tsolve.tracker.dto.Urgency.Source;
import vn.tsolve.workspace.hours.WorkingTimeCalculator;

/** STORY-023: the urgency level of an Issue. Working hours are 08:00–17:00, Monday to Friday, in Viet Nam. */
class UrgencyScaleTest {

    /** Monday 28 December 2026, 09:00 in Viet Nam. */
    private static final Instant NOW = Instant.parse("2026-12-28T02:00:00Z");

    private final UrgencyScale scale = new UrgencyScale(new DefaultHours(), List.of(4, 8, 24, 40), NOW);

    @ParameterizedTest
    @CsvSource({"Highest,5", "High,4", "medium,3", "LOW,2", " Lowest ,1"})
    void readsThePriority_AC_023_11(String priority, int level) {
        assertThat(scale.of(issue(priority, null, null))).isEqualTo(new Urgency(level, Source.PRIORITY));
    }

    @Test
    void takesLevelThreeWithoutAnyInformation_AC_023_10_AC_023_11() {
        assertThat(scale.of(issue(null, null, null))).isEqualTo(new Urgency(3, Source.NONE));
        assertThat(scale.of(issue("Blocker", null, null))).isEqualTo(new Urgency(3, Source.NONE));
    }

    @ParameterizedTest
    @CsvSource({
        // Already breached; 3 h 59 min; exactly 4 h; exactly 8 h (Monday 17:00).
        "2026-12-28T01:00:00Z,5",
        "2026-12-28T05:59:00Z,5",
        "2026-12-28T06:00:00Z,4",
        "2026-12-28T10:00:00Z,3",
        // Thursday 08:00 is 8 + 9 + 9 = 26 h; Friday 14:00 is 8 + 9 + 9 + 9 + 6 = 41 h.
        "2026-12-31T01:00:00Z,2",
        "2027-01-01T07:00:00Z,1"
    })
    void countsWorkingHoursToTheSlaBreach_AC_023_12_AC_023_13(Instant breach, int level) {
        assertThat(scale.of(issue(null, null, breach))).isEqualTo(new Urgency(level, Source.SLA));
    }

    @Test
    void takesTheEndOfTheDueDayInTheWorkspaceTimeZone_AC_023_12() {
        assertThat(scale.of(issue(null, LocalDate.of(2026, 12, 27), null)).level())
                .isEqualTo(5);
        // 8 working hours are left on the day itself.
        assertThat(scale.of(issue(null, LocalDate.of(2026, 12, 28), null))).isEqualTo(new Urgency(3, Source.DUE_DATE));
        assertThat(scale.of(issue(null, LocalDate.of(2027, 1, 15), null)).level())
                .isEqualTo(1);
    }

    @Test
    void acceptsADueDateInADistantYear_AC_023_12() {
        assertThat(scale.of(issue(null, LocalDate.of(9999, 12, 31), null)).level())
                .isEqualTo(1);
    }

    @Test
    void takesTheMostUrgentOfTheThree_AC_023_10() {
        Instant farBreach = Instant.parse("2027-01-29T02:00:00Z");
        LocalDate farDay = LocalDate.of(2027, 1, 29);

        assertThat(scale.of(issue("Highest", farDay, farBreach))).isEqualTo(new Urgency(5, Source.PRIORITY));
        assertThat(scale.of(issue("Low", LocalDate.of(2026, 12, 27), farBreach)))
                .isEqualTo(new Urgency(5, Source.DUE_DATE));
        assertThat(scale.of(issue("Highest", null, NOW))).isEqualTo(new Urgency(5, Source.SLA));
    }

    private static TrackerUrgencyFields issue(String priority, LocalDate dueDate, Instant slaBreachAt) {
        return new TrackerUrgencyFields(null, priority, dueDate, slaBreachAt);
    }

    static class DefaultHours implements WorkingHours {
        @Override
        public WorkingHoursSettings current() {
            return WorkingHoursSettings.DEFAULT;
        }

        @Override
        public Instant plus(Instant from, Duration workingTime) {
            return WorkingTimeCalculator.plus(current(), from, workingTime);
        }

        @Override
        public Duration between(Instant from, Instant to) {
            return WorkingTimeCalculator.between(current(), from, to);
        }
    }
}
