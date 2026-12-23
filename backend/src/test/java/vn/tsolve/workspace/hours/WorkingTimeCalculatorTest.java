package vn.tsolve.workspace.hours;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.EnumSet;
import java.util.Set;
import java.util.stream.Stream;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import vn.tsolve.common.workspace.WorkingHoursSettings;

class WorkingTimeCalculatorTest {

    private static final ZoneId HCMC = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");
    private static final WorkingHoursSettings DEFAULT = WorkingHoursSettings.DEFAULT;
    private static final WorkingHoursSettings BERLIN_EARLY =
            new WorkingHoursSettings(LocalTime.of(1, 0), LocalTime.of(4, 0), EnumSet.allOf(DayOfWeek.class), BERLIN);
    private static final WorkingHoursSettings SATURDAY_SHORT =
            new WorkingHoursSettings(LocalTime.of(9, 0), LocalTime.of(9, 30), EnumSet.of(DayOfWeek.SATURDAY), HCMC);
    private static final WorkingHoursSettings SUB_HALF_HOUR = new WorkingHoursSettings(
            LocalTime.of(9, 0), LocalTime.of(9, 15), EnumSet.of(DayOfWeek.MONDAY, DayOfWeek.TUESDAY), HCMC);

    private static Instant hcmc(int year, int month, int day, int hour, int minute) {
        return ZonedDateTime.of(year, month, day, hour, minute, 0, 0, HCMC).toInstant();
    }

    private static Instant berlin(int year, int month, int day, int hour, int minute) {
        return ZonedDateTime.of(year, month, day, hour, minute, 0, 0, BERLIN).toInstant();
    }

    static Stream<Arguments> plusCases() {
        LocalDate firstSaturday = LocalDate.of(2026, 12, 12);
        return Stream.of(
                Arguments.of(DEFAULT, hcmc(2026, 12, 11, 10, 0), Duration.ZERO, hcmc(2026, 12, 11, 10, 0)),
                Arguments.of(DEFAULT, hcmc(2026, 12, 12, 10, 0), Duration.ZERO, hcmc(2026, 12, 12, 10, 0)),
                Arguments.of(DEFAULT, hcmc(2026, 12, 12, 10, 0), Duration.ofHours(1), hcmc(2026, 12, 14, 9, 0)),
                Arguments.of(DEFAULT, hcmc(2026, 12, 8, 18, 0), Duration.ofHours(1), hcmc(2026, 12, 9, 9, 0)),
                Arguments.of(DEFAULT, hcmc(2026, 12, 7, 16, 0), Duration.ofHours(1), hcmc(2026, 12, 7, 17, 0)),
                Arguments.of(DEFAULT, hcmc(2026, 12, 11, 16, 0), Duration.ofHours(8), hcmc(2026, 12, 14, 15, 0)),
                Arguments.of(DEFAULT, hcmc(2026, 12, 14, 15, 0), Duration.ofHours(16), hcmc(2026, 12, 16, 13, 0)),
                // 2026-03-29: Europe/Berlin springs 02:00 -> 03:00, so 01:00-04:00 is 2 h.
                Arguments.of(BERLIN_EARLY, berlin(2026, 3, 29, 1, 0), Duration.ofHours(2), berlin(2026, 3, 29, 4, 0)),
                Arguments.of(BERLIN_EARLY, berlin(2026, 3, 29, 1, 0), Duration.ofHours(3), berlin(2026, 3, 30, 2, 0)),
                // 2026-10-25: Europe/Berlin falls back 03:00 -> 02:00, so 01:00-04:00 is 4 h.
                Arguments.of(BERLIN_EARLY, berlin(2026, 10, 25, 1, 0), Duration.ofHours(4), berlin(2026, 10, 25, 4, 0)),
                Arguments.of(
                        SATURDAY_SHORT,
                        hcmc(2026, 12, 12, 9, 0),
                        Duration.ofHours(50),
                        ZonedDateTime.of(firstSaturday.plusWeeks(99), LocalTime.of(9, 30), HCMC)
                                .toInstant()),
                Arguments.of(
                        SATURDAY_SHORT,
                        hcmc(2026, 12, 12, 10, 0),
                        Duration.ofHours(50),
                        ZonedDateTime.of(firstSaturday.plusWeeks(100), LocalTime.of(9, 30), HCMC)
                                .toInstant()),
                Arguments.of(SUB_HALF_HOUR, hcmc(2026, 12, 7, 9, 0), Duration.ofMinutes(30), hcmc(2026, 12, 8, 9, 15)));
    }

    @ParameterizedTest
    @MethodSource("plusCases")
    void addsWorkingTime_AC_018_4_AC_018_7_AC_018_8_WH_E8_WH_E10_WH_E11(
            WorkingHoursSettings settings, Instant from, Duration workingTime, Instant expected) {
        assertThat(WorkingTimeCalculator.plus(settings, from, workingTime)).isEqualTo(expected);
    }

    static Stream<Arguments> betweenCases() {
        LocalDate firstSaturday = LocalDate.of(2026, 12, 12);
        return Stream.of(
                Arguments.of(DEFAULT, hcmc(2026, 12, 11, 16, 0), hcmc(2026, 12, 14, 15, 0), Duration.ofHours(8)),
                Arguments.of(DEFAULT, hcmc(2026, 12, 7, 9, 30), hcmc(2026, 12, 7, 11, 15), Duration.ofMinutes(105)),
                Arguments.of(DEFAULT, hcmc(2026, 12, 7, 8, 0), hcmc(2026, 12, 28, 8, 0), Duration.ofHours(135)),
                Arguments.of(DEFAULT, hcmc(2026, 12, 11, 10, 0), hcmc(2026, 12, 11, 10, 0), Duration.ZERO),
                Arguments.of(DEFAULT, hcmc(2026, 12, 11, 12, 0), hcmc(2026, 12, 11, 10, 0), Duration.ZERO),
                Arguments.of(DEFAULT, hcmc(2026, 12, 11, 17, 0), hcmc(2026, 12, 11, 18, 0), Duration.ZERO),
                Arguments.of(DEFAULT, hcmc(2026, 12, 11, 17, 0), hcmc(2026, 12, 14, 9, 0), Duration.ofHours(1)),
                Arguments.of(BERLIN_EARLY, berlin(2026, 3, 29, 0, 0), berlin(2026, 3, 29, 6, 0), Duration.ofHours(2)),
                Arguments.of(BERLIN_EARLY, berlin(2026, 10, 25, 0, 0), berlin(2026, 10, 25, 6, 0), Duration.ofHours(4)),
                Arguments.of(
                        SATURDAY_SHORT,
                        hcmc(2026, 12, 12, 9, 0),
                        ZonedDateTime.of(firstSaturday.plusWeeks(99), LocalTime.of(9, 30), HCMC)
                                .toInstant(),
                        Duration.ofHours(50)));
    }

    @ParameterizedTest
    @MethodSource("betweenCases")
    void countsWorkingTimeBetween_AC_018_6_AC_018_7_WH_E9_WH_E10(
            WorkingHoursSettings settings, Instant from, Instant to, Duration expected) {
        assertThat(WorkingTimeCalculator.between(settings, from, to)).isEqualTo(expected);
    }

    static Stream<ThrowingCallable> invalidCalls() {
        Instant from = hcmc(2026, 12, 11, 10, 0);
        Instant to = hcmc(2026, 12, 11, 11, 0);
        Duration oneHour = Duration.ofHours(1);
        Set<DayOfWeek> monday = EnumSet.of(DayOfWeek.MONDAY);
        var equalBounds = new WorkingHoursSettings(LocalTime.of(9, 0), LocalTime.of(9, 0), monday, HCMC);
        var reversedBounds = new WorkingHoursSettings(LocalTime.of(17, 0), LocalTime.of(8, 0), monday, HCMC);
        var emptyWeekdays = new WorkingHoursSettings(LocalTime.of(8, 0), LocalTime.of(17, 0), Set.of(), HCMC);
        return Stream.of(
                () -> WorkingTimeCalculator.plus(null, from, oneHour),
                () -> WorkingTimeCalculator.plus(DEFAULT, null, oneHour),
                () -> WorkingTimeCalculator.plus(DEFAULT, from, null),
                () -> WorkingTimeCalculator.plus(DEFAULT, from, Duration.ofMinutes(-1)),
                () -> WorkingTimeCalculator.plus(DEFAULT, from, Duration.ofSeconds(Long.MAX_VALUE)),
                () -> WorkingTimeCalculator.plus(equalBounds, from, oneHour),
                () -> WorkingTimeCalculator.plus(reversedBounds, from, oneHour),
                () -> WorkingTimeCalculator.plus(emptyWeekdays, from, oneHour),
                () -> WorkingTimeCalculator.between(null, from, to),
                () -> WorkingTimeCalculator.between(DEFAULT, null, to),
                () -> WorkingTimeCalculator.between(DEFAULT, from, null),
                () -> WorkingTimeCalculator.between(equalBounds, from, to),
                () -> WorkingTimeCalculator.between(reversedBounds, from, to),
                () -> WorkingTimeCalculator.between(emptyWeekdays, from, to));
    }

    @ParameterizedTest
    @MethodSource("invalidCalls")
    void rejectsInvalidArguments_AC_018_5(ThrowingCallable call) {
        assertThatThrownBy(call).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void halfHourWindowLostToADstGapStillTerminates_AC_018_7() {
        // Sunday-only, 02:30-03:00 in Berlin: the spring change Sunday's window falls in the DST gap and counts zero.
        WorkingHoursSettings settings =
                new WorkingHoursSettings(LocalTime.of(2, 30), LocalTime.of(3, 0), EnumSet.of(DayOfWeek.SUNDAY), BERLIN);
        Instant from = berlin(2026, 1, 5, 0, 0);
        Duration workingTime = Duration.ofHours(27);

        Instant result = WorkingTimeCalculator.plus(settings, from, workingTime);

        ZonedDateTime local = result.atZone(BERLIN);
        assertThat(local.getDayOfWeek()).isEqualTo(DayOfWeek.SUNDAY);
        assertThat(local.toLocalTime()).isEqualTo(LocalTime.of(3, 0));
        assertThat(WorkingTimeCalculator.between(settings, from, result)).isEqualTo(workingTime);
    }

    @Test
    void defaultSettingsMatchStory016Default() {
        assertThat(DEFAULT.start()).isEqualTo(LocalTime.of(8, 0));
        assertThat(DEFAULT.end()).isEqualTo(LocalTime.of(17, 0));
        assertThat(DEFAULT.weekdays())
                .containsExactly(
                        DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY);
        assertThat(DEFAULT.timeZone()).isEqualTo(HCMC);
    }

    @Test
    void settingsWeekdaysAreAnUnmodifiableCopy() {
        EnumSet<DayOfWeek> source = EnumSet.of(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY);
        var settings = new WorkingHoursSettings(LocalTime.of(8, 0), LocalTime.of(17, 0), source, HCMC);

        source.add(DayOfWeek.FRIDAY);

        assertThat(settings.weekdays()).containsExactly(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY);
        assertThatThrownBy(() -> settings.weekdays().add(DayOfWeek.TUESDAY))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> new WorkingHoursSettings(null, LocalTime.of(17, 0), source, HCMC))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new WorkingHoursSettings(LocalTime.of(8, 0), null, source, HCMC))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new WorkingHoursSettings(LocalTime.of(8, 0), LocalTime.of(17, 0), null, HCMC))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new WorkingHoursSettings(LocalTime.of(8, 0), LocalTime.of(17, 0), source, null))
                .isInstanceOf(NullPointerException.class);
    }
}
