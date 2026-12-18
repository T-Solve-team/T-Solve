package vn.tsolve.ticket.service.impl;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.tsolve.ticket.dto.NeedsUpdateNotice;
import vn.tsolve.ticket.entity.Ticket;
import vn.tsolve.ticket.entity.TicketStatus;
import vn.tsolve.ticket.repository.TicketDecisionRepository;
import vn.tsolve.ticket.repository.TicketDecisionRepository.NeedsUpdateReasonRow;
import vn.tsolve.ticket.repository.TicketRepository;
import vn.tsolve.ticket.repository.TicketRepository.ProjectKeyRow;
import vn.tsolve.ticket.repository.TicketRepository.ProjectManagerRow;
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
        List<Ticket> needsUpdate = tickets.findAllById(ticketIds).stream()
                .filter(ticket -> ticket.getStatus() == TicketStatus.NEEDS_UPDATE)
                .toList();
        if (needsUpdate.isEmpty()) {
            return List.of();
        }

        Set<UUID> projectIds = new LinkedHashSet<>();
        List<UUID> needsUpdateIds = new ArrayList<>(needsUpdate.size());
        for (Ticket ticket : needsUpdate) {
            if (ticket.getProjectId() != null) {
                projectIds.add(ticket.getProjectId());
            }
            needsUpdateIds.add(ticket.getId());
        }

        Map<UUID, Set<UUID>> managersByProject =
                projectIds.isEmpty() ? Collections.emptyMap() : loadManagers(projectIds);
        Map<UUID, String> projectKeys = projectIds.isEmpty() ? Collections.emptyMap() : loadProjectKeys(projectIds);
        Map<UUID, String> reasonsByTicket = loadReasons(needsUpdateIds);

        return needsUpdate.stream()
                .map(ticket -> new NeedsUpdateNotice(
                        ticket.getId(),
                        ticket.getTicketId(),
                        ticket.getTitle(),
                        projectKeys.get(ticket.getProjectId()),
                        ticket.getWriterId(),
                        Set.copyOf(managersByProject.getOrDefault(ticket.getProjectId(), Set.of())),
                        reasonsByTicket.get(ticket.getId()),
                        movedAt))
                .toList();
    }

    private Map<UUID, Set<UUID>> loadManagers(Set<UUID> projectIds) {
        Map<UUID, Set<UUID>> byProject = new HashMap<>();
        for (ProjectManagerRow row : tickets.findProjectManagerIdsByProjectIds(projectIds)) {
            if (row.getUserId() != null) {
                byProject
                        .computeIfAbsent(row.getProjectId(), ignored -> new HashSet<>())
                        .add(row.getUserId());
            }
        }
        return byProject;
    }

    private Map<UUID, String> loadProjectKeys(Set<UUID> projectIds) {
        Map<UUID, String> byProject = new HashMap<>();
        for (ProjectKeyRow row : tickets.findProjectKeys(projectIds)) {
            if (row.getProjectKey() != null) {
                byProject.putIfAbsent(row.getProjectId(), row.getProjectKey());
            }
        }
        return byProject;
    }

    private Map<UUID, String> loadReasons(List<UUID> ticketIds) {
        Map<UUID, String> byTicket = new HashMap<>();
        for (NeedsUpdateReasonRow row : decisions.findNewestNeedsUpdateReasons(ticketIds)) {
            if (row.getFeedback() != null) {
                byTicket.putIfAbsent(row.getTicketId(), row.getFeedback());
            }
        }
        return byTicket;
    }
}
