package vn.tsolve.search.feedback.service;

import java.time.Instant;
import java.util.UUID;

public interface TicketFeedbackCounts {
    /** Counts Feedback updated after since, or all Feedback when since is null. */
    FeedbackCounts since(UUID ticketId, Instant since);

    record FeedbackCounts(long helpful, long notHelpful) {}
}
