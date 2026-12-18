package vn.tsolve.knowledgegap.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import vn.tsolve.knowledgegap.entity.GapSignalKind;

public record KnowledgeGapExampleResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String text,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) GapSignalKind kind,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Instant occurredAt,

        @Schema(
                requiredMode = Schema.RequiredMode.REQUIRED,
                nullable = true,
                description = "The Jira issue key of an ISSUE example; null otherwise.")
        String issueKey) {}
