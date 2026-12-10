package vn.tsolve.knowledgegap.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import vn.tsolve.knowledgegap.entity.GapStatus;

public record KnowledgeGapDetailResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String title,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true, description = "Null = No Department.")
        GapDepartmentResponse department,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) GapStatus status,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean reopened,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int signalCount,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int signalCountLast30Days,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Instant lastSignalAt,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true)
        GapPersonResponse assignee,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true)
        LocalDate dueDate,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean overdue,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Instant createdAt,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, description = "The 5 newest examples.")
        List<KnowledgeGapExampleResponse> examples,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true)
        Instant closedAt,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true, description = "Full name, else email.")
        String closedBy,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true)
        KnowledgeGapLinkResponse link,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true)
        Instant reopenedAt,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true)
        KnowledgeGapLinkResponse previousLink) {

    public KnowledgeGapDetailResponse {
        examples = examples == null ? List.of() : List.copyOf(examples);
    }
}
