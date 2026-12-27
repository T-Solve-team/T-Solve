package vn.tsolve.tracker.dto;

/** A Jira status: its name and the key of its category ({@code new}, {@code indeterminate} or {@code done}). */
public record MyTicketStatus(String name, String category) {}
