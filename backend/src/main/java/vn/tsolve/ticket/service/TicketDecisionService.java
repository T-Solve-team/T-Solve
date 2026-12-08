package vn.tsolve.ticket.service;

import java.util.List;
import java.util.Set;
import java.util.UUID;

public interface TicketDecisionService {

    enum Action {
        APPROVED,
        REJECTED,
        CHANGES_REQUESTED
    }

    int sendBack(UUID reviewerId, Set<UUID> managedProjectIds, List<UUID> ticketIds);

    /** Published → Unpublished for the whole batch or none (STORY-009). */
    int unpublish(UUID reviewerId, Set<UUID> managedProjectIds, List<UUID> ticketIds);

    /** Unpublished → Published without a new review, for the whole batch or none (STORY-009). */
    int republish(UUID reviewerId, Set<UUID> managedProjectIds, List<UUID> ticketIds);

    /** The caller supplies a verified Account and its managed Projects in the bound Workspace. */
    default int decide(
            UUID reviewerId, Set<UUID> managedProjectIds, List<UUID> ticketIds, Action action, String feedback) {
        return decide(reviewerId, managedProjectIds, ticketIds, action, feedback, false);
    }

    /**
     * Applies a review decision atomically. When {@code action == Action.APPROVED} and {@code wholeCompany} is true,
     * widens each approved Ticket whose Solution scope is DEPARTMENT to COMPANY in the same transaction (STORY-016).
     */
    int decide(
            UUID reviewerId,
            Set<UUID> managedProjectIds,
            List<UUID> ticketIds,
            Action action,
            String feedback,
            boolean wholeCompany);

    /** Assigns an account allowed by D-R6 to update a Needs update Ticket (STORY-018, AC-018.2). */
    void assignUpdate(UUID reviewerId, Set<UUID> managedProjectIds, UUID ticketId, UUID assigneeId);

    /** Confirms Needs update Tickets are still right and publishes them again, whole batch or none (STORY-018). */
    int stillRight(UUID reviewerId, Set<UUID> managedProjectIds, List<UUID> ticketIds, String reason);
}
