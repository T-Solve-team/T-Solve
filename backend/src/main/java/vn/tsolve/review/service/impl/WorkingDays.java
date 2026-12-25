package vn.tsolve.review.service.impl;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.Set;

final class WorkingDays {
    private WorkingDays() {}

    /** The date {@code days} working days after {@code from}, counting the Workspace's weekdays (D-R8). */
    static LocalDate plus(LocalDate from, int days, Set<DayOfWeek> weekdays) {
        LocalDate date = from;
        int left = days;
        while (left > 0) {
            date = date.plusDays(1);
            if (weekdays.contains(date.getDayOfWeek())) {
                left--;
            }
        }
        return date;
    }
}
