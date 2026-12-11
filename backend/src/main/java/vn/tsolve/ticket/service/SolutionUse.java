package vn.tsolve.ticket.service;

import java.time.Instant;
import java.util.UUID;

/** A recorded use, exposed with the Ticket's public UUID. */
public record SolutionUse(UUID ticketId, UUID accountId, Instant usedAt) {}
