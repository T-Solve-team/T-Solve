package vn.tsolve.knowledgegap.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import vn.tsolve.knowledgegap.entity.GapStatus;

public record KnowledgeGapResponse(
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

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean overdue) {}
