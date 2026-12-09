package vn.tsolve.review.service;

import vn.tsolve.review.dto.DeadlineNearTicket;

/** Port to the notification module, implemented in {@code vn.tsolve.integration} (REVIEW_DEADLINE_NEAR, N4). */
public interface ReviewDeadlineNotifier {
    /** Tells the Project Managers; may throw, the caller logs and goes on (AC-020.5). */
    void deadlineNear(DeadlineNearTicket ticket);
}
