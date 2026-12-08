package vn.tsolve.ticket.event;

import java.time.Instant;
import java.util.UUID;

/**
 * A Project Manager assigned the update of a Ticket in Needs update to {@code assigneeId} (ticket-review AC-018.2).
 * Published inside the request's transaction, so listen with
 * {@code @TransactionalEventListener(phase = AFTER_COMMIT)}.
 */
public record UpdateAssignedEvent(UUID ticketId, UUID assigneeId, Instant assignedAt) {}
