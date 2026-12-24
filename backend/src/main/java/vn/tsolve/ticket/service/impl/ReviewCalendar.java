package vn.tsolve.ticket.service.impl;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;
import vn.tsolve.common.workspace.WorkingHours;

/** The bound Workspace's days for a review due date: its time zone and its working weekdays (ticket-review D-R8). */
@Component
public class ReviewCalendar {
    private final WorkingHours hours;

    public ReviewCalendar(WorkingHours hours) {
        this.hours = hours;
    }

    public LocalDate dateOf(Instant instant) {
        return LocalDate.ofInstant(instant, hours.current().timeZone());
    }

    /** ISO weekday numbers such as {@code 1,2,3,4,5}, as {@code TicketRepository.REVIEW_DUE_DATE} reads them. */
    public String weekdays() {
        return hours.current().weekdays().stream()
                .map(DayOfWeek::getValue)
                .sorted()
                .map(String::valueOf)
                .collect(Collectors.joining(","));
    }
}
