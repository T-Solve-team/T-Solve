package vn.tsolve.ticket.service.impl;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;
import vn.tsolve.notification.dto.NotificationTarget;
import vn.tsolve.notification.dto.NotificationTargetType;
import vn.tsolve.notification.dto.NotificationType;
import vn.tsolve.notification.service.NotificationService;
import vn.tsolve.notification.service.NotificationTexts;
import vn.tsolve.ticket.entity.Ticket;
import vn.tsolve.ticket.entity.TicketDecision;
import vn.tsolve.ticket.entity.TicketSource;
import vn.tsolve.ticket.repository.TicketRepository;
import vn.tsolve.ticket.service.TicketDecisionService.Action;

/**
 * Ticket-review's sender port to the notification module (N2, N3). It calls {@code notify} inside the caller's
 * transaction; the notification module writes after that transaction commits and never when it rolls back.
 */
@Component
public class SolutionNotifier {

    private final NotificationService notifications;
    private final TicketRepository tickets;

    public SolutionNotifier(NotificationService notifications, TicketRepository tickets) {
        this.notifications = notifications;
        this.tickets = tickets;
    }

    /** Tells each author how their Solution was decided; {@code decisions} are the saved rows, in batch order. */
    public void decided(List<Ticket> batch, List<TicketDecision> decisions, Action action) {
        NotificationType type =
                switch (action) {
                    case APPROVED -> NotificationType.SOLUTION_APPROVED;
                    case REJECTED -> NotificationType.SOLUTION_REJECTED;
                    case CHANGES_REQUESTED -> NotificationType.SOLUTION_CHANGES_REQUESTED;
                };
        int count = Math.min(batch.size(), decisions.size());
        Set<UUID> projectIds = batch.stream()
                .limit(count)
                .filter(ticket -> ticket.getWriterId() != null)
                .map(Ticket::getProjectId)
                .collect(Collectors.toSet());
        if (projectIds.isEmpty()) {
            return;
        }
        Map<UUID, String> projectKeys = new HashMap<>();
        for (var row : tickets.findProjectKeys(projectIds)) {
            projectKeys.putIfAbsent(row.getProjectId(), row.getProjectKey());
        }
        for (int i = 0; i < count; i++) {
            Ticket ticket = batch.get(i);
            TicketDecision decision = decisions.get(i);
            if (ticket.getWriterId() == null) {
                continue;
            }
            notifications.notify(
                    Set.of(ticket.getWriterId()),
                    type,
                    target(
                            projectKeys.get(ticket.getProjectId()),
                            ticket.getId(),
                            ticket.getTicketId(),
                            // A new version is fixed on the web, so its email offers no "Update in Jira" (AC-010.1,
                            // D58).
                            ticket.getSource() == TicketSource.UPDATE ? null : ticket.getTicketId(),
                            ticket.getTitle()),
                    NotificationTexts.fit(decision.getFeedback()),
                    decision.getId().toString());
        }
    }

    /** Tells the Project Managers that a Solution entered Pending review. */
    public void waitingReview(UUID projectId, UUID ticketId, String issueKey, String title) {
        List<UUID> managers = tickets.findProjectManagerIds(projectId);
        if (managers.isEmpty()) {
            return;
        }
        // No persisted occurrence id names an entry into Pending review, so there is no event key (D2).
        notifications.notify(
                Set.copyOf(managers),
                NotificationType.SOLUTION_WAITING_REVIEW,
                target(tickets.findProjectKey(projectId).orElse(null), ticketId, issueKey, issueKey, title),
                null,
                null);
    }

    /** A Solution Form Ticket's source key is its Jira issue key; a new version keeps the key but links no issue. */
    private NotificationTarget target(String projectKey, UUID ticketId, String key, String jiraIssueKey, String title) {
        return new NotificationTarget(
                NotificationTargetType.SOLUTION, ticketId.toString(), title, key, jiraIssueKey, projectKey);
    }
}
