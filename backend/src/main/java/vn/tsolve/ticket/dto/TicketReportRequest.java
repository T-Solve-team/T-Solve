package vn.tsolve.ticket.dto;

import jakarta.validation.constraints.NotBlank;

/** Reason a Ticket Resolver or Project Manager reports a Published Solution as outdated or wrong (STORY-012). */
public record TicketReportRequest(@NotBlank String reason) {}
