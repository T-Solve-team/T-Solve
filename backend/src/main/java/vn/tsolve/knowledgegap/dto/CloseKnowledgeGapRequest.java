package vn.tsolve.knowledgegap.dto;

import jakarta.validation.constraints.NotNull;
import java.util.UUID;
import vn.tsolve.knowledgegap.entity.GapLinkType;

public record CloseKnowledgeGapRequest(
        @NotNull GapLinkType linkType, @NotNull UUID linkId) {}
