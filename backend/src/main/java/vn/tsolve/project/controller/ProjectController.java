package vn.tsolve.project.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import vn.tsolve.common.security.Roles;
import vn.tsolve.project.dto.CreateProjectRequest;
import vn.tsolve.project.dto.JiraProjectListResponse;
import vn.tsolve.project.dto.MyProjectRow;
import vn.tsolve.project.dto.ProjectConnectionTestRequest;
import vn.tsolve.project.dto.ProjectConnectionTestResponse;
import vn.tsolve.project.dto.ProjectResponse;
import vn.tsolve.project.dto.ProjectSaveResult;
import vn.tsolve.project.dto.ProjectSettingsRequest;
import vn.tsolve.project.dto.ProjectSettingsResponse;
import vn.tsolve.project.service.ProjectMemberService;
import vn.tsolve.project.service.ProjectService;
import vn.tsolve.project.service.ProjectSettingsService;

@RestController
@Tag(name = "projects")
@RequestMapping("/api/v1/projects")
public class ProjectController {
    private final ProjectService service;
    private final ProjectMemberService memberService;
    private final ProjectSettingsService settingsService;

    public ProjectController(
            ProjectService service, ProjectMemberService memberService, ProjectSettingsService settingsService) {
        this.service = service;
        this.memberService = memberService;
        this.settingsService = settingsService;
    }

    @PostMapping(path = "/connection-test", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(
            operationId = "testProjectConnection",
            summary = "Test a Jira project connection (Project Manager only).")
    @ApiResponse(responseCode = "400", description = "Invalid request")
    @ApiResponse(responseCode = "403", description = "Access denied")
    @ApiResponse(responseCode = "409", description = "Project unavailable or already linked")
    @ApiResponse(responseCode = "503", description = "Tracker unavailable")
    @PreAuthorize("hasRole('" + Roles.PROJECT_MANAGER + "')")
    public ResponseEntity<ProjectConnectionTestResponse> testConnection(
            @Valid @RequestBody ProjectConnectionTestRequest request) {
        return ResponseEntity.ok(service.testConnection(request));
    }

    @GetMapping
    @Operation(operationId = "listMyProjects", summary = "List Projects managed by the caller (Project Manager only).")
    @ApiResponse(responseCode = "403", description = "Access denied")
    @PreAuthorize("hasRole('" + Roles.PROJECT_MANAGER + "')")
    public ResponseEntity<List<MyProjectRow>> listMyProjects() {
        return ResponseEntity.ok(memberService.listMyProjects());
    }

    @GetMapping("/jira-projects")
    @Operation(
            operationId = "listJiraProjects",
            summary = "List the Jira projects the Workspace's Jira App can see (Project Manager only).")
    @ApiResponse(responseCode = "403", description = "Access denied")
    @ApiResponse(responseCode = "503", description = "Tracker unavailable")
    @PreAuthorize("hasRole('" + Roles.PROJECT_MANAGER + "')")
    public ResponseEntity<JiraProjectListResponse> listJiraProjects() {
        return ResponseEntity.ok(service.listJiraProjects());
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

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(operationId = "createProject", summary = "Add or reconnect a Project (Project Manager only).")
    @ApiResponse(responseCode = "400", description = "Invalid request")
    @ApiResponse(responseCode = "403", description = "Access denied")
    @ApiResponse(responseCode = "409", description = "Project unavailable or already linked")
    @ApiResponse(responseCode = "503", description = "Tracker unavailable")
    @PreAuthorize("hasRole('" + Roles.PROJECT_MANAGER + "')")
    public ResponseEntity<ProjectResponse> create(@Valid @RequestBody CreateProjectRequest request) {
        ProjectSaveResult saved = service.create(request);
        return ResponseEntity.status(saved.created() ? HttpStatus.CREATED : HttpStatus.OK)
                .body(saved.project());
    }
}
