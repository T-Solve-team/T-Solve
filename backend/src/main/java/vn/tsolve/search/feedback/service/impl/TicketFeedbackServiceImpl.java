package vn.tsolve.search.feedback.service.impl;

import java.util.Map;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.tsolve.common.exception.NotFoundException;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.search.feedback.dto.TicketFeedbackRequest;
import vn.tsolve.search.feedback.event.TicketFeedbackChangedEvent;
import vn.tsolve.search.feedback.repository.FeedbackTicketRepository;
import vn.tsolve.search.feedback.repository.TicketFeedbackRepository;
import vn.tsolve.search.feedback.service.TicketFeedbackService;
import vn.tsolve.search.scope.entity.SearchTicket;
import vn.tsolve.search.scope.service.VisibleScope;

@Service
public class TicketFeedbackServiceImpl implements TicketFeedbackService {
    private final FeedbackTicketRepository tickets;
    private final TicketFeedbackRepository feedback;
    private final VisibleScope visibleScope;
    private final ApplicationEventPublisher events;

    public TicketFeedbackServiceImpl(
            FeedbackTicketRepository tickets,
            TicketFeedbackRepository feedback,
            VisibleScope visibleScope,
            ApplicationEventPublisher events) {
        this.tickets = tickets;
        this.feedback = feedback;
        this.visibleScope = visibleScope;
        this.events = events;
    }

    @Override
    @Transactional
    public void give(TSolveUser user, UUID ticketId, TicketFeedbackRequest request) {
        VisibleScope.Scope scope = visibleScope.of(user);
        var ticket = tickets.findByPublicId(ticketId)
                .or(() -> tickets.findById(ticketId))
                .filter(value -> "PUBLISHED".equals(value.getStatus()))
                .filter(value -> "ACTIVE".equals(value.getDepartmentStatus()))
                .filter(value -> isUsable(value, scope))
                .orElseThrow(() -> new NotFoundException("MSG04", Map.of()));
        String comment = request.comment() == null ? null : request.comment().trim();
        if (comment != null && comment.isBlank()) comment = null;
        feedback.upsert(ticket.getId(), user.id(), request.isHelpful() ? "HELPFUL" : "NOT_HELPFUL", comment, "WEB");
        events.publishEvent(new TicketFeedbackChangedEvent(ticket.getPublicId()));
    }

    // Keep the Solution scope rules in sync with TicketListSpecs.visible.
    private static boolean isUsable(SearchTicket ticket, VisibleScope.Scope scope) {
        return switch (ticket.getSolutionScope()) {
            case "COMPANY" -> true;
            case "DEPARTMENT" -> scope.departmentIds().contains(ticket.getDepartmentId());
            case "PROJECT" -> scope.memberProjectIds().contains(ticket.getProjectId());
            case null, default -> false;
        };
    }
}
