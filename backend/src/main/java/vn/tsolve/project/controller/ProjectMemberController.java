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
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import vn.tsolve.common.security.Roles;
import vn.tsolve.project.dto.AddProjectMembersRequest;
import vn.tsolve.project.dto.MemberCandidateResponse;
import vn.tsolve.project.dto.ProjectMemberResponse;
import vn.tsolve.project.dto.ProjectSummaryResponse;
import vn.tsolve.project.service.ProjectMemberChangeService;
import vn.tsolve.project.service.ProjectMemberService;

@RestController
@Tag(name = "projects")
@RequestMapping("/api/v1/projects/{projectId}")
public class ProjectMemberController {
    private final ProjectMemberService service;
    private final ProjectMemberChangeService changes;

    public ProjectMemberController(ProjectMemberService service, ProjectMemberChangeService changes) {
        this.service = service;
        this.changes = changes;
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

    @GetMapping("/member-candidates")
    @Operation(operationId = "listMemberCandidates", summary = "People who can be added to a Project")
    @ApiResponse(responseCode = "400", description = "Unknown role or search text over 100 characters")
    @ApiResponse(responseCode = "403", description = "Not permitted for this Project or this role")
    @ApiResponse(responseCode = "404", description = "Unknown Project")
    @PreAuthorize("hasAnyRole('" + Roles.PROJECT_MANAGER + "', '" + Roles.ADMIN + "')")
    public ResponseEntity<List<MemberCandidateResponse>> listMemberCandidates(
            @PathVariable UUID projectId,
            @RequestParam ProjectMemberResponse.Role role,
            @RequestParam(required = false) String q) {
        return ResponseEntity.ok(changes.listCandidates(projectId, role, q));
    }

    @PostMapping(path = "/members", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(operationId = "addProjectMembers", summary = "Add people to a Project")
    @ApiResponse(responseCode = "400", description = "Invalid role or userIds")
    @ApiResponse(responseCode = "403", description = "Not permitted for this Project or this role")
    @ApiResponse(responseCode = "404", description = "Unknown Project")
    @ApiResponse(
            responseCode = "409",
            description = "MSG06: removed Project or not a candidate; MSG_NEW_PI_13: members come from Jira")
    @PreAuthorize("hasAnyRole('" + Roles.PROJECT_MANAGER + "', '" + Roles.ADMIN + "')")
    public ResponseEntity<List<ProjectMemberResponse>> addProjectMembers(
            @PathVariable UUID projectId, @Valid @RequestBody AddProjectMembersRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(changes.addMembers(projectId, request));
    }

    @DeleteMapping("/members/{userId}")
    @Operation(operationId = "removeProjectMember", summary = "Remove a member from a Project")
    @ApiResponse(responseCode = "403", description = "Not permitted for this Project or this role")
    @ApiResponse(responseCode = "404", description = "Unknown Project")
    @ApiResponse(
            responseCode = "409",
            description = "MSG06: removed Project or not a member; MSG_NEW_PI_12: the only Project Manager;"
                    + " MSG_NEW_PI_13: members come from Jira")
    @PreAuthorize("hasAnyRole('" + Roles.PROJECT_MANAGER + "', '" + Roles.ADMIN + "')")
    public ResponseEntity<List<ProjectMemberResponse>> removeProjectMember(
            @PathVariable UUID projectId, @PathVariable UUID userId) {
        return ResponseEntity.ok(changes.removeMember(projectId, userId));
    }
}
