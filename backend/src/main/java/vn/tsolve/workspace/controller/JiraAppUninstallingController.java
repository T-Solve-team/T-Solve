package vn.tsolve.workspace.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import vn.tsolve.common.security.JiraAppPrincipal;
import vn.tsolve.common.security.Roles;
import vn.tsolve.workspace.service.JiraAppRemovalService;

/** Forge calls it once, just before the Jira App leaves a site (workspace STORY-023, jira-app STORY-017). */
@RestController
@RequestMapping("/api/v1/jira-app/uninstalling")
@Tag(name = "jira-app")
public class JiraAppUninstallingController {

    private final JiraAppRemovalService removals;

    public JiraAppUninstallingController(JiraAppRemovalService removals) {
        this.removals = removals;
    }

    @PostMapping
    @PreAuthorize("hasRole('" + Roles.JIRA_APP + "')")
    @Operation(
            operationId = "jiraAppUninstalling",
            summary = "Forget the Jira App's token and tell the Admins that the app was removed")
    @ApiResponse(responseCode = "204", description = "The removal is noted")
    @ApiResponse(responseCode = "403", description = "MSG08: the site belongs to no Workspace")
    public ResponseEntity<Void> jiraAppUninstalling(@AuthenticationPrincipal JiraAppPrincipal caller) {
        removals.uninstalling(caller);
        return ResponseEntity.noContent().build();
    }
}
