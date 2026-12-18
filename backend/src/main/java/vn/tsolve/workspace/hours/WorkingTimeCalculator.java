package vn.tsolve.workspace.hours;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import vn.tsolve.common.workspace.WorkingHoursSettings;

/** Pure working-time arithmetic walking local dates in the Workspace time zone (WH5, WH6, AC-018.4 to AC-018.8). */
public final class WorkingTimeCalculator {

    private static final Duration MIN_WINDOW = Duration.ofMinutes(30);
    private static final Duration MAX_DST_SHORTENING = Duration.ofHours(1);
    /** Far above any countdown (X and Y are hours); keeps the day walk and its bound finite. */
    private static final Duration MAX_WORKING_TIME = Duration.ofDays(3660);

    private WorkingTimeCalculator() {}

    public static Instant plus(WorkingHoursSettings settings, Instant from, Duration workingTime) {
        validateSettings(settings);
        if (from == null) {
            throw new IllegalArgumentException("from must not be null");
        }
        if (workingTime == null) {
            throw new IllegalArgumentException("workingTime must not be null");
        }
        if (workingTime.isNegative()) {
            throw new IllegalArgumentException("workingTime must not be negative");
        }
        if (workingTime.compareTo(MAX_WORKING_TIME) > 0) {
            throw new IllegalArgumentException("workingTime must not exceed " + MAX_WORKING_TIME.toDays() + " days");
        }
        if (workingTime.isZero()) {
            return from;
        }

        ZoneId zone = settings.timeZone();
        LocalDate date = from.atZone(zone).toLocalDate();
        Duration remaining = workingTime;
        long maxDays = maxDaysForPlus(settings, workingTime);

        for (long day = 0; day <= maxDays; day++, date = date.plusDays(1)) {
            if (!settings.weekdays().contains(date.getDayOfWeek())) {
                continue;
            }
            Instant windowStart = ZonedDateTime.of(date, settings.start(), zone).toInstant();
            Instant windowEnd = ZonedDateTime.of(date, settings.end(), zone).toInstant();
            if (!windowEnd.isAfter(windowStart)) {
                continue;
            }
            Instant effectiveStart = from.isAfter(windowStart) ? from : windowStart;
            if (!effectiveStart.isBefore(windowEnd)) {
                continue;
            }
            Duration available = Duration.between(effectiveStart, windowEnd);
            if (remaining.compareTo(available) <= 0) {
                return effectiveStart.plus(remaining);
            }
            remaining = remaining.minus(available);
        }
        throw new IllegalStateException("Working time calculation exceeded the day bound of " + maxDays + " days");
    }

    public static Duration between(WorkingHoursSettings settings, Instant from, Instant to) {
        validateSettings(settings);
        if (from == null) {
            throw new IllegalArgumentException("from must not be null");
        }
        if (to == null) {
            throw new IllegalArgumentException("to must not be null");
        }
        if (!to.isAfter(from)) {
            return Duration.ZERO;
        }

        ZoneId zone = settings.timeZone();
        LocalDate startDate = from.atZone(zone).toLocalDate();
        LocalDate endDate = to.atZone(zone).toLocalDate();
        long maxDays = Math.max(0L, ChronoUnit.DAYS.between(startDate, endDate)) + 1L;

        Duration total = Duration.ZERO;
        LocalDate date = startDate;
        for (long day = 0; day < maxDays; day++, date = date.plusDays(1)) {
            if (settings.weekdays().contains(date.getDayOfWeek())) {
                Instant windowStart =
                        ZonedDateTime.of(date, settings.start(), zone).toInstant();
                Instant windowEnd = ZonedDateTime.of(date, settings.end(), zone).toInstant();
                Instant overlapStart = from.isAfter(windowStart) ? from : windowStart;
                Instant overlapEnd = to.isBefore(windowEnd) ? to : windowEnd;
                if (overlapEnd.isAfter(overlapStart)) {
                    total = total.plus(Duration.between(overlapStart, overlapEnd));
                }
            }
            if (!date.isBefore(endDate)) {
                return total;
            }
        }
        throw new IllegalStateException("Working time calculation exceeded the day bound of " + maxDays + " days");
    }

    private static void validateSettings(WorkingHoursSettings settings) {
        if (settings == null) {
            throw new IllegalArgumentException("settings must not be null");
        }
        if (!settings.start().isBefore(settings.end())) {
            throw new IllegalArgumentException("Working hours start must be before end");
        }
        if (settings.weekdays().isEmpty()) {
            throw new IllegalArgumentException("Working hours must have at least one weekday");
        }
    }

    private static long maxDaysForPlus(WorkingHoursSettings settings, Duration workingTime) {
        Duration nominalWindow = Duration.between(settings.start(), settings.end());
        // Guard against a 1-hour DST spring-forward shortening while keeping a 30-minute floor (WH6).
        Duration shortestWindow = nominalWindow.minus(MAX_DST_SHORTENING);
        if (shortestWindow.compareTo(MIN_WINDOW) < 0) {
            shortestWindow = nominalWindow.compareTo(MIN_WINDOW) < 0 ? nominalWindow : MIN_WINDOW;
        }
        long windows = workingTime.dividedBy(shortestWindow);
        if (!shortestWindow.multipliedBy(windows).equals(workingTime)) {
            windows++;
        }
        long days = Math.addExact(Math.multiplyExact(7L, windows), 7L);
        // A DST gap can empty one window a year; each lost window costs at most a week (WH6).
        return Math.addExact(days, Math.multiplyExact(7L, days / 365 + 1));
    }
}
