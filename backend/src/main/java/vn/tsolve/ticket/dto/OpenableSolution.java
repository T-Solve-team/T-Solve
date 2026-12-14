package vn.tsolve.ticket.dto;

import java.util.UUID;

/** A usable Solution the account may open, by its public id (jira-app AC-015.2 to AC-015.4). */
public record OpenableSolution(UUID id, String title, boolean needsUpdate) {}
