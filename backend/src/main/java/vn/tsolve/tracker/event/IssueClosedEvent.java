package vn.tsolve.tracker.event;

import java.util.UUID;
import vn.tsolve.tracker.dto.IssueOutcome;

/**
 * Published inside the closing transaction when T-Solve closes an Issue ({@code CLOSED_NO_RESPONSE} or
 * {@code SOLVED_AUTOMATICALLY}, AC-018.2 / AC-017.1). Listeners in triage and ticket-repository observe it after
 * commit.
 */
public record IssueClosedEvent(String issueKey, IssueOutcome outcome, UUID bestTicketId) {}
