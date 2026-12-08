package vn.tsolve.review.service;

import java.util.UUID;
import vn.tsolve.review.dto.ProjectThresholds;

/** Per-Project Needs update thresholds, provided by project-integration (STORY-017, D-R3). */
public interface NeedsUpdateThresholds {

    ProjectThresholds of(UUID projectId);
}
