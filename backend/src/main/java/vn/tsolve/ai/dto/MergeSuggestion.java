package vn.tsolve.ai.dto;

import java.util.UUID;

public record MergeSuggestion(UUID solutionId, String title, double similarity) {}
