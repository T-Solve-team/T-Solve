package vn.tsolve.review.event;

import java.util.UUID;

/** Published inside the transaction that marks a suggestion of a Ticket wrong (STORY-017, D-R4). */
public record SuggestionMarkedWrongEvent(UUID ticketId) {}
