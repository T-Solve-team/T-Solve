package vn.tsolve.ticket.dto;

import java.util.UUID;

/** The Solution target fields a sender needs to tell an assignee about an update assignment (notification N2). */
public record UpdateAssignedNotice(UUID ticketId, String key, String title, String projectKey) {}
