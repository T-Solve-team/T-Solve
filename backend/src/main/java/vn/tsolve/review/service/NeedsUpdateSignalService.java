package vn.tsolve.review.service;

import java.util.UUID;

/** Evaluates automatic Needs update signals (ratings and wrong marks) for one Ticket (STORY-017). */
public interface NeedsUpdateSignalService {

    /**
     * Checks whether {@code ticketId} crossed the rating or wrong-mark threshold since its last STILL_RIGHT decision
     * and moves it to Needs update if so.
     */
    void check(UUID ticketId);
}
