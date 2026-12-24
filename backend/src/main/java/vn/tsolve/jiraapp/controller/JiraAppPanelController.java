package vn.tsolve.jiraapp.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import vn.tsolve.common.security.JiraAppPrincipal;
import vn.tsolve.common.security.Roles;
import vn.tsolve.jiraapp.dto.DuplicateDecisionRequest;
import vn.tsolve.jiraapp.dto.IssuePanelResponse;
import vn.tsolve.jiraapp.dto.SuggestionAnswerRequest;
import vn.tsolve.jiraapp.dto.SuggestionAnswerResponse;
import vn.tsolve.jiraapp.service.JiraAppSolutionService;
import vn.tsolve.tracker.dto.AnswerKind;

@RestController
@Tag(name = "jira-app")
public class JiraAppPanelController {

    private final JiraAppSolutionService solutions;

    public JiraAppPanelController(JiraAppSolutionService solutions) {
        this.solutions = solutions;
    }

    @GetMapping("/api/v1/jira-app/issues/{issueKey}/panel")
    @PreAuthorize("hasRole('" + Roles.JIRA_APP + "')")
    @Operation(operationId = "getIssuePanel", summary = "What the Issue Panel shows for the issue and the viewer")
    @ApiResponse(responseCode = "400", description = "Invalid issue key")
    @ApiResponse(responseCode = "403", description = "MSG08: no registered Workspace for the site, or no Jira user")
    @ApiResponse(responseCode = "503", description = "MSG06: the Forge token could not be checked")
    public ResponseEntity<IssuePanelResponse> getIssuePanel(
            @AuthenticationPrincipal JiraAppPrincipal caller,
            @PathVariable @Size(max = 50) @Pattern(regexp = JiraAppSolutionController.ISSUE_KEY) String issueKey) {
        return ResponseEntity.ok(solutions.panel(caller, issueKey));
    }

    @PostMapping("/api/v1/jira-app/issues/{issueKey}/suggestion-answer")
    @PreAuthorize("hasRole('" + Roles.JIRA_APP + "')")
    @Operation(operationId = "answerSuggestion", summary = "Record the Reporter's answer to the Automatic comment")
    @ApiResponse(responseCode = "400", description = "Invalid issue key or answer")
    @ApiResponse(responseCode = "403", description = "MSG08: unregistered site, missing principal or not the Reporter")
    @ApiResponse(responseCode = "409", description = "MSG06: suggestion unavailable or already answered")
    @ApiResponse(responseCode = "503", description = "MSG06: Forge token verification or Jira read unavailable")
    public ResponseEntity<SuggestionAnswerResponse> answerSuggestion(
            @AuthenticationPrincipal JiraAppPrincipal caller,
            @PathVariable @Size(max = 50) @Pattern(regexp = JiraAppSolutionController.ISSUE_KEY) String issueKey,
            @Valid @RequestBody SuggestionAnswerRequest request) {
        return ResponseEntity.ok(solutions.answerSuggestion(caller, issueKey, AnswerKind.valueOf(request.answer())));
    }

    @PostMapping("/api/v1/jira-app/issues/{issueKey}/duplicate")
    @PreAuthorize("hasRole('" + Roles.JIRA_APP + "')")
    @Operation(operationId = "decideIssueDuplicate", summary = "Confirm or dismiss the issue's Possible duplicate")
    @ApiResponse(responseCode = "204", description = "Decided")
    @ApiResponse(responseCode = "400", description = "Invalid issue key or decision")
    @ApiResponse(responseCode = "403", description = "MSG08: unregistered site or not a Resolver of the Project")
    @ApiResponse(responseCode = "404", description = "MSG04: no Issue Assist result")
    @ApiResponse(responseCode = "409", description = "MSG06: no open Possible duplicate")
    @ApiResponse(responseCode = "502", description = "MSG06: Jira refused or did not answer")
    @ApiResponse(responseCode = "503", description = "MSG06: the Forge token could not be checked")
    public ResponseEntity<Void> decideIssueDuplicate(
            @AuthenticationPrincipal JiraAppPrincipal caller,
            @PathVariable @Size(max = 50) @Pattern(regexp = JiraAppSolutionController.ISSUE_KEY) String issueKey,
            @Valid @RequestBody DuplicateDecisionRequest request) {
        solutions.decideDuplicate(caller, issueKey, request.decision());
        return ResponseEntity.noContent().build();
    }
}
