package vn.tsolve.knowledgegap.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RenameKnowledgeGapRequest(
        @NotBlank @Size(max = 120) String title) {

    public RenameKnowledgeGapRequest {
        if (title != null) {
            title = title.strip();
        }
    }
}
