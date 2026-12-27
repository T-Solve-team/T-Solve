package vn.tsolve.ticket.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

/** A Jira comment as it was at pull time, as plain text; author null when Jira gives none. */
@Schema(name = "IssueComment")
public record IssueCommentResponse(String author, Instant created, String body) {}
