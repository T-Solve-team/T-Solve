package vn.tsolve.ticket.service;

import java.util.Optional;
import java.util.UUID;
import vn.tsolve.ticket.dto.UpdateAssignedNotice;

/** Reads, after an update assignment has committed, what the notification sender needs (ticket-review AC-018.2). */
public interface UpdateAssignedNotices {

    /** The Ticket's notice, or empty when the Ticket no longer exists. */
    Optional<UpdateAssignedNotice> of(UUID ticketId);
}
