package vn.tsolve.jiraapp.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import vn.tsolve.common.security.JiraAppPrincipal;
import vn.tsolve.common.security.Roles;
import vn.tsolve.jiraapp.dto.SolutionCheckJob;
import vn.tsolve.jiraapp.dto.SolutionCheckJobResult;
import vn.tsolve.jiraapp.dto.SolutionCheckRequest;
import vn.tsolve.jiraapp.dto.SolutionUseRequest;
import vn.tsolve.jiraapp.service.SolutionCheckService;

@RestController
@RequestMapping("/api/v1/jira-app")
@Tag(name = "jira-app")
public class JiraAppSolutionCheckController {

    private final SolutionCheckService checks;

    public JiraAppSolutionCheckController(SolutionCheckService checks) {
        this.checks = checks;
    }

    @PostMapping("/issues/{issueKey}/solution-checks")
    @PreAuthorize("hasRole('" + Roles.JIRA_APP + "')")
    @Operation(operationId = "checkSolution", summary = "Look for a close Solution and sensitive text before Finish")
    @ApiResponse(responseCode = "400", description = "Invalid issue key or body")
    @ApiResponse(responseCode = "403", description = "MSG62 or MSG08")
    @ApiResponse(responseCode = "503", description = "MSG06: the pool is full, or the token could not be checked")
    public ResponseEntity<SolutionCheckJob> checkSolution(
            @AuthenticationPrincipal JiraAppPrincipal caller,
            @PathVariable @Size(max = 50) @Pattern(regexp = JiraAppSolutionController.ISSUE_KEY) String issueKey,
            @Valid @RequestBody SolutionCheckRequest request) {
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(checks.start(caller, issueKey, request));
    }

    @GetMapping("/solution-checks/{jobId}")
    @PreAuthorize("hasRole('" + Roles.JIRA_APP + "')")
    @Operation(operationId = "getSolutionCheckJob", summary = "Read the viewer's check job")
    @ApiResponse(responseCode = "404", description = "MSG06: unknown, expired or another viewer's job")
    @ApiResponse(responseCode = "503", description = "MSG06")
    public ResponseEntity<SolutionCheckJobResult> getSolutionCheckJob(
            @AuthenticationPrincipal JiraAppPrincipal caller, @PathVariable UUID jobId) {
        return ResponseEntity.ok(checks.result(caller, jobId));
    }

    @PostMapping("/issues/{issueKey}/solution-use")
    @PreAuthorize("hasRole('" + Roles.JIRA_APP + "')")
    @Operation(operationId = "useExistingSolution", summary = "Record that an existing Solution solved the issue")
    @ApiResponse(responseCode = "400", description = "Invalid issue key or body")
    @ApiResponse(responseCode = "403", description = "MSG62 or MSG08")
    @ApiResponse(responseCode = "404", description = "MSG04: no such Solution")
    @ApiResponse(responseCode = "409", description = "MSG06: no longer usable; MSG31: the issue already has a ticket")
    @ApiResponse(responseCode = "503", description = "MSG06: the Forge token could not be checked")
    public ResponseEntity<Void> useExistingSolution(
            @AuthenticationPrincipal JiraAppPrincipal caller,
            @PathVariable @Size(max = 50) @Pattern(regexp = JiraAppSolutionController.ISSUE_KEY) String issueKey,
            @Valid @RequestBody SolutionUseRequest request) {
        checks.useExisting(caller, issueKey, request.solutionId());
        return ResponseEntity.noContent().build();
    }
}
