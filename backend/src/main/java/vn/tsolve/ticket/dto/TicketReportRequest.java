package vn.tsolve.ticket.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Reason a Ticket Resolver or Project Manager reports a Published Solution as outdated or wrong (STORY-012). */
public record TicketReportRequest(
        @NotBlank @Size(max = 1000) String reason) {}
