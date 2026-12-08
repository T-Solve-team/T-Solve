package vn.tsolve.search.feedback.event;

import java.util.UUID;

/** Carries the ticket's public ID. Consumers use {@code @TransactionalEventListener(phase = AFTER_COMMIT)}. */
public record TicketFeedbackChangedEvent(UUID ticketId) {}
