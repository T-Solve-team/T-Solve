package vn.tsolve.review.service;

import java.time.LocalDate;
import java.util.List;
import vn.tsolve.review.dto.DeadlineNearTicket;

public interface ReviewDeadlineService {
    /**
     * Tickets in Pending review due after {@code today} and up to the configured number of working days ahead. A
     * range, not one date, so a due date on a weekend or after a missed run is still found.
     */
    List<DeadlineNearTicket> deadlineNear(LocalDate today);
}
