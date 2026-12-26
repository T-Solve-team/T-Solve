package vn.tsolve.ticket.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import vn.tsolve.common.security.Roles;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.ticket.service.TicketEvidenceService;

@RestController
@RequestMapping("/api/v1/tickets")
@Tag(name = "tickets")
public class TicketEvidenceController {

    private final TicketEvidenceService evidence;

    public TicketEvidenceController(TicketEvidenceService evidence) {
        this.evidence = evidence;
    }

    @GetMapping("/{ticketId}/evidence/{evidenceId}/file")
    @Operation(operationId = "downloadTicketEvidence", summary = "Download an Evidence file from Ticket Detail")
    @ApiResponse(responseCode = "403")
    @ApiResponse(responseCode = "404")
    @ApiResponse(responseCode = "503")
    @PreAuthorize("hasAnyRole('" + Roles.TICKET_RESOLVER + "', '" + Roles.PROJECT_MANAGER + "')")
    public ResponseEntity<byte[]> download(
            @AuthenticationPrincipal TSolveUser actor, @PathVariable UUID ticketId, @PathVariable UUID evidenceId) {
        var file = evidence.download(actor.id(), ticketId, evidenceId);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(file.contentType()))
                .header(
                        HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment()
                                .filename(file.fileName().replace("\r", "").replace("\n", ""), StandardCharsets.UTF_8)
                                .build()
                                .toString())
                .header("X-Content-Type-Options", "nosniff")
                .body(file.content());
    }
}
