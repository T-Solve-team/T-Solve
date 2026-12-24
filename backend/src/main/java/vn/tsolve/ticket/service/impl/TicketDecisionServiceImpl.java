package vn.tsolve.ticket.service.impl;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import vn.tsolve.common.audit.AuditAction;
import vn.tsolve.common.audit.AuditService;
import vn.tsolve.common.exception.BusinessRuleException;
import vn.tsolve.common.exception.NotFoundException;
import vn.tsolve.ticket.entity.SolutionScope;
import vn.tsolve.ticket.entity.Ticket;
import vn.tsolve.ticket.entity.TicketDecision;
import vn.tsolve.ticket.entity.TicketSource;
import vn.tsolve.ticket.entity.TicketStatus;
import vn.tsolve.ticket.event.UpdateAssignedEvent;
import vn.tsolve.ticket.exception.InvalidUpdateAssigneeException;
import vn.tsolve.ticket.exception.ProjectAccessDeniedException;
import vn.tsolve.ticket.exception.ReviewSourceNotEligibleException;
import vn.tsolve.ticket.repository.TicketDecisionRepository;
import vn.tsolve.ticket.repository.TicketRepository;
import vn.tsolve.ticket.service.TicketDecisionService;
import vn.tsolve.ticket.service.TicketOpenAccess;
import vn.tsolve.ticket.service.UpdateSolutionService;

@Service
public class TicketDecisionServiceImpl implements TicketDecisionService {

    private static final int MAX_TICKETS = 500;
    private static final int MAX_FEEDBACK_LENGTH = 1000;

    private final TicketRepository tickets;
    private final TicketDecisionRepository decisions;
    private final Clock clock;
    private final ReviewCalendar calendar;
    private final SolutionNotifier notifier;
    private final AuditService audit;
    private final TicketTransitions transitions;
    private final UpdateSolutionService updateSolutions;
    // Optional: slice contexts (TicketDecisionIT, AuditRecordingIT) have no TicketOpenAccess bean
    private final Optional<TicketOpenAccess> openAccess;
    private final ApplicationEventPublisher events;

    public TicketDecisionServiceImpl(
            TicketRepository tickets,
            TicketDecisionRepository decisions,
            Clock clock,
            ReviewCalendar calendar,
            SolutionNotifier notifier,
            AuditService audit,
            TicketTransitions transitions,
            UpdateSolutionService updateSolutions) {
        this(
                tickets,
                decisions,
                clock,
                calendar,
                notifier,
                audit,
                transitions,
                updateSolutions,
                Optional.empty(),
                event -> {});
    }

    @Autowired
    public TicketDecisionServiceImpl(
            TicketRepository tickets,
            TicketDecisionRepository decisions,
            Clock clock,
            ReviewCalendar calendar,
            SolutionNotifier notifier,
            AuditService audit,
            TicketTransitions transitions,
            UpdateSolutionService updateSolutions,
            Optional<TicketOpenAccess> openAccess,
            ApplicationEventPublisher events) {
        this.events = events;
        this.tickets = tickets;
        this.decisions = decisions;
        this.clock = clock;
        this.calendar = calendar;
        this.notifier = notifier;
        this.audit = audit;
        this.transitions = transitions;
        this.updateSolutions = updateSolutions;
        this.openAccess = openAccess;
    }

    /**
     * Overridden here, not left to the interface default: a default method called through the Spring proxy runs on the
     * target, so the self-call to the six-argument method would skip its transaction.
     */
    @Override
    @Transactional
    public int decide(
            UUID reviewerId, Set<UUID> managedProjectIds, List<UUID> ticketIds, Action action, String feedback) {
        return decide(reviewerId, managedProjectIds, ticketIds, action, feedback, false);
    }

    @Override
    @Transactional
    public int decide(
            UUID reviewerId,
            Set<UUID> managedProjectIds,
            List<UUID> ticketIds,
            Action action,
            String feedback,
            boolean wholeCompany) {
        Objects.requireNonNull(reviewerId, "Verified reviewer is required");
        Objects.requireNonNull(action, "Decision action is required");
        Set<UUID> ids = validatedIds(ticketIds);
        String text = validatedFeedback(action, feedback);
        if (managedProjectIds.isEmpty()) {
            throw new ProjectAccessDeniedException();
        }

        List<Ticket> batch = tickets.lockForReview(ids);
        validateBatch(batch, ids.size(), managedProjectIds, action);

        TicketStatus outcome =
                switch (action) {
                    case APPROVED -> TicketStatus.PUBLISHED;
                    case REJECTED -> TicketStatus.REJECTED;
                    case CHANGES_REQUESTED -> TicketStatus.CHANGES_REQUESTED;
                };
        Instant now = clock.instant();
        List<TicketDecision> history = new ArrayList<>(batch.size());
        transitions.move(batch, outcome, now);
        if (action == Action.APPROVED && wholeCompany) {
            for (Ticket ticket : batch) {
                if (ticket.getSolutionScope() == SolutionScope.DEPARTMENT) {
                    ticket.widenScope();
                }
            }
        }
        if (action == Action.REJECTED) {
            List<UUID> rejectedUpdateIds = batch.stream()
                    .filter(ticket -> ticket.getSource() == TicketSource.UPDATE)
                    .map(Ticket::getId)
                    .toList();
            if (!rejectedUpdateIds.isEmpty()) {
                updateSolutions.onVersionRejected(rejectedUpdateIds);
            }
        }
        for (Ticket ticket : batch) {
            ticket.recordReviewFeedback(outcome, text);
            history.add(new TicketDecision(ticket.getId(), reviewerId, action.name(), text, now));
        }
        List<TicketDecision> saved = decisions.saveAll(history);
        AuditAction auditAction =
                switch (action) {
                    case APPROVED -> AuditAction.APPROVE;
                    case REJECTED -> AuditAction.REJECT;
                    case CHANGES_REQUESTED -> AuditAction.REQUEST_CHANGES;
                };
        for (Ticket ticket : batch) {
            audit.record(auditAction, "TICKET", ticket.getId());
        }
        // notify writes after this transaction commits (N3), so a rollback tells nobody.
        notifier.decided(batch, saved, action);
        return batch.size();
    }

    @Override
    @Transactional
    public int sendBack(UUID reviewerId, Set<UUID> managedProjectIds, List<UUID> ticketIds) {
        Objects.requireNonNull(reviewerId, "Verified reviewer is required");
        Set<UUID> ids = validatedIds(ticketIds);
        List<Ticket> batch = tickets.lockForReview(ids);
        validateScope(batch, ids.size(), managedProjectIds);
        if (batch.stream()
                .anyMatch(ticket -> ticket.getStatus() != TicketStatus.EXPIRED
                        || !ticket.getSource().isReviewed())) {
            throw new BusinessRuleException("MSG06", Map.of());
        }
        Instant now = clock.instant();
        LocalDate today = calendar.dateOf(now);
        List<UUID> storedIds = batch.stream().map(Ticket::getId).toList();
        int count = tickets.sendBack(storedIds, today, calendar.weekdays(), now);
        if (count != batch.size()) {
            throw new BusinessRuleException("MSG06", Map.of());
        }
        decisions.saveAll(storedIds.stream()
                .map(id -> new TicketDecision(id, reviewerId, "SEND_BACK", null, now))
                .toList());
        for (Ticket ticket : batch) {
            notifier.waitingReview(ticket.getProjectId(), ticket.getId(), ticket.getTicketId(), ticket.getTitle());
        }
        return count;
    }

    @Override
    @Transactional
    public int unpublish(UUID reviewerId, Set<UUID> managedProjectIds, List<UUID> ticketIds) {
        return changePublication(reviewerId, managedProjectIds, ticketIds, TicketStatus.UNPUBLISHED);
    }

    @Override
    @Transactional
    public int republish(UUID reviewerId, Set<UUID> managedProjectIds, List<UUID> ticketIds) {
        return changePublication(reviewerId, managedProjectIds, ticketIds, TicketStatus.PUBLISHED);
    }

    @Override
    @Transactional
    public void assignUpdate(UUID reviewerId, Set<UUID> managedProjectIds, UUID ticketId, UUID assigneeId) {
        Objects.requireNonNull(reviewerId, "Verified reviewer is required");
        if (ticketId == null || assigneeId == null) {
            throw new InvalidUpdateAssigneeException();
        }
        List<Ticket> locked = tickets.lockForReview(List.of(ticketId));
        if (locked.isEmpty()) {
            throw new NotFoundException("MSG04", Map.of());
        }
        Ticket ticket = locked.getFirst();
        if (!managedProjectIds.contains(ticket.getProjectId())) {
            throw new ProjectAccessDeniedException();
        }
        if (ticket.getStatus() != TicketStatus.NEEDS_UPDATE) {
            throw new BusinessRuleException("MSG06", Map.of());
        }
        // D-R6: an Active Resolver or Project Manager who may open the Ticket by its Solution scope (AC-008.1)
        boolean eligible = tickets.isActiveResolverOrManager(assigneeId)
                && openAccess.map(access -> access.mayOpen(assigneeId, ticket)).orElse(false);
        if (!eligible) {
            throw new InvalidUpdateAssigneeException();
        }
        Instant assignedAt = clock.instant();
        ticket.assignUpdate(assigneeId, assignedAt);
        events.publishEvent(new UpdateAssignedEvent(ticket.getId(), assigneeId, assignedAt));
        audit.record(AuditAction.UPDATE_ASSIGNED, "TICKET", ticket.getId(), Map.of("assigneeId", assigneeId));
    }

    @Override
    @Transactional
    public int stillRight(UUID reviewerId, Set<UUID> managedProjectIds, List<UUID> ticketIds, String reason) {
        Objects.requireNonNull(reviewerId, "Verified reviewer is required");
        Set<UUID> ids = validatedIds(ticketIds);
        if (reason == null || reason.isBlank() || reason.length() > MAX_FEEDBACK_LENGTH) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        String trimmedReason = reason.strip();
        List<Ticket> batch = tickets.lockForReview(ids);
        validateScope(batch, ids.size(), managedProjectIds);
        if (batch.stream().anyMatch(ticket -> ticket.getStatus() != TicketStatus.NEEDS_UPDATE)) {
            throw new BusinessRuleException("MSG06", Map.of());
        }
        List<UUID> storedIds = batch.stream().map(Ticket::getId).toList();
        if (!tickets.findIdsWithOpenVersion(storedIds).isEmpty()) {
            throw new BusinessRuleException("MSG06", Map.of());
        }
        Instant now = clock.instant();
        transitions.move(batch, TicketStatus.PUBLISHED, now);
        decisions.saveAll(batch.stream()
                .map(ticket -> new TicketDecision(
                        ticket.getId(), reviewerId, TicketDecision.Decision.STILL_RIGHT.name(), trimmedReason, now))
                .toList());
        return batch.size();
    }

    private int changePublication(UUID reviewerId, Set<UUID> managedProjectIds, List<UUID> ticketIds, TicketStatus to) {
        Objects.requireNonNull(reviewerId, "Verified reviewer is required");
        Set<UUID> ids = validatedIds(ticketIds);
        List<Ticket> batch = tickets.lockForReview(ids);
        validateScope(batch, ids.size(), managedProjectIds);
        boolean unpublish = to == TicketStatus.UNPUBLISHED;
        // Pending review and Needs update may also move to Published, so the transition table alone would let
        // re-publish skip a review or bypass Still right.
        boolean invalidStatus = unpublish
                ? batch.stream()
                        .anyMatch(ticket -> ticket.getStatus() != TicketStatus.PUBLISHED
                                && ticket.getStatus() != TicketStatus.NEEDS_UPDATE)
                : batch.stream().anyMatch(ticket -> ticket.getStatus() != TicketStatus.UNPUBLISHED);
        if (invalidStatus) {
            throw new BusinessRuleException("MSG06", Map.of());
        }
        if (!unpublish
                && !tickets.findIdsWithNewerVersion(
                                batch.stream().map(Ticket::getId).toList())
                        .isEmpty()) {
            // AC-009.2, D51: a replaced Ticket, or one with an open new version, stays Unpublished.
            throw new BusinessRuleException("MSG06", Map.of());
        }
        Instant now = clock.instant();
        transitions.move(batch, to, now);
        decisions.saveAll(batch.stream()
                .map(ticket -> new TicketDecision(
                        ticket.getId(), reviewerId, unpublish ? "UNPUBLISH" : "REPUBLISH", null, now))
                .toList());
        for (Ticket ticket : batch) {
            audit.record(unpublish ? AuditAction.UNPUBLISH : AuditAction.PUBLISH, "TICKET", ticket.getId());
        }
        return batch.size();
    }

    private static Set<UUID> validatedIds(List<UUID> ticketIds) {
        if (ticketIds == null || ticketIds.isEmpty() || ticketIds.size() > MAX_TICKETS) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        Set<UUID> ids = new HashSet<>(ticketIds);
        if (ids.contains(null) || ids.size() != ticketIds.size()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        return ids;
    }

    private static String validatedFeedback(Action action, String feedback) {
        if (action == Action.APPROVED) {
            return null;
        }
        if (feedback == null || feedback.isBlank() || feedback.length() > MAX_FEEDBACK_LENGTH) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        return feedback.strip();
    }

    private static void validateScope(List<Ticket> batch, int expectedSize, Set<UUID> managedProjectIds) {
        if (batch.size() != expectedSize) {
            throw new NotFoundException("MSG04", Map.of());
        }
        if (batch.stream().anyMatch(ticket -> !managedProjectIds.contains(ticket.getProjectId()))) {
            throw new ProjectAccessDeniedException();
        }
    }

    private static void validateBatch(
            List<Ticket> batch, int expectedSize, Set<UUID> managedProjectIds, Action action) {
        validateScope(batch, expectedSize, managedProjectIds);
        boolean containsImportedTicket =
                batch.stream().anyMatch(ticket -> !ticket.getSource().isReviewed());
        if (containsImportedTicket && action == Action.CHANGES_REQUESTED) {
            throw new ReviewSourceNotEligibleException();
        }
        if (containsImportedTicket
                || batch.stream().anyMatch(ticket -> ticket.getStatus() != TicketStatus.PENDING_REVIEW)) {
            throw new BusinessRuleException("MSG06", Map.of());
        }
    }
}
