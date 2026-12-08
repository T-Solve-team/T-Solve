package vn.tsolve.ai.dto;

import java.util.UUID;

public record SimilarSolution(UUID solutionId, String title, double similarity) {}
