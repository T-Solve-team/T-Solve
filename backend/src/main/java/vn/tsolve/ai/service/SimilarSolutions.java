package vn.tsolve.ai.service;

import java.util.Optional;
import java.util.UUID;
import vn.tsolve.ai.dto.SimilarSolution;
import vn.tsolve.ai.dto.SolutionContent;

public interface SimilarSolutions {
    /** The closest Solution to the content among the Published and Needs update Solutions the viewer may see. */
    Optional<SimilarSolution> closest(UUID viewerUserId, SolutionContent content);
}
