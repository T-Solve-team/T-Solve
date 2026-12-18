package vn.tsolve.review.event;

import java.util.UUID;

/** Published inside the transaction that records or changes a Ticket rating (STORY-017, D-R4). */
public record TicketRatingChangedEvent(UUID ticketId) {}
