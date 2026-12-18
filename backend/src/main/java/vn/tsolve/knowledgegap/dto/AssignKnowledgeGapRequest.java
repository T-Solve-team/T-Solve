package vn.tsolve.knowledgegap.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import java.util.UUID;

public record AssignKnowledgeGapRequest(
        @NotNull UUID assigneeId,

        @NotNull @Schema(description = "yyyy-MM-dd, not before today in the Workspace's time zone.")
        LocalDate dueDate) {}
