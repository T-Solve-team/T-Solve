package vn.tsolve.tracker.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import vn.tsolve.common.security.Roles;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.tracker.dto.ReassignRequest;
import vn.tsolve.tracker.service.IssueAssistActions;

@RestController
@RequestMapping("/api/v1/issue-assist")
@Tag(name = "issue-assist")
public class IssueAssistResolverController {

    static final String ISSUE_KEY_PATTERN = "^[A-Z][A-Z0-9_]+-[0-9]+$";

    private final IssueAssistActions actions;

    public IssueAssistResolverController(IssueAssistActions actions) {
        this.actions = actions;
    }

    @PutMapping(path = "/{issueKey}/resolver", consumes = MediaType.APPLICATION_JSON_VALUE)
    @PreAuthorize("hasRole('" + Roles.PROJECT_MANAGER + "')")
    @Operation(
            operationId = "reassignIssueResolver",
            summary = "Reassign the Issue's Resolver (Project Manager of the Project only)")
    @ApiResponse(responseCode = "400", description = "MSG01: missing resolverId; MSG06: invalid issueKey or body")
    @ApiResponse(responseCode = "401", description = "MSG07: authentication required")
    @ApiResponse(
            responseCode = "403",
            description = "MSG08: not a Project Manager of the Project or target not a Resolver")
    @ApiResponse(responseCode = "404", description = "MSG04: unknown issueKey")
    @ApiResponse(responseCode = "503", description = "MSG06: Jira unavailable")
    public ResponseEntity<Void> reassignResolver(
            @AuthenticationPrincipal TSolveUser user,
            @PathVariable @Pattern(regexp = ISSUE_KEY_PATTERN) String issueKey,
            @Valid @RequestBody ReassignRequest request) {
        actions.reassign(issueKey, user.id(), request.resolverId());
        return ResponseEntity.noContent().build();
    }
}
