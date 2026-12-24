package vn.tsolve.tracker.event;

import java.util.UUID;
import vn.tsolve.tracker.dto.IssueOutcome;

/**
 * Published inside the closing transaction when T-Solve closes an Issue ({@code CLOSED_NO_RESPONSE} or
 * {@code SOLVED_AUTOMATICALLY}, AC-018.2 / AC-017.1), and in a transaction for every move into Jira's Done category
 * ({@code CLOSED_IN_JIRA}, AC-019.7), whoever made the move. CLOSED_IN_JIRA is an event value only, never stored,
 * with no bestTicketId; it changes no outcome or timeline. Listeners in triage and ticket-repository observe it
 * after commit and must be idempotent: a T-Solve close is followed by a CLOSED_IN_JIRA event for the same move.
 */
public record IssueClosedEvent(String issueKey, IssueOutcome outcome, UUID bestTicketId) {}
