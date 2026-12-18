package vn.tsolve.knowledgegap.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;
import vn.tsolve.knowledgegap.entity.GapLinkType;

public record KnowledgeGapLinkResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) GapLinkType type,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String title) {}
