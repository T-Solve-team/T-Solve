package vn.tsolve.project.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import vn.tsolve.common.security.Roles;
import vn.tsolve.project.dto.MyProjectRow;
import vn.tsolve.project.dto.ProjectIssueTypeResponse;
import vn.tsolve.project.dto.ProjectSettingsRequest;
import vn.tsolve.project.dto.ProjectSettingsResponse;
import vn.tsolve.project.service.ProjectMemberService;
import vn.tsolve.project.service.ProjectSettingsService;

@RestController
@Tag(name = "projects")
@RequestMapping("/api/v1/projects")
public class ProjectController {
    private final ProjectMemberService memberService;
    private final ProjectSettingsService settingsService;

    public ProjectController(ProjectMemberService memberService, ProjectSettingsService settingsService) {
        this.memberService = memberService;
        this.settingsService = settingsService;
    }

    @GetMapping
    @Operation(operationId = "listMyProjects", summary = "List Projects managed by the caller (Project Manager only).")
    @ApiResponse(responseCode = "403", description = "Access denied")
    @PreAuthorize("hasRole('" + Roles.PROJECT_MANAGER + "')")
    public ResponseEntity<List<MyProjectRow>> listMyProjects() {
        return ResponseEntity.ok(memberService.listMyProjects());
    }

    @GetMapping("/{projectId}/settings")
    @Operation(
            operationId = "getProjectSettings",
            summary = "Read a Project's Issue Assist settings and Workspace defaults.")
    @ApiResponse(responseCode = "401", description = "Not signed in")
    @ApiResponse(responseCode = "403", description = "Not a Project Manager of this Project or an Active Admin")
    @ApiResponse(responseCode = "404", description = "Unknown Project")
    @PreAuthorize("hasAnyRole('" + Roles.PROJECT_MANAGER + "', '" + Roles.ADMIN + "')")
    public ResponseEntity<ProjectSettingsResponse> getProjectSettings(@PathVariable UUID projectId) {
        return ResponseEntity.ok(settingsService.getSettings(projectId));
    }

    @GetMapping("/{projectId}/issue-types")
    @Operation(
            operationId = "listProjectIssueTypes",
            summary = "List the Jira issue types Issue Assist can handle in a Project.")
    @ApiResponse(responseCode = "401", description = "Not signed in")
    @ApiResponse(responseCode = "403", description = "Not a Project Manager of this Project or an Active Admin")
    @ApiResponse(responseCode = "404", description = "Unknown Project")
    @ApiResponse(responseCode = "503", description = "Tracker unavailable")
    @PreAuthorize("hasAnyRole('" + Roles.PROJECT_MANAGER + "', '" + Roles.ADMIN + "')")
    public ResponseEntity<List<ProjectIssueTypeResponse>> listProjectIssueTypes(@PathVariable UUID projectId) {
        return ResponseEntity.ok(settingsService.listIssueTypes(projectId));
    }

    @PutMapping(path = "/{projectId}/settings", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(operationId = "updateProjectSettings", summary = "Update a Project's Issue Assist settings atomically.")
    @ApiResponse(responseCode = "400", description = "Invalid settings")
    @ApiResponse(responseCode = "401", description = "Not signed in")
    @ApiResponse(responseCode = "403", description = "Not a Project Manager of this Project or an Active Admin")
    @ApiResponse(responseCode = "404", description = "Unknown Project")
    @ApiResponse(responseCode = "409", description = "Project removed, or no Done status in Jira for auto-close")
    @ApiResponse(responseCode = "503", description = "Tracker unavailable")
    @PreAuthorize("hasAnyRole('" + Roles.PROJECT_MANAGER + "', '" + Roles.ADMIN + "')")
    public ResponseEntity<ProjectSettingsResponse> updateProjectSettings(
            @PathVariable UUID projectId, @RequestBody ProjectSettingsRequest request) {
        return ResponseEntity.ok(settingsService.updateSettings(projectId, request));
    }
}
