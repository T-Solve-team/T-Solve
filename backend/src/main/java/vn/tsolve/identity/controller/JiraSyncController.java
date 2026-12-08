package vn.tsolve.identity.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import vn.tsolve.common.security.Roles;
import vn.tsolve.identity.dto.JiraSyncRunResponse;
import vn.tsolve.identity.service.JiraSyncService;

@RestController
@Tag(name = "identity")
@RequestMapping("/api/v1/identity/jira-sync")
public class JiraSyncController {
    private final JiraSyncService service;

    public JiraSyncController(JiraSyncService service) {
        this.service = service;
    }

    @GetMapping
    @Operation(operationId = "getJiraSyncRun", summary = "Read the Workspace's last started Jira user sync")
    @ApiResponse(responseCode = "401", description = "Sign-in required (MSG07)")
    @ApiResponse(responseCode = "403", description = "Admin role required (MSG08)")
    @PreAuthorize("hasRole('" + Roles.ADMIN + "')")
    public ResponseEntity<JiraSyncRunResponse> getLatestRun() {
        return ResponseEntity.ok(service.getLatestRun());
    }

    @PostMapping
    @Operation(operationId = "startJiraSync", summary = "Queue Jira user sync for the Workspace")
    @ApiResponse(responseCode = "202", description = "A run is queued or in progress")
    @ApiResponse(responseCode = "401", description = "Sign-in required (MSG07)")
    @ApiResponse(responseCode = "403", description = "Admin role and CSRF token required (MSG08)")
    @PreAuthorize("hasRole('" + Roles.ADMIN + "')")
    public ResponseEntity<Void> startRun() {
        service.queueRun();
        return ResponseEntity.status(HttpStatus.ACCEPTED).build();
    }
}
