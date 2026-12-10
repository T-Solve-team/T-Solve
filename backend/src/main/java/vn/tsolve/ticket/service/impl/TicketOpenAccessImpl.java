package vn.tsolve.ticket.service.impl;

import java.util.Objects;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.tsolve.identity.service.ProjectRoles;
import vn.tsolve.identity.service.ScopeAccessService;
import vn.tsolve.ticket.entity.Ticket;
import vn.tsolve.ticket.entity.TicketStatus;
import vn.tsolve.ticket.repository.TicketRepository;
import vn.tsolve.ticket.service.TicketOpenAccess;

@Service
public class TicketOpenAccessImpl implements TicketOpenAccess {

    private final TicketRepository tickets;
    private final ScopeAccessService scopeAccess;
    private final ProjectRoles projectRoles;

    public TicketOpenAccessImpl(TicketRepository tickets, ScopeAccessService scopeAccess, ProjectRoles projectRoles) {
        this.tickets = tickets;
        this.scopeAccess = scopeAccess;
        this.projectRoles = projectRoles;
    }

    @Override
    @Transactional(readOnly = true)
    public boolean mayOpen(UUID accountId, Ticket ticket) {
        if (accountId == null || ticket == null) {
            return false;
        }
        // D54: the Department is the Project's current one, read at every call (AC-008.3 when there is none)
        var placement = tickets.findPlacement(ticket.getProjectId())
                .filter(TicketRepository.Placement::getDepartmentActive)
                .orElse(null);
        if (placement == null) {
            return false;
        }
        UUID projectId = placement.getProjectPublicId();
        if (ticket.getStatus() == TicketStatus.PUBLISHED || ticket.getStatus() == TicketStatus.NEEDS_UPDATE) {
            return switch (ticket.getSolutionScope()) {
                case DEPARTMENT -> scopeAccess.canAccessDepartment(accountId, placement.getDepartmentId());
                // an ACTIVE Ticket Resolver or Project Manager
                case COMPANY -> tickets.isEligibleUpdateAssigneeAccount(accountId);
                case PROJECT ->
                    projectRoles.isResolver(accountId, projectId)
                            || projectRoles.isProjectManager(accountId, projectId);
            };
        }
        return Objects.equals(ticket.getWriterId(), accountId)
                || tickets.isProjectManager(projectId, accountId)
                || tickets.isOpenVersionWriter(ticket.getId(), accountId);
    }
}
