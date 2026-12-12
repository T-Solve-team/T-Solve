package vn.tsolve.analytics.service.port;

import java.time.DayOfWeek;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Set;

@FunctionalInterface
public interface WorkingHours {
    Schedule current();

    record Schedule(ZoneId zone, Set<DayOfWeek> workdays, LocalTime opens, LocalTime closes) {}
}
