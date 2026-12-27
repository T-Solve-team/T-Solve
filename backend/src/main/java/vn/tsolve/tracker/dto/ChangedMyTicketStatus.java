package vn.tsolve.tracker.dto;

/** The status Jira shows after the change (AC-024.6). */
public record ChangedMyTicketStatus(MyTicketStatus status, boolean hasOpenDraft) {}
