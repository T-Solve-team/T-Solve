package vn.tsolve.ticket.service.impl;

import java.time.Instant;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.tsolve.ticket.dto.NeedsUpdateNotice;
import vn.tsolve.ticket.entity.TicketStatus;
import vn.tsolve.ticket.repository.TicketDecisionRepository;
import vn.tsolve.ticket.repository.TicketRepository;
import vn.tsolve.ticket.service.NeedsUpdateNotices;

@Service
public class NeedsUpdateNoticesImpl implements NeedsUpdateNotices {

    private final TicketRepository tickets;
    private final TicketDecisionRepository decisions;

    public NeedsUpdateNoticesImpl(TicketRepository tickets, TicketDecisionRepository decisions) {
        this.tickets = tickets;
        this.decisions = decisions;
    }

    @Override
    @Transactional(readOnly = true)
    public List<NeedsUpdateNotice> of(Collection<UUID> ticketIds, Instant movedAt) {
        return tickets.findAllById(ticketIds).stream()
                .filter(ticket -> ticket.getStatus() == TicketStatus.NEEDS_UPDATE)
                .map(ticket -> {
                    Set<UUID> managers = new HashSet<>(tickets.findProjectManagerIds(ticket.getProjectId()));
                    String reason = decisions
                            .findNewestNeedsUpdateReason(ticket.getId())
                            .orElse(null);
                    return new NeedsUpdateNotice(
                            ticket.getId(),
                            ticket.getTicketId(),
                            ticket.getTitle(),
                            tickets.findProjectKey(ticket.getProjectId()).orElse(null),
                            ticket.getWriterId(),
                            managers,
                            reason,
                            movedAt);
                })
                .toList();
    }
}
