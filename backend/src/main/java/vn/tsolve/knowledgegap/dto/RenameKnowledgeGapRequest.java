package vn.tsolve.knowledgegap.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

public record RenameKnowledgeGapRequest(
        @NotBlank @Schema(maxLength = 120) String title) {

    public RenameKnowledgeGapRequest {
        if (title != null) {
            title = title.strip();
        }
    }
}
