package vn.tsolve.ticket.service;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

/** Reporting a Published Solution as outdated or wrong, and cross-module Needs update transitions (STORY-012). */
public interface TicketReportService {

    /**
     * Stores a report on a Published Ticket, moves it to Needs update, and records a NEEDS_UPDATE decision in one
     * transaction (AC-012.1–AC-012.3).
     */
    void report(UUID accountId, boolean manager, UUID ticketId, String reason);

    /**
     * Moves Published Tickets to Needs update through the Ticket state machine and stores one NEEDS_UPDATE decision
     * per Ticket (AC-012.4). When {@code actorId} is null, {@code actorName} (defaulting to {@code "T-Solve"}) is
     * recorded as the reviewer.
     */
    List<UUID> moveToNeedsUpdate(Collection<UUID> ticketIds, UUID actorId, String actorName, String reason);

    /**
     * Moves Needs update Tickets back to Published through the Ticket state machine and stores one STILL_RIGHT
     * decision per Ticket (AC-012.4).
     */
    List<UUID> confirmStillRight(Collection<UUID> ticketIds, UUID reviewerId, String reason);
}
