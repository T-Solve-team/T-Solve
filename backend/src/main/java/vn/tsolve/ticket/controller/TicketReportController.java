package vn.tsolve.ticket.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.Roles;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.ticket.dto.TicketReportRequest;
import vn.tsolve.ticket.service.TicketReportService;

@RestController
@RequestMapping("/api/v1/tickets")
@Tag(name = "tickets")
public class TicketReportController {

    private final TicketReportService reports;

    public TicketReportController(TicketReportService reports) {
        this.reports = reports;
    }

    @PostMapping("/{ticketId}/reports")
    @Operation(
            operationId = "reportTicketOutdated",
            summary = "Report a Published Solution as outdated or wrong (STORY-012)")
    @ApiResponse(responseCode = "400")
    @ApiResponse(responseCode = "403")
    @ApiResponse(responseCode = "404")
    @ApiResponse(responseCode = "409")
    @PreAuthorize("hasAnyRole('" + Roles.TICKET_RESOLVER + "', '" + Roles.PROJECT_MANAGER + "')")
    public ResponseEntity<Void> report(
            @AuthenticationPrincipal TSolveUser actor,
            @PathVariable UUID ticketId,
            @Valid @RequestBody TicketReportRequest request) {
        if (actor == null) {
            throw new AccessDeniedException("Workspace Account required");
        }
        reports.report(actor.id(), actor.roles().contains(Role.PROJECT_MANAGER), ticketId, request.reason());
        return ResponseEntity.status(HttpStatus.CREATED).build();
    }
}
