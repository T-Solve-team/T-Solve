package vn.tsolve.tracker.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import vn.tsolve.tracker.dto.IssueAnswerPreview;
import vn.tsolve.tracker.dto.IssueAnswerReason;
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

    @GetMapping(path = "/{token}", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(operationId = "getIssueAnswer", summary = "Shows what an answer link stands for, recording nothing")
    @ApiResponse(responseCode = "404", description = "MSG06: unknown, malformed or other Workspace's token")
    public ResponseEntity<IssueAnswerPreview> preview(@PathVariable String token) {
        return ResponseEntity.ok(answers.preview(token));
    }

    @PostMapping(path = "/{token}", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(operationId = "answerIssue", summary = "Records the answer the Reporter confirms")
    @ApiResponse(responseCode = "200", description = "The answer, recorded now or earlier (AC-017.4)")
    @ApiResponse(responseCode = "404", description = "MSG06: unknown, malformed or other Workspace's token")
    @ApiResponse(responseCode = "503", description = "MSG06: Jira could not be read, nothing recorded")
    public IssueAnswerView answer(@PathVariable String token) {
        return answers.answer(token);
    }

    @PostMapping(path = "/{token}/reason", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "addIssueAnswerReason", summary = "Adds the Reporter's one-line Not solved reason")
    @ApiResponse(responseCode = "204", description = "The reason is on the timeline and posted on the Issue")
    @ApiResponse(responseCode = "400", description = "MSG01: empty reason; MSG02: over 500 characters")
    @ApiResponse(responseCode = "404", description = "MSG06: unknown, malformed or other Workspace's token")
    @ApiResponse(responseCode = "409", description = "MSG06: a Solved or unanswered token, or a second reason")
    public void reason(@PathVariable String token, @RequestBody IssueAnswerReason reason) {
        answers.reason(token, reason.text());
    }
}
