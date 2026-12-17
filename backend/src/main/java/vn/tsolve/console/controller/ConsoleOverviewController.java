package vn.tsolve.console.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import vn.tsolve.console.config.ConsoleAccess;
import vn.tsolve.console.config.ConsoleCatalog;
import vn.tsolve.console.dto.ConsoleOverview;
import vn.tsolve.console.service.ConsoleOverviewService;

@RestController
@Tag(name = "platform-console")
@ConditionalOnExpression(ConsoleCatalog.CONFIGURED)
public class ConsoleOverviewController {

    private final ConsoleOverviewService service;

    public ConsoleOverviewController(ConsoleOverviewService service) {
        this.service = service;
    }

    @GetMapping("/api/v1/console/overview")
    @Operation(operationId = "getConsoleOverview", summary = "Workspace counts by status and Sign-ups waiting")
    @ApiResponse(responseCode = "403", description = "Not an Operator session")
    @PreAuthorize(ConsoleAccess.OPERATOR)
    public ResponseEntity<ConsoleOverview> getConsoleOverview() {
        return ResponseEntity.ok(service.overview());
    }
}
