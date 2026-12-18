package vn.tsolve.knowledgegap.service;

import java.util.UUID;

/** Groups one stored Knowledge gap signal into an existing or new topic (STORY-002). */
public interface GapGroupingService {

    /** Absorbs floating-point rounding in {@code 1 - (a <=> b)} so pairs at the exact threshold still join (Edge 40). */
    double SIMILARITY_EPSILON = 1e-9;

    void group(UUID signalId);
}
