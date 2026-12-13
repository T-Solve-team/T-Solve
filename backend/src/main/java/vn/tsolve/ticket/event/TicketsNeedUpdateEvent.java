package vn.tsolve.ticket.event;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Tickets moved to Needs update (ticket.ticket_id values) at {@code movedAt}, e.g. to stop sending them in automatic
 * comments and warn readers (AC-012.8). Published inside the request's transaction, so listen with
 * {@code @TransactionalEventListener(phase = AFTER_COMMIT)}.
 */
public record TicketsNeedUpdateEvent(List<UUID> ticketIds, Instant movedAt) {

    public TicketsNeedUpdateEvent {
        ticketIds = List.copyOf(ticketIds);
        Objects.requireNonNull(movedAt, "movedAt is required");
    }
}
