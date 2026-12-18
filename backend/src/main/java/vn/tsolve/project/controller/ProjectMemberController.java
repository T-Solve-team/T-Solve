package vn.tsolve.project.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import vn.tsolve.common.security.Roles;
import vn.tsolve.project.dto.ProjectMemberResponse;
import vn.tsolve.project.dto.ProjectSummaryResponse;
import vn.tsolve.project.service.ProjectMemberService;

@RestController
@Tag(name = "projects")
@RequestMapping("/api/v1/projects/{projectId}")
public class ProjectMemberController {
    private final ProjectMemberService service;

    public ProjectMemberController(ProjectMemberService service) {
        this.service = service;
    }

    @GetMapping
    @Operation(operationId = "getProject", summary = "Project Detail header")
    @ApiResponse(responseCode = "403", description = "Not a Project Manager of this Project or an Active Admin")
    @ApiResponse(responseCode = "404", description = "Unknown Project")
    @PreAuthorize("hasAnyRole('" + Roles.PROJECT_MANAGER + "', '" + Roles.ADMIN + "')")
    public ResponseEntity<ProjectSummaryResponse> getProject(@PathVariable UUID projectId) {
        return ResponseEntity.ok(service.getProject(projectId));
    }

    @GetMapping("/members")
    @Operation(operationId = "listProjectMembers", summary = "Members of a Project")
    @ApiResponse(responseCode = "403", description = "Not a Project Manager of this Project or an Active Admin")
    @ApiResponse(responseCode = "404", description = "Unknown Project")
    @PreAuthorize("hasAnyRole('" + Roles.PROJECT_MANAGER + "', '" + Roles.ADMIN + "')")
    public ResponseEntity<List<ProjectMemberResponse>> listProjectMembers(@PathVariable UUID projectId) {
        return ResponseEntity.ok(service.listMembers(projectId));
    }
}
