package vn.tsolve.search.feedback.service.impl;

import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.tsolve.search.feedback.repository.TicketFeedbackRepository;
import vn.tsolve.search.feedback.service.TicketFeedbackCounts;

@Service
public class TicketFeedbackCountsImpl implements TicketFeedbackCounts {
    private final TicketFeedbackRepository feedback;

    public TicketFeedbackCountsImpl(TicketFeedbackRepository feedback) {
        this.feedback = feedback;
    }

    @Override
    @Transactional(readOnly = true)
    public FeedbackCounts since(UUID ticketId, Instant since) {
        if (ticketId == null) {
            throw new IllegalArgumentException("ticketId must not be null");
        }
        Object[] counts = feedback.countByTicketPublicIdSince(ticketId, since).getFirst();
        return new FeedbackCounts(((Number) counts[0]).longValue(), ((Number) counts[1]).longValue());
    }
}
