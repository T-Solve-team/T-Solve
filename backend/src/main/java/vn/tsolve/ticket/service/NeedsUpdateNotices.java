package vn.tsolve.ticket.service;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import vn.tsolve.ticket.dto.NeedsUpdateNotice;

/** Reads, after a move to Needs update has committed, what the notification sender needs (STORY-012). */
public interface NeedsUpdateNotices {

    /**
     * One notice per Ticket that is still in Needs update, using {@code movedAt} as the move time; others and unknown
     * ids are skipped.
     */
    List<NeedsUpdateNotice> of(Collection<UUID> ticketIds, Instant movedAt);
}
