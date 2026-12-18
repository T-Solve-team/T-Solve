package vn.tsolve.ticket.service.impl;

import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.tsolve.ticket.dto.UpdateAssignedNotice;
import vn.tsolve.ticket.repository.TicketRepository;
import vn.tsolve.ticket.service.UpdateAssignedNotices;

@Service
public class UpdateAssignedNoticesImpl implements UpdateAssignedNotices {

    private final TicketRepository tickets;

    public UpdateAssignedNoticesImpl(TicketRepository tickets) {
        this.tickets = tickets;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<UpdateAssignedNotice> of(UUID ticketId) {
        return tickets.findById(ticketId)
                .map(ticket -> new UpdateAssignedNotice(
                        ticket.getId(),
                        ticket.getTicketId(),
                        ticket.getTitle(),
                        tickets.findProjectKey(ticket.getProjectId()).orElse(null)));
    }
}
