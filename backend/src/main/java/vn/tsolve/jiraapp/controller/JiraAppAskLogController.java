package vn.tsolve.jiraapp.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import vn.tsolve.chatbot.answer.dto.AskLogEntry;
import vn.tsolve.common.security.JiraAppPrincipal;
import vn.tsolve.common.security.Roles;
import vn.tsolve.jiraapp.dto.ConversationIssuesRequest;
import vn.tsolve.jiraapp.service.JiraAppAskLogService;

@RestController
@Tag(name = "jira-app")
public class JiraAppAskLogController {

    private final JiraAppAskLogService askLogs;

    public JiraAppAskLogController(JiraAppAskLogService askLogs) {
        this.askLogs = askLogs;
    }

    @PostMapping("/api/v1/jira-app/questions/conversations/{conversationId}/issues")
    @PreAuthorize("hasRole('" + Roles.JIRA_APP + "')")
    @Operation(operationId = "linkAskConversationIssues", summary = "Links an Ask T-Solve conversation to its issues")
    @ApiResponse(responseCode = "400", description = "MSG06: no ids, more than 20, or an id that is not a number")
    @ApiResponse(responseCode = "403", description = "MSG124 or MSG08")
    public ResponseEntity<Void> linkAskConversationIssues(
            @AuthenticationPrincipal JiraAppPrincipal caller,
            @PathVariable UUID conversationId,
            @Valid @RequestBody ConversationIssuesRequest request) {
        askLogs.linkIssues(caller, conversationId, request.issueIds());
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/api/v1/jira-app/issues/{issueKey}/ask-log")
    @PreAuthorize("hasRole('" + Roles.JIRA_APP + "')")
    @Operation(operationId = "getIssueAskLog", summary = "The Ask T-Solve conversation the issue was created from")
    @ApiResponse(responseCode = "403", description = "MSG08: not a member of the issue's Project")
    @ApiResponse(responseCode = "404", description = "MSG04: the issue has no conversation log")
    public ResponseEntity<List<AskLogEntry>> getIssueAskLog(
            @AuthenticationPrincipal JiraAppPrincipal caller,
            @PathVariable @Size(max = 50) @Pattern(regexp = JiraAppSolutionController.ISSUE_KEY) String issueKey) {
        return ResponseEntity.ok(askLogs.logOf(caller, issueKey));
    }
}
