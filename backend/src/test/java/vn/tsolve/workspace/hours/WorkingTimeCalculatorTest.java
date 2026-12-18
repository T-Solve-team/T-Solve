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
import org.junit.jupiter.api.Test;
import vn.tsolve.common.workspace.WorkingHoursSettings;

class WorkingTimeCalculatorTest {

    private static final ZoneId HCMC = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");
    private static final WorkingHoursSettings DEFAULT = WorkingHoursSettings.DEFAULT;

    private static Instant hcmc(int year, int month, int day, int hour, int minute) {
        return ZonedDateTime.of(year, month, day, hour, minute, 0, 0, HCMC).toInstant();
    }

    private static Instant berlin(int year, int month, int day, int hour, int minute) {
        return ZonedDateTime.of(year, month, day, hour, minute, 0, 0, BERLIN).toInstant();
    }

    @Test
    void zeroTimeReturnsFrom_AC_018_4() {
        Instant duringWork = hcmc(2026, 12, 11, 10, 0);
        Instant onSaturday = hcmc(2026, 12, 12, 10, 0);

        assertThat(WorkingTimeCalculator.plus(DEFAULT, duringWork, Duration.ZERO))
                .isEqualTo(duringWork);
        assertThat(WorkingTimeCalculator.plus(DEFAULT, onSaturday, Duration.ZERO))
                .isEqualTo(onSaturday);
    }

    @Test
    void saturdayTenPlusOneHourIsMondayNine_AC_018_4_WH_E8() {
        Instant saturdayTen = hcmc(2026, 12, 12, 10, 0);

        Instant result = WorkingTimeCalculator.plus(DEFAULT, saturdayTen, Duration.ofHours(1));

        assertThat(result).isEqualTo(hcmc(2026, 12, 14, 9, 0));
    }

    @Test
    void eveningPlusOneHourIsNextMorning_AC_018_4_WH_E8() {
        Instant tuesdayEvening = hcmc(2026, 12, 8, 18, 0);

        Instant result = WorkingTimeCalculator.plus(DEFAULT, tuesdayEvening, Duration.ofHours(1));

        assertThat(result).isEqualTo(hcmc(2026, 12, 9, 9, 0));
    }

    @Test
    void endingAtWindowEndReturnsThatEnd_AC_018_4_WH_E11() {
        Instant mondaySixteen = hcmc(2026, 12, 7, 16, 0);

        Instant result = WorkingTimeCalculator.plus(DEFAULT, mondaySixteen, Duration.ofHours(1));

        assertThat(result).isEqualTo(hcmc(2026, 12, 7, 17, 0));
    }

    @Test
    void negativeAndNullArgumentsThrow_AC_018_5() {
        Instant from = hcmc(2026, 12, 11, 10, 0);
        Instant to = hcmc(2026, 12, 11, 11, 0);
        Duration oneHour = Duration.ofHours(1);
        Duration negative = Duration.ofMinutes(-1);

        assertThatThrownBy(() -> WorkingTimeCalculator.plus(null, from, oneHour))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> WorkingTimeCalculator.plus(DEFAULT, null, oneHour))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> WorkingTimeCalculator.plus(DEFAULT, from, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> WorkingTimeCalculator.plus(DEFAULT, from, negative))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> WorkingTimeCalculator.between(null, from, to))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> WorkingTimeCalculator.between(DEFAULT, null, to))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> WorkingTimeCalculator.between(DEFAULT, from, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void loopingSettingsThrow_AC_018_5() {
        Instant from = hcmc(2026, 12, 11, 10, 0);
        Instant to = hcmc(2026, 12, 11, 11, 0);
        Duration oneHour = Duration.ofHours(1);
        Set<DayOfWeek> monday = EnumSet.of(DayOfWeek.MONDAY);
        var equalBounds = new WorkingHoursSettings(LocalTime.of(9, 0), LocalTime.of(9, 0), monday, HCMC);
        var reversedBounds = new WorkingHoursSettings(LocalTime.of(17, 0), LocalTime.of(8, 0), monday, HCMC);
        var emptyWeekdays = new WorkingHoursSettings(LocalTime.of(8, 0), LocalTime.of(17, 0), Set.of(), HCMC);

        assertThatThrownBy(() -> WorkingTimeCalculator.plus(equalBounds, from, oneHour))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> WorkingTimeCalculator.plus(reversedBounds, from, oneHour))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> WorkingTimeCalculator.plus(emptyWeekdays, from, oneHour))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> WorkingTimeCalculator.between(equalBounds, from, to))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> WorkingTimeCalculator.between(reversedBounds, from, to))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> WorkingTimeCalculator.between(emptyWeekdays, from, to))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void betweenOverAWeekend_AC_018_6() {
        Instant fridaySixteen = hcmc(2026, 12, 11, 16, 0);
        Instant mondayFifteen = hcmc(2026, 12, 14, 15, 0);

        Duration elapsed = WorkingTimeCalculator.between(DEFAULT, fridaySixteen, mondayFifteen);

        assertThat(elapsed).isEqualTo(Duration.ofHours(8));
    }

    @Test
    void betweenInsideOneWindow_AC_018_6() {
        Instant from = hcmc(2026, 12, 7, 9, 30);
        Instant to = hcmc(2026, 12, 7, 11, 15);

        assertThat(WorkingTimeCalculator.between(DEFAULT, from, to)).isEqualTo(Duration.ofMinutes(105));
    }

    @Test
    void betweenAcrossSeveralWeeks_AC_018_6() {
        Instant mondayDec7 = hcmc(2026, 12, 7, 8, 0);
        Instant mondayDec28 = hcmc(2026, 12, 28, 8, 0);

        assertThat(WorkingTimeCalculator.between(DEFAULT, mondayDec7, mondayDec28))
                .isEqualTo(Duration.ofHours(135));
    }

    @Test
    void betweenWithToNotAfterFromIsZero_AC_018_6() {
        Instant ten = hcmc(2026, 12, 11, 10, 0);
        Instant twelve = hcmc(2026, 12, 11, 12, 0);

        assertThat(WorkingTimeCalculator.between(DEFAULT, ten, ten)).isEqualTo(Duration.ZERO);
        assertThat(WorkingTimeCalculator.between(DEFAULT, twelve, ten)).isEqualTo(Duration.ZERO);
    }

    @Test
    void fromAtEndCountsNothingThatDay_AC_018_6_WH_E9() {
        Instant fridayEnd = hcmc(2026, 12, 11, 17, 0);
        Instant fridayEighteen = hcmc(2026, 12, 11, 18, 0);
        Instant mondayNine = hcmc(2026, 12, 14, 9, 0);

        assertThat(WorkingTimeCalculator.between(DEFAULT, fridayEnd, fridayEighteen))
                .isEqualTo(Duration.ZERO);
        assertThat(WorkingTimeCalculator.between(DEFAULT, fridayEnd, mondayNine))
                .isEqualTo(Duration.ofHours(1));
    }

    @Test
    void berlinSpringChangeDayCountsTwoHours_AC_018_7_WH_E10() {
        // 2026-03-29 is the last Sunday of March: Europe/Berlin springs 02:00 -> 03:00, so 01:00-04:00 is 2 h.
        Set<DayOfWeek> everyDay = EnumSet.allOf(DayOfWeek.class);
        var berlinEarly = new WorkingHoursSettings(LocalTime.of(1, 0), LocalTime.of(4, 0), everyDay, BERLIN);
        Instant dayStart = berlin(2026, 3, 29, 0, 0);
        Instant dayEnd = berlin(2026, 3, 29, 6, 0);
        Instant windowStart = berlin(2026, 3, 29, 1, 0);
        Instant windowEnd = berlin(2026, 3, 29, 4, 0);

        assertThat(WorkingTimeCalculator.between(berlinEarly, dayStart, dayEnd)).isEqualTo(Duration.ofHours(2));
        assertThat(WorkingTimeCalculator.plus(berlinEarly, windowStart, Duration.ofHours(2)))
                .isEqualTo(windowEnd);
        assertThat(WorkingTimeCalculator.plus(berlinEarly, windowStart, Duration.ofHours(3)))
                .isEqualTo(berlin(2026, 3, 30, 2, 0));
    }

    @Test
    void berlinAutumnChangeDayCountsFourHours_AC_018_7_WH_E10() {
        // 2026-10-25 is the last Sunday of October: Europe/Berlin falls back 03:00 -> 02:00, so 01:00-04:00 is 4 h.
        Set<DayOfWeek> everyDay = EnumSet.allOf(DayOfWeek.class);
        var berlinEarly = new WorkingHoursSettings(LocalTime.of(1, 0), LocalTime.of(4, 0), everyDay, BERLIN);
        Instant dayStart = berlin(2026, 10, 25, 0, 0);
        Instant dayEnd = berlin(2026, 10, 25, 6, 0);
        Instant windowStart = berlin(2026, 10, 25, 1, 0);
        Instant windowEnd = berlin(2026, 10, 25, 4, 0);

        assertThat(WorkingTimeCalculator.between(berlinEarly, dayStart, dayEnd)).isEqualTo(Duration.ofHours(4));
        assertThat(WorkingTimeCalculator.plus(berlinEarly, windowStart, Duration.ofHours(4)))
                .isEqualTo(windowEnd);
    }

    @Test
    void defaultFriday16PlusEightIsMonday15_AC_018_8() {
        Instant friday16 = hcmc(2026, 12, 11, 16, 0);

        assertThat(WorkingTimeCalculator.plus(DEFAULT, friday16, Duration.ofHours(8)))
                .isEqualTo(hcmc(2026, 12, 14, 15, 0));
    }

    @Test
    void defaultMonday15PlusSixteenIsWednesday13_AC_018_8() {
        Instant monday15 = hcmc(2026, 12, 14, 15, 0);

        assertThat(WorkingTimeCalculator.plus(DEFAULT, monday15, Duration.ofHours(16)))
                .isEqualTo(hcmc(2026, 12, 16, 13, 0));
    }

    @Test
    void saturdayOnlyAndThirtyMinuteWindowTerminate_AC_018_4() {
        Set<DayOfWeek> saturdayOnly = EnumSet.of(DayOfWeek.SATURDAY);
        var saturdayShort = new WorkingHoursSettings(LocalTime.of(9, 0), LocalTime.of(9, 30), saturdayOnly, HCMC);
        LocalDate firstSaturday = LocalDate.of(2026, 12, 12);
        Instant startAtWindow =
                ZonedDateTime.of(firstSaturday, LocalTime.of(9, 0), HCMC).toInstant();
        Instant startAfterWindow =
                ZonedDateTime.of(firstSaturday, LocalTime.of(10, 0), HCMC).toInstant();
        Duration fiftyHours = Duration.ofHours(50);

        Instant result = WorkingTimeCalculator.plus(saturdayShort, startAtWindow, fiftyHours);
        Instant expected = ZonedDateTime.of(firstSaturday.plusWeeks(99), LocalTime.of(9, 30), HCMC)
                .toInstant();
        assertThat(result).isEqualTo(expected);
        assertThat(WorkingTimeCalculator.between(saturdayShort, startAtWindow, result))
                .isEqualTo(fiftyHours);

        Instant resultAfter = WorkingTimeCalculator.plus(saturdayShort, startAfterWindow, fiftyHours);
        Instant expectedAfter = ZonedDateTime.of(firstSaturday.plusWeeks(100), LocalTime.of(9, 30), HCMC)
                .toInstant();
        assertThat(resultAfter).isEqualTo(expectedAfter);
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
    void workingTimeBeyondTenYearsIsRefused_AC_018_5() {
        Instant from = hcmc(2026, 12, 11, 16, 0);

        assertThatThrownBy(() -> WorkingTimeCalculator.plus(DEFAULT, from, Duration.ofSeconds(Long.MAX_VALUE)))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
