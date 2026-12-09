package vn.tsolve.ticket.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.Roles;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.ticket.dto.TicketDraftRequest;
import vn.tsolve.ticket.dto.TicketVersionCreated;
import vn.tsolve.ticket.service.UpdateSolutionService;

@RestController
@RequestMapping("/api/v1/tickets")
@Tag(name = "tickets")
public class UpdateSolutionController {

    private static final String WRITERS =
            "hasAnyRole('" + Roles.TICKET_RESOLVER + "', '" + Roles.PROJECT_MANAGER + "')";

    private final UpdateSolutionService updates;

    public UpdateSolutionController(UpdateSolutionService updates) {
        this.updates = updates;
    }

    @PostMapping("/{ticketId}/versions")
    @Operation(
            operationId = "startSolutionUpdate",
            summary = "Start Update Solution on a Needs update Ticket (STORY-013)")
    @ApiResponse(responseCode = "403")
    @ApiResponse(responseCode = "404")
    @ApiResponse(responseCode = "409")
    @PreAuthorize(WRITERS)
    public ResponseEntity<TicketVersionCreated> start(
            @AuthenticationPrincipal TSolveUser actor, @PathVariable UUID ticketId) {
        TSolveUser user = require(actor);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(updates.start(user.id(), user.fullName(), manager(user), ticketId));
    }

    @PutMapping("/{ticketId}/draft")
    @Operation(operationId = "saveSolutionUpdateDraft", summary = "Save a Draft of Update Solution (STORY-013)")
    @ApiResponse(responseCode = "400")
    @ApiResponse(responseCode = "403")
    @ApiResponse(responseCode = "404")
    @ApiResponse(responseCode = "409")
    @PreAuthorize(WRITERS)
    public ResponseEntity<Void> save(
            @AuthenticationPrincipal TSolveUser actor,
            @PathVariable UUID ticketId,
            @RequestBody TicketDraftRequest request) {
        updates.save(require(actor).id(), ticketId, request);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{ticketId}/submit")
    @Operation(
            operationId = "submitSolutionUpdateDraft",
            summary = "Submit a Draft of Update Solution for review (STORY-013)")
    @ApiResponse(responseCode = "400")
    @ApiResponse(responseCode = "403")
    @ApiResponse(responseCode = "404")
    @ApiResponse(responseCode = "409")
    @PreAuthorize(WRITERS)
    public ResponseEntity<Void> submit(@AuthenticationPrincipal TSolveUser actor, @PathVariable UUID ticketId) {
        updates.submit(require(actor).id(), ticketId);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/{ticketId}/draft")
    @Operation(operationId = "abandonSolutionUpdateDraft", summary = "Abandon a Draft of Update Solution (STORY-013)")
    @ApiResponse(responseCode = "403")
    @ApiResponse(responseCode = "404")
    @ApiResponse(responseCode = "409")
    @PreAuthorize(WRITERS)
    public ResponseEntity<Void> abandon(@AuthenticationPrincipal TSolveUser actor, @PathVariable UUID ticketId) {
        TSolveUser user = require(actor);
        updates.abandon(user.id(), manager(user), ticketId);
        return ResponseEntity.noContent().build();
    }

    private static TSolveUser require(TSolveUser actor) {
        if (actor == null) {
            throw new AccessDeniedException("Workspace Account required");
        }
        return actor;
    }

    private static boolean manager(TSolveUser user) {
        return user.roles().contains(Role.PROJECT_MANAGER);
    }
}
