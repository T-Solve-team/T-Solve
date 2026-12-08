package vn.tsolve.ticket.service.impl;

import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.tsolve.common.exception.BusinessRuleException;
import vn.tsolve.common.exception.InvalidFieldsException;
import vn.tsolve.common.exception.NotFoundException;
import vn.tsolve.common.exception.ProblemDetails;
import vn.tsolve.identity.service.ScopeAccessService;
import vn.tsolve.ticket.entity.Ticket;
import vn.tsolve.ticket.entity.TicketDecision;
import vn.tsolve.ticket.entity.TicketReport;
import vn.tsolve.ticket.entity.TicketStatus;
import vn.tsolve.ticket.repository.TicketDecisionRepository;
import vn.tsolve.ticket.repository.TicketReportRepository;
import vn.tsolve.ticket.repository.TicketRepository;
import vn.tsolve.ticket.service.TicketReportService;

@Service
public class TicketReportServiceImpl implements TicketReportService {

    private static final int MAX_REASON_LENGTH = 1000;
    private static final String SYSTEM_ACTOR = "T-Solve";

    private final TicketRepository tickets;
    private final TicketReportRepository reports;
    private final TicketDecisionRepository decisions;
    private final ScopeAccessService scopeAccess;
    private final TicketTransitions transitions;
    private final Clock clock;

    public TicketReportServiceImpl(
            TicketRepository tickets,
            TicketReportRepository reports,
            TicketDecisionRepository decisions,
            ScopeAccessService scopeAccess,
            TicketTransitions transitions,
            Clock clock) {
        this.tickets = tickets;
        this.reports = reports;
        this.decisions = decisions;
        this.scopeAccess = scopeAccess;
        this.transitions = transitions;
        this.clock = clock;
    }

    @Override
    @Transactional
    public void report(UUID accountId, boolean manager, UUID ticketId, String reason) {
        Objects.requireNonNull(accountId, "Verified Account is required");
        String trimmedReason = validatedReason(reason);

        List<Ticket> locked = tickets.lockForReview(List.of(ticketId));
        if (locked.isEmpty()) {
            throw new NotFoundException("MSG04", Map.of());
        }
        Ticket ticket = locked.getFirst();

        // Check Ticket Detail access before status so an unauthorised caller learns nothing about the Ticket's status.
        var placement = tickets.findPlacement(ticket.getProjectId())
                .filter(TicketRepository.Placement::getDepartmentActive)
                .orElseThrow(() -> new AccessDeniedException("Active ticket Department required"));
        boolean departmentVisible =
                ticket.getStatus() == TicketStatus.PUBLISHED || ticket.getStatus() == TicketStatus.NEEDS_UPDATE;
        boolean canRead = departmentVisible
                ? scopeAccess.canAccessDepartment(accountId, placement.getDepartmentId())
                : Objects.equals(ticket.getWriterId(), accountId)
                        || (manager && tickets.isProjectManager(placement.getProjectPublicId(), accountId));
        if (!canRead) {
            throw new AccessDeniedException("Ticket access required");
        }
        if (ticket.getStatus() != TicketStatus.PUBLISHED) {
            throw new BusinessRuleException("MSG06", Map.of());
        }

        Instant now = clock.instant();
        reports.save(new TicketReport(ticket.getId(), accountId, trimmedReason, now));
        transitions.move(List.of(ticket), TicketStatus.NEEDS_UPDATE, now);
        decisions.save(new TicketDecision(
                ticket.getId(), accountId, TicketDecision.Decision.NEEDS_UPDATE.name(), trimmedReason, now));
    }

    @Override
    @Transactional
    public List<UUID> moveToNeedsUpdate(Collection<UUID> ticketIds, UUID actorId, String actorName, String reason) {
        if (ticketIds == null || ticketIds.isEmpty()) {
            return List.of();
        }
        Set<UUID> uniqueIds = new HashSet<>(ticketIds);
        List<Ticket> batch = tickets.lockForReview(uniqueIds);
        if (batch.size() != uniqueIds.size()) {
            throw new NotFoundException("MSG04", Map.of());
        }
        if (batch.stream().anyMatch(ticket -> ticket.getStatus() != TicketStatus.PUBLISHED)) {
            throw new BusinessRuleException("MSG06", Map.of());
        }
        Instant now = clock.instant();
        List<UUID> movedIds = transitions.move(batch, TicketStatus.NEEDS_UPDATE, now);
        String systemReviewer = actorName != null && !actorName.isBlank() ? actorName : SYSTEM_ACTOR;
        decisions.saveAll(batch.stream()
                .map(ticket -> actorId != null
                        ? new TicketDecision(
                                ticket.getId(),
                                actorId,
                                TicketDecision.Decision.NEEDS_UPDATE.name(),
                                reason,
                                now)
                        : TicketDecision.bySystem(
                                ticket.getId(),
                                systemReviewer,
                                TicketDecision.Decision.NEEDS_UPDATE,
                                reason,
                                now))
                .toList());
        return movedIds;
    }

    @Override
    @Transactional
    public List<UUID> confirmStillRight(Collection<UUID> ticketIds, UUID reviewerId, String reason) {
        Objects.requireNonNull(reviewerId, "Verified reviewer is required");
        if (ticketIds == null || ticketIds.isEmpty()) {
            return List.of();
        }
        Set<UUID> uniqueIds = new HashSet<>(ticketIds);
        List<Ticket> batch = tickets.lockForReview(uniqueIds);
        if (batch.size() != uniqueIds.size()) {
            throw new NotFoundException("MSG04", Map.of());
        }
        if (batch.stream().anyMatch(ticket -> ticket.getStatus() != TicketStatus.NEEDS_UPDATE)) {
            throw new BusinessRuleException("MSG06", Map.of());
        }
        Instant now = clock.instant();
        List<UUID> movedIds = transitions.move(batch, TicketStatus.PUBLISHED, now);
        decisions.saveAll(batch.stream()
                .map(ticket -> new TicketDecision(
                        ticket.getId(), reviewerId, TicketDecision.Decision.STILL_RIGHT.name(), reason, now))
                .toList());
        return movedIds;
    }

    private static String validatedReason(String reason) {
        if (reason == null || reason.isBlank()) {
            throw new InvalidFieldsException(
                    List.of(new ProblemDetails.FieldError("reason", "MSG01", Map.of("field_name", "reason"))));
        }
        if (reason.length() > MAX_REASON_LENGTH) {
            throw new InvalidFieldsException(List.of(new ProblemDetails.FieldError(
                    "reason", "MSG02", Map.of("field_name", "reason", "max_length", MAX_REASON_LENGTH))));
        }
        return reason.strip();
    }
}
