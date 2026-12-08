package vn.tsolve.ticket.service.impl;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.tsolve.common.audit.AuditAction;
import vn.tsolve.common.audit.AuditService;
import vn.tsolve.common.exception.BusinessRuleException;
import vn.tsolve.common.exception.InvalidFieldsException;
import vn.tsolve.common.exception.NotFoundException;
import vn.tsolve.common.exception.ProblemDetails.FieldError;
import vn.tsolve.ticket.dto.TicketDraftRequest;
import vn.tsolve.ticket.dto.TicketVersionCreated;
import vn.tsolve.ticket.entity.Ticket;
import vn.tsolve.ticket.entity.TicketDecision;
import vn.tsolve.ticket.entity.TicketSource;
import vn.tsolve.ticket.entity.TicketStatus;
import vn.tsolve.ticket.repository.TicketDecisionRepository;
import vn.tsolve.ticket.repository.TicketRepository;
import vn.tsolve.ticket.service.UpdateSolutionService;

@Service
public class UpdateSolutionServiceImpl implements UpdateSolutionService {

    private static final int TITLE_MAX = 200;
    private static final int DESCRIPTION_MAX = 10_000;
    private static final int SOLUTION_MAX = 10_000;
    private static final int WRITER_MAX = 255;
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final String TARGET_TYPE = "TICKET";
    private static final String OPEN_VERSION_INDEX = "uq_ticket_open_version";

    private final TicketRepository tickets;
    private final TicketDecisionRepository decisions;
    private final TicketTransitions transitions;
    private final AuditService audit;
    private final Clock clock;

    public UpdateSolutionServiceImpl(
            TicketRepository tickets,
            TicketDecisionRepository decisions,
            TicketTransitions transitions,
            AuditService audit,
            Clock clock) {
        this.tickets = tickets;
        this.decisions = decisions;
        this.transitions = transitions;
        this.audit = audit;
        this.clock = clock;
    }

    @Override
    @Transactional
    public TicketVersionCreated start(UUID accountId, String accountName, boolean manager, UUID ticketId) {
        Objects.requireNonNull(accountId, "Verified Account is required");
        Ticket old = lockOne(ticketId);
        boolean allowed = Objects.equals(old.getWriterId(), accountId)
                || Objects.equals(old.getUpdateAssigneeId(), accountId)
                || isManagerOf(old, accountId, manager);
        if (!allowed) {
            throw new AccessDeniedException("Update Solution access required");
        }
        if (old.getStatus() != TicketStatus.NEEDS_UPDATE || tickets.hasOpenVersion(old.getId())) {
            throw new BusinessRuleException("MSG06", Map.of());
        }

        Instant now = clock.instant();
        int nextVersion = Math.max(old.getVersion(), tickets.findMaxVersionByTicketId(old.getTicketId())) + 1;
        Ticket draft;
        try {
            draft = tickets.saveAndFlush(Ticket.newVersion(old, accountId, cut(accountName), nextVersion));
        } catch (DataIntegrityViolationException raced) {
            if (isOpenVersionRace(raced)) {
                // The partial unique index of T2 caught a start that the status check could not see.
                throw new BusinessRuleException("MSG06", Map.of());
            }
            throw raced;
        }
        transitions.move(List.of(old), TicketStatus.UNPUBLISHED, now);
        decisions.save(new TicketDecision(old.getId(), accountId, "UNPUBLISH", null, now));
        audit(Operation.START, draft.getId(), old.getId());
        return new TicketVersionCreated(draft.getId());
    }

    @Override
    @Transactional
    public void save(UUID accountId, UUID draftId, TicketDraftRequest request) {
        Ticket draft = writableDraft(accountId, draftId);
        List<FieldError> errors = new ArrayList<>();
        if (request.title() != null && length(request.title().strip()) > TITLE_MAX) {
            errors.add(tooLong("title", TITLE_MAX));
        }
        if (request.description() != null && length(request.description().strip()) > DESCRIPTION_MAX) {
            errors.add(tooLong("description", DESCRIPTION_MAX));
        }
        if (!errors.isEmpty()) {
            throw new InvalidFieldsException(errors);
        }
        draft.editDraft(
                request.title(),
                request.description(),
                request.resolvedDate(),
                new Ticket.Solution(
                        request.symptoms(),
                        request.rootCause(),
                        request.resolutionSteps(),
                        request.workaround(),
                        request.scope()));
        audit(Operation.SAVE, draft.getId(), draft.getReplacesTicketId());
    }

    @Override
    @Transactional
    public void submit(UUID accountId, UUID draftId) {
        Ticket draft = writableDraft(accountId, draftId);
        Ticket.Solution solution = draft.getSolution();
        List<FieldError> errors = new ArrayList<>();
        if (isBlank(solution.rootCause())) {
            errors.add(new FieldError("rootCause", "MSG01", Map.of("field_name", "rootCause")));
        }
        if (isBlank(solution.resolutionSteps())) {
            errors.add(new FieldError("resolutionSteps", "MSG01", Map.of("field_name", "resolutionSteps")));
        }
        int total = length(solution.symptoms())
                + length(solution.rootCause())
                + length(solution.resolutionSteps())
                + length(solution.workaround())
                + length(solution.scope());
        if (total > SOLUTION_MAX) {
            errors.add(
                    new FieldError("solution", "MSG02", Map.of("field_name", "Solution", "max_length", SOLUTION_MAX)));
        }
        if (!errors.isEmpty()) {
            throw new InvalidFieldsException(errors);
        }
        Instant now = clock.instant();
        transitions.move(List.of(draft), TicketStatus.PENDING_REVIEW, now);
        tickets.setReviewDueDate(draft.getId(), LocalDate.ofInstant(now, BUSINESS_ZONE));
        audit(Operation.SUBMIT, draft.getId(), draft.getReplacesTicketId());
    }

    @Override
    @Transactional
    public void abandon(UUID accountId, boolean manager, UUID draftId) {
        Objects.requireNonNull(accountId, "Verified Account is required");
        Ticket draft = lockOne(draftId);
        if (!Objects.equals(draft.getWriterId(), accountId) && !isManagerOf(draft, accountId, manager)) {
            throw new AccessDeniedException("Draft access required");
        }
        if (draft.getStatus() != TicketStatus.DRAFT || draft.getReplacesTicketId() == null) {
            throw new BusinessRuleException("MSG06", Map.of());
        }
        UUID draftStoredId = draft.getId();
        UUID oldId = draft.getReplacesTicketId();
        List<Ticket> old = tickets.lockForReview(List.of(oldId));
        tickets.delete(draft);
        tickets.flush();
        transitions.move(old, TicketStatus.NEEDS_UPDATE, clock.instant());
        audit(Operation.ABANDON, draftStoredId, oldId);
    }

    @Override
    @Transactional
    public void onVersionRejected(Collection<UUID> rejectedTicketIds) {
        if (rejectedTicketIds == null || rejectedTicketIds.isEmpty()) {
            return;
        }
        Set<UUID> replacedIds = new HashSet<>();
        for (Ticket rejected : tickets.lockForReview(new HashSet<>(rejectedTicketIds))) {
            if (rejected.getSource() == TicketSource.UPDATE && rejected.getReplacesTicketId() != null) {
                replacedIds.add(rejected.getReplacesTicketId());
            }
        }
        if (replacedIds.isEmpty()) {
            return;
        }
        List<Ticket> replaced = tickets.lockForReview(replacedIds);
        transitions.move(replaced, TicketStatus.NEEDS_UPDATE, clock.instant());
    }

    /** The Draft of a save or submit: only its writer, and only while it is a Draft (AC-013.10, AC-013.11). */
    private Ticket writableDraft(UUID accountId, UUID draftId) {
        Objects.requireNonNull(accountId, "Verified Account is required");
        Ticket draft = lockOne(draftId);
        if (!Objects.equals(draft.getWriterId(), accountId)) {
            throw new AccessDeniedException("Draft writer required");
        }
        if (draft.getStatus() != TicketStatus.DRAFT || draft.getReplacesTicketId() == null) {
            throw new BusinessRuleException("MSG06", Map.of());
        }
        return draft;
    }

    private Ticket lockOne(UUID ticketId) {
        List<Ticket> locked = tickets.lockForReview(List.of(ticketId));
        if (locked.isEmpty()) {
            throw new NotFoundException("MSG04", Map.of());
        }
        return locked.getFirst();
    }

    private boolean isManagerOf(Ticket ticket, UUID accountId, boolean manager) {
        if (!manager) {
            return false;
        }
        return tickets.findPlacement(ticket.getProjectId())
                .map(placement -> tickets.isProjectManager(placement.getProjectPublicId(), accountId))
                .orElse(false);
    }

    private enum Operation {
        START,
        SAVE,
        SUBMIT,
        ABANDON
    }

    /** One entry per operation with both Ticket ids and no Solution text (AC-013.17, T5). */
    private void audit(Operation operation, UUID ticketId, UUID replacesTicketId) {
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("operation", operation.name());
        details.put("ticketId", ticketId.toString());
        details.put("replacesTicketId", replacesTicketId == null ? null : replacesTicketId.toString());
        audit.record(AuditAction.SOLUTION_UPDATE, TARGET_TYPE, ticketId, details);
    }

    private static boolean isOpenVersionRace(Throwable error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            String message = cause.getMessage();
            if (message != null && message.contains(OPEN_VERSION_INDEX)) {
                return true;
            }
        }
        return false;
    }

    private static FieldError tooLong(String field, int max) {
        return new FieldError(field, "MSG02", Map.of("field_name", field, "max_length", max));
    }

    private static boolean isBlank(String text) {
        return text == null || text.isBlank();
    }

    private static int length(String text) {
        return text == null ? 0 : text.codePointCount(0, text.length());
    }

    private static String cut(String name) {
        return name == null || name.length() <= WRITER_MAX ? name : name.substring(0, WRITER_MAX);
    }
}
