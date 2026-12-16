package vn.tsolve.console.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.Instant;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.data.web.PagedModel;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import vn.tsolve.console.config.ConsoleAccess;
import vn.tsolve.console.config.ConsoleCatalog;
import vn.tsolve.console.dto.AuditEntryResponse;
import vn.tsolve.console.service.OperatorAuditService;

@RestController
@Tag(name = "platform-console")
@ConditionalOnExpression(ConsoleCatalog.CONFIGURED)
public class OperatorAuditController {

    private final OperatorAuditService service;

    public OperatorAuditController(OperatorAuditService service) {
        this.service = service;
    }

    @GetMapping("/api/v1/console/audit")
    @Operation(operationId = "listOperatorAudit", summary = "Operator Audit, newest first")
    @ApiResponse(responseCode = "400", description = "A bad filter, page or page size")
    @ApiResponse(responseCode = "403", description = "Not an Operator session")
    @PreAuthorize(ConsoleAccess.OPERATOR)
    public ResponseEntity<PagedModel<AuditEntryResponse>> listOperatorAudit(
            @RequestParam(required = false) String action,
            @RequestParam(required = false) String actor,
            @RequestParam(required = false) UUID workspaceId,
            @RequestParam(required = false) UUID signupId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "" + OperatorAuditService.PAGE_SIZE) int size) {
        return ResponseEntity.ok(
                new PagedModel<>(service.list(action, actor, workspaceId, signupId, from, to, page, size)));
    }
}
