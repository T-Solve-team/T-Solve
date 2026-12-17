package vn.tsolve.project.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import vn.tsolve.common.security.Roles;
import vn.tsolve.project.dto.ActivateProjectRequest;
import vn.tsolve.project.dto.ProjectActivationResult;
import vn.tsolve.project.dto.SiteProjectList;
import vn.tsolve.project.dto.SiteProjectRow;
import vn.tsolve.project.service.ProjectSiteService;

@RestController
@Tag(name = "projects")
@RequestMapping("/api/v1/projects")
public class ProjectSiteController {
    private final ProjectSiteService service;

    public ProjectSiteController(ProjectSiteService service) {
        this.service = service;
    }

    @GetMapping("/site")
    @Operation(
            operationId = "listSiteProjects",
            summary = "List every Jira project of the Workspace's site with its state in T-Solve (Admin only).")
    @ApiResponse(responseCode = "401", description = "Not signed in")
    @ApiResponse(responseCode = "403", description = "Not an Active Admin")
    @ApiResponse(responseCode = "503", description = "Tracker unavailable")
    @PreAuthorize("hasRole('" + Roles.ADMIN + "')")
    public ResponseEntity<SiteProjectList> listSiteProjects() {
        return ResponseEntity.ok(service.listSiteProjects());
    }

    @PostMapping("/activations")
    @Operation(
            operationId = "activateProject",
            summary = "Activate a Jira project in T-Solve or reactivate a Removed one (Admin only).")
    @ApiResponse(responseCode = "201", description = "Project activated")
    @ApiResponse(responseCode = "200", description = "Removed Project reactivated")
    @ApiResponse(responseCode = "400", description = "Validation error")
    @ApiResponse(responseCode = "401", description = "Not signed in")
    @ApiResponse(responseCode = "403", description = "Not an Active Admin")
    @ApiResponse(responseCode = "409", description = "Already active or not accessible in Jira")
    @ApiResponse(responseCode = "503", description = "Tracker unavailable")
    @PreAuthorize("hasRole('" + Roles.ADMIN + "')")
    public ResponseEntity<SiteProjectRow> activateProject(@Valid @RequestBody ActivateProjectRequest request) {
        ProjectActivationResult result = service.activateProject(request);
        HttpStatus status = result.created() ? HttpStatus.CREATED : HttpStatus.OK;
        return ResponseEntity.status(status).body(result.project());
    }

    @PostMapping("/{projectId}/deactivation")
    @Operation(
            operationId = "deactivateProject",
            summary = "Deactivate an Active Project while keeping its Solutions, members and settings (Admin only).")
    @ApiResponse(responseCode = "200", description = "Project deactivated")
    @ApiResponse(responseCode = "401", description = "Not signed in")
    @ApiResponse(responseCode = "403", description = "Not an Active Admin")
    @ApiResponse(responseCode = "404", description = "Project not found")
    @ApiResponse(responseCode = "409", description = "Project is not Active")
    @PreAuthorize("hasRole('" + Roles.ADMIN + "')")
    public ResponseEntity<SiteProjectRow> deactivateProject(@PathVariable UUID projectId) {
        return ResponseEntity.ok(service.deactivateProject(projectId));
    }
}
