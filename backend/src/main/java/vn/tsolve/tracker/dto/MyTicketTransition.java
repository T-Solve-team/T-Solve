package vn.tsolve.tracker.dto;

/** A status the caller can move an issue to; a blocked one can only be chosen in Jira (AC-024.5, AC-024.8). */
public record MyTicketTransition(String id, MyTicketStatus status, boolean blocked) {}
