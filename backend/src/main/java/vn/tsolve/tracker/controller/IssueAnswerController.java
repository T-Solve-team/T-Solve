package vn.tsolve.tracker.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import vn.tsolve.tracker.dto.IssueAnswerView;
import vn.tsolve.tracker.service.IssueAnswerService;

/**
 * The public answer page's API (STORY-017): no sign-in and no CSRF token (SecurityConfig permits exactly these
 * paths); the Workspace comes from the site host. The token is a path segment, never a query (edge row 113).
 */
@RestController
@RequestMapping("/api/v1/issue-answers")
@Tag(name = "issue-assist")
public class IssueAnswerController {

    private final IssueAnswerService answers;

    public IssueAnswerController(IssueAnswerService answers) {
        this.answers = answers;
    }

    @PostMapping(path = "/{token}", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(operationId = "answerIssue", summary = "Records the Reporter's answer as the answer page opens")
    @ApiResponse(responseCode = "200", description = "The answer, recorded now or earlier (AC-017.4)")
    @ApiResponse(responseCode = "404", description = "MSG06: unknown, malformed or other Workspace's token")
    @ApiResponse(responseCode = "503", description = "MSG06: Jira could not be read, nothing recorded")
    public IssueAnswerView answer(@PathVariable String token) {
        return answers.answer(token);
    }
}
