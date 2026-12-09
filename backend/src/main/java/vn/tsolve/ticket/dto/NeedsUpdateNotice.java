package vn.tsolve.ticket.dto;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

/**
 * What a sender needs to tell people that a Ticket moved to Needs update (notification N2, SOLUTION_NEEDS_UPDATE):
 * the Ticket's target fields, who to tell, and the reason of the move when one was stored.
 *
 * @param writerId the author's Account, or null when the Ticket has none
 * @param reason the reason of the NEEDS_UPDATE decision of this move, or null
 * @param movedAt when the Ticket moved; names this move and no other
 */
public record NeedsUpdateNotice(
        UUID ticketId,
        String key,
        String title,
        String projectKey,
        UUID writerId,
        Set<UUID> projectManagerIds,
        String reason,
        Instant movedAt) {}
