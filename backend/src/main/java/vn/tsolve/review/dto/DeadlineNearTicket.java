package vn.tsolve.review.dto;

import java.time.LocalDate;
import java.util.UUID;

/** A Ticket in Pending review whose review due date is near (ticket-review AC-020.4, notification N4). */
public record DeadlineNearTicket(
        UUID ticketId, String key, String title, UUID projectId, String projectKey, LocalDate dueDate) {}
