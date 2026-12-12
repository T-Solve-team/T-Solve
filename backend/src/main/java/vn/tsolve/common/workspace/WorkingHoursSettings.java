package vn.tsolve.common.workspace;

import java.time.DayOfWeek;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Objects;
import java.util.Set;

public record WorkingHoursSettings(LocalTime start, LocalTime end, Set<DayOfWeek> weekdays, ZoneId timeZone) {

    public static final WorkingHoursSettings DEFAULT = new WorkingHoursSettings(
            LocalTime.of(8, 0),
            LocalTime.of(17, 0),
            EnumSet.range(DayOfWeek.MONDAY, DayOfWeek.FRIDAY),
            ZoneId.of("Asia/Ho_Chi_Minh"));

    public WorkingHoursSettings {
        Objects.requireNonNull(start, "start");
        Objects.requireNonNull(end, "end");
        Objects.requireNonNull(weekdays, "weekdays");
        Objects.requireNonNull(timeZone, "timeZone");
        EnumSet<DayOfWeek> copy = weekdays.isEmpty() ? EnumSet.noneOf(DayOfWeek.class) : EnumSet.copyOf(weekdays);
        weekdays = Collections.unmodifiableSet(copy);
    }
}
