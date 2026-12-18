package vn.tsolve.ticket.service;

import java.util.UUID;
import vn.tsolve.ticket.entity.Ticket;

/**
 * Whether an Account may open a Ticket (AC-008.1–AC-008.3): the one rule Ticket Detail, its version list, the
 * "report outdated or wrong" check and the Solution use ports share, so they cannot drift (U1). Search keeps its own
 * query-side copy ("Usable by the user").
 */
public interface TicketOpenAccess {

    /**
     * Published or Needs update: by the Ticket's Solution scope (D52) — DEPARTMENT: the Department of its Project, read
     * now (D54); COMPANY: any Ticket Resolver or Project Manager; PROJECT: a Resolver or Project Manager of its Project.
     * Any other status: its writer, a Project Manager of its Project, or the writer of its open new version (D49).
     * A Project or Department that is missing, deleted or not Active opens it to nobody.
     */
    boolean mayOpen(UUID accountId, Ticket ticket);
}
