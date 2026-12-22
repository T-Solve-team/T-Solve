package vn.tsolve.triage.service.impl;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.tsolve.ticket.repository.TicketRepository;
import vn.tsolve.ticket.service.TicketOpenAccess;
import vn.tsolve.triage.dto.OpenableTicket;
import vn.tsolve.triage.service.SourceTicketAccess;

@Service
public class SourceTicketAccessImpl implements SourceTicketAccess {

    private final TicketRepository tickets;
    private final TicketOpenAccess openAccess;

    public SourceTicketAccessImpl(TicketRepository tickets, TicketOpenAccess openAccess) {
        this.tickets = tickets;
        this.openAccess = openAccess;
    }

    @Override
    @Transactional(readOnly = true)
    public List<OpenableTicket> openable(UUID accountId, Collection<UUID> ticketIds) {
        // Suggestions store public IDs, which can differ from the Ticket primary keys.
        return ticketIds.stream()
                .distinct()
                .map(id -> tickets.findForReviewDetail(id)
                        .filter(ticket -> openAccess.mayOpen(accountId, ticket))
                        .map(ticket -> new OpenableTicket(id, ticket.getTitle())))
                .flatMap(Optional::stream)
                .toList();
    }
}
