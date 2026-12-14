package vn.tsolve.review.controller;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import vn.tsolve.common.security.JiraAppPrincipal;
import vn.tsolve.common.security.Roles;
import vn.tsolve.review.service.ReviewJiraAccess;
import vn.tsolve.ticket.dto.TicketReviewView.Feedback;
import vn.tsolve.ticket.dto.TicketReviewView.StatusFeedback;
import vn.tsolve.ticket.service.TicketReviewReadService;

@RestController
@RequestMapping("/api/v1/jira-app/issues/{issueKey}/review-feedback")
public class JiraReviewFeedbackController {

    private final TicketReviewReadService reads;
    private final Optional<ReviewJiraAccess> jiraAccess;

    public JiraReviewFeedbackController(TicketReviewReadService reads, Optional<ReviewJiraAccess> jiraAccess) {
        this.reads = reads;
        this.jiraAccess = jiraAccess;
    }

    @GetMapping
    @Operation(operationId = "getJiraReviewFeedback")
    @PreAuthorize("hasRole('" + Roles.JIRA_APP + "')")
    public FeedbackResponse feedback(
            @AuthenticationPrincipal JiraAppPrincipal caller,
            @PathVariable @Size(max = 50) @Pattern(regexp = "^[A-Z][A-Z0-9_]*-[1-9][0-9]*$") String issueKey) {
        if (caller == null || caller.accountId() == null || caller.accountId().isBlank()) {
            throw new AccessDeniedException("Verified Jira user required");
        }
        ReviewJiraAccess access =
                jiraAccess.orElseThrow(() -> new AccessDeniedException("Verified Jira access required"));
        return access.inWriterIssue(
                caller,
                issueKey,
                writer -> new FeedbackResponse(reads.jiraFeedback(writer.projectId(), writer.accountId(), issueKey)
                        .flatMap(feedback -> message(access, feedback, "MSG64", "comment"))
                        .or(() -> reads.jiraRejection(writer.projectId(), writer.accountId(), issueKey)
                                // REJECTED is a Jira App text, not an SRS message (AC-009.13).
                                .flatMap(rejection -> message(access, rejection, "REJECTED", "reason")))
                        // Any member also learns why the issue's ticket is not usable as it is (AC-009.13).
                        .or(() -> reads.jiraStatusFeedback(writer.projectId(), issueKey)
                                .flatMap(status -> statusMessage(access, status)))
                        .orElse(null)));
    }

    // No feedback when the reviewer has no name (BUG-135).
    private static Optional<Message> message(ReviewJiraAccess access, Feedback feedback, String code, String textKey) {
        return access.accountName(feedback.reviewerId())
                .filter(name -> !name.isBlank())
                .map(name -> new Message(code, Map.of("manager_name", name, textKey, feedback.comment())));
    }

    // No feedback without the reason of Needs update, or the name of whoever withdrew it; the panel then shows the
    // status alone (jira-app AC-008.15).
    private static Optional<Message> statusMessage(ReviewJiraAccess access, StatusFeedback status) {
        return switch (status.code()) {
            case "NEEDS_UPDATE" ->
                Optional.ofNullable(status.text())
                        .filter(text -> !text.isBlank())
                        .map(text -> new Message("NEEDS_UPDATE", Map.of("reason", text)));
            case "NEW_VERSION_OPEN" -> Optional.of(new Message("NEW_VERSION_OPEN", Map.of()));
            case "UNPUBLISHED" ->
                Optional.ofNullable(status.actorId())
                        .flatMap(access::accountName)
                        .filter(name -> !name.isBlank())
                        .map(name -> {
                            Map<String, String> params = new LinkedHashMap<>();
                            params.put("manager_name", name);
                            params.put(
                                    "reason",
                                    status.text() == null || status.text().isBlank() ? null : status.text());
                            return new Message("UNPUBLISHED", params);
                        });
            default -> Optional.empty();
        };
    }

    public record FeedbackResponse(Message feedback) {}

    public record Message(String code, Map<String, String> params) {}
}
