package vn.tsolve.project.service;

import java.util.UUID;
import vn.tsolve.project.dto.ProjectSettingsRequest;
import vn.tsolve.project.dto.ProjectSettingsResponse;

/** Reads and updates a Project's Issue Assist settings (STORY-018 to STORY-021). */
public interface ProjectSettingsService {

    ProjectSettingsResponse getSettings(UUID projectId);

    ProjectSettingsResponse updateSettings(UUID projectId, ProjectSettingsRequest request);
}
