package vn.tsolve.review.service.impl;

import java.util.UUID;
import org.springframework.stereotype.Component;
import vn.tsolve.review.dto.ProjectThresholds;
import vn.tsolve.review.service.NeedsUpdateThresholds;

/** Stand-in (the only bean of this port; the real adapter replaces this class) until project-integration provides Project-level thresholds (AC-017.8). */
@Component
public class StandInNeedsUpdateThresholds implements NeedsUpdateThresholds {

    @Override
    public ProjectThresholds of(UUID projectId) {
        return ProjectThresholds.EMPTY;
    }
}
