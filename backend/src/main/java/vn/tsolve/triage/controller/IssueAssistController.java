package vn.tsolve.triage.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.triage.dto.IssueAssistDecision;
import vn.tsolve.triage.dto.IssueAssistDetail;
import vn.tsolve.triage.dto.IssueAssistPage;
import vn.tsolve.triage.dto.IssueAssistQuery;
import vn.tsolve.triage.dto.WrongMarkRequest;
import vn.tsolve.triage.service.IssueAssistService;
import vn.tsolve.triage.service.WrongMarkService;

@RestController
@RequestMapping("/api/v1/issue-assist")
@Tag(name = "triage")
public class IssueAssistController {

    // Whether the caller is a Resolver of the issue's Project is a per-Project rule (T6), checked by the service.
    static final String SIGNED_IN = "isAuthenticated()";

    private final WrongMarkService wrongMarks;
    private final IssueAssistService issueAssist;

    public IssueAssistController(WrongMarkService wrongMarks, IssueAssistService issueAssist) {
        this.wrongMarks = wrongMarks;
        this.issueAssist = issueAssist;
    }

    @GetMapping
    @PreAuthorize(SIGNED_IN)
    @Operation(operationId = "listIssueAssist", summary = "Lists Issue Assist results visible to the caller")
    @ApiResponse(responseCode = "400", description = "MSG06 or MSG39")
    @ApiResponse(responseCode = "401", description = "MSG07")
    @ApiResponse(responseCode = "403", description = "MSG08")
    public IssueAssistPage listIssueAssist(
            @RequestParam(required = false) String outcome,
            @RequestParam(required = false) String classification,
            @RequestParam(required = false) String projectId,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(required = false) String page,
            @RequestParam(required = false) String size,
            @AuthenticationPrincipal TSolveUser user) {
        return new IssueAssistPage(
                issueAssist.list(user, new IssueAssistQuery(outcome, classification, projectId, from, to, page, size)));
    }

    @GetMapping("/{issueKey}")
    @PreAuthorize(SIGNED_IN)
    @Operation(operationId = "getIssueAssist", summary = "Gets a visible Issue Assist result")
    @ApiResponse(responseCode = "401", description = "MSG07")
    @ApiResponse(responseCode = "404", description = "MSG04")
    public IssueAssistDetail getIssueAssist(@PathVariable String issueKey, @AuthenticationPrincipal TSolveUser user) {
        return issueAssist.detail(user, issueKey);
    }

    @PostMapping("/{issueKey}/duplicate")
    @PreAuthorize(SIGNED_IN)
    @Operation(operationId = "decideDuplicate", summary = "Confirms or dismisses a Possible duplicate")
    @ApiResponse(responseCode = "400", description = "MSG06")
    @ApiResponse(responseCode = "401", description = "MSG07")
    @ApiResponse(responseCode = "403", description = "MSG08")
    @ApiResponse(responseCode = "404", description = "MSG04")
    @ApiResponse(responseCode = "409", description = "MSG06")
    @ApiResponse(responseCode = "502", description = "MSG06")
    public ResponseEntity<Void> decideDuplicate(
            @PathVariable String issueKey,
            @RequestBody IssueAssistDecision request,
            @AuthenticationPrincipal TSolveUser user) {
        issueAssist.decideDuplicate(user, issueKey, request);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{issueKey}/wrong-mark")
    @PreAuthorize(SIGNED_IN)
    @Operation(operationId = "markSuggestionWrong", summary = "Marks the suggestion of an issue wrong")
    @ApiResponse(responseCode = "400", description = "MSG01 or MSG02")
    @ApiResponse(responseCode = "403", description = "MSG08")
    @ApiResponse(responseCode = "404", description = "MSG04")
    @ApiResponse(responseCode = "409", description = "MSG06")
    public ResponseEntity<Void> markSuggestionWrong(
            @PathVariable String issueKey, @RequestBody WrongMarkRequest request, Authentication user) {
        wrongMarks.mark(user.getName(), issueKey, request);
        return ResponseEntity.status(HttpStatus.CREATED).build();
    }
}
