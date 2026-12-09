package vn.tsolve.knowledgegap.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;

public record GapDepartmentResponse(
        @Schema(
                requiredMode = Schema.RequiredMode.REQUIRED,
                nullable = true,
                description = "Department public id; null for No Department.")
        UUID id,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name) {}
