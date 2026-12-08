package vn.tsolve.ticket.service;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import vn.tsolve.ticket.dto.NeedsUpdateNotice;

/** Reads, after a move to Needs update has committed, what the notification sender needs (STORY-012). */
public interface NeedsUpdateNotices {

    /** One notice per Ticket that is still in Needs update; others and unknown ids are skipped. */
    List<NeedsUpdateNotice> of(Collection<UUID> ticketIds);
}
