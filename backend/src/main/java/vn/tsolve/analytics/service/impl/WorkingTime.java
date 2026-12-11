package vn.tsolve.analytics.service.impl;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import vn.tsolve.analytics.service.port.WorkingHours.Schedule;

final class WorkingTime {
    private WorkingTime() {}

    static Duration between(Instant created, Instant resolved, Schedule schedule) {
        Duration total = Duration.ZERO;
        LocalDate last = resolved.atZone(schedule.zone()).toLocalDate();
        for (LocalDate day = created.atZone(schedule.zone()).toLocalDate(); !day.isAfter(last); day = day.plusDays(1)) {
            if (!schedule.workdays().contains(day.getDayOfWeek())) {
                continue;
            }
            Instant opens = day.atTime(schedule.opens()).atZone(schedule.zone()).toInstant();
            Instant closes =
                    day.atTime(schedule.closes()).atZone(schedule.zone()).toInstant();
            Instant start = created.isAfter(opens) ? created : opens;
            Instant end = resolved.isBefore(closes) ? resolved : closes;
            if (start.isBefore(end)) {
                total = total.plus(Duration.between(start, end));
            }
        }
        return total;
    }
}
