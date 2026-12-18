package vn.tsolve.ticket.dto;

import java.time.LocalDate;

/** What the writer saves in a Draft of an Update Solution (AC-013.5); nothing is required here, Submit checks. */
public record TicketDraftRequest(
        String title,
        String description,
        LocalDate resolvedDate,
        String symptoms,
        String rootCause,
        String resolutionSteps,
        String workaround,
        String scope) {}
