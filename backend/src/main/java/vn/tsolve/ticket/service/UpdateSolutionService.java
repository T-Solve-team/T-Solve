package vn.tsolve.ticket.service;

import java.util.Collection;
import java.util.UUID;
import vn.tsolve.ticket.dto.TicketDraftRequest;
import vn.tsolve.ticket.dto.TicketVersionCreated;

/** Update Solution: a new version of a Needs update Ticket, from Draft to review (STORY-013). */
public interface UpdateSolutionService {

    /** Creates the Draft of the next version and unpublishes the old Ticket (AC-013.3, AC-013.4). */
    TicketVersionCreated start(UUID accountId, String accountName, boolean manager, UUID ticketId);

    /** Stores the Draft's fields without checking required sections (AC-013.5). */
    void save(UUID accountId, UUID draftId, TicketDraftRequest request);

    /** Checks the Draft as a Solution and moves it to Pending review (AC-013.6). */
    void submit(UUID accountId, UUID draftId);

    /** Deletes the Draft and returns the old Ticket to Needs update (AC-013.7). */
    void abandon(UUID accountId, boolean manager, UUID draftId);

    /**
     * For ticket-review, inside its Reject transaction: each rejected version's replaced Ticket goes from Unpublished
     * to Needs update (AC-013.8).
     */
    void onVersionRejected(Collection<UUID> rejectedTicketIds);
}
