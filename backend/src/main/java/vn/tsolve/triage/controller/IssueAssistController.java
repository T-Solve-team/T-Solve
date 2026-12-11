package vn.tsolve.triage.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import vn.tsolve.triage.dto.WrongMarkRequest;
import vn.tsolve.triage.service.WrongMarkService;

@RestController
@RequestMapping("/api/v1/issue-assist")
@Tag(name = "triage")
public class IssueAssistController {

    // Whether the caller is a Resolver of the issue's Project is a per-Project rule (T6), checked by the service.
    static final String SIGNED_IN = "isAuthenticated()";

    private final WrongMarkService wrongMarks;

    public IssueAssistController(WrongMarkService wrongMarks) {
        this.wrongMarks = wrongMarks;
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
