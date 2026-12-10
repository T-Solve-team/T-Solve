package vn.tsolve.review.service.impl;

import java.time.DayOfWeek;
import java.time.LocalDate;

final class WorkingDays {
    private WorkingDays() {}

    /** Stand-in Monday to Friday until the Workspace's WorkingHours is served (ticket-review D-R8). */
    static LocalDate plus(LocalDate from, int days) {
        LocalDate date = from;
        int left = days;
        while (left > 0) {
            date = date.plusDays(1);
            if (date.getDayOfWeek() != DayOfWeek.SATURDAY && date.getDayOfWeek() != DayOfWeek.SUNDAY) {
                left--;
            }
        }
        return date;
    }
}
