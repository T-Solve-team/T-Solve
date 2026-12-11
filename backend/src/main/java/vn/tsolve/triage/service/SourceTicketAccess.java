package vn.tsolve.triage.service;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import vn.tsolve.triage.dto.OpenableTicket;

public interface SourceTicketAccess {

    /** Returns the titles of the requested Tickets that this account may open. */
    List<OpenableTicket> openable(UUID userId, Collection<UUID> ticketIds);
}
