package vn.tsolve.project.service;

import java.util.List;
import java.util.UUID;
import vn.tsolve.project.dto.ProjectIssueTypeResponse;
import vn.tsolve.project.dto.ProjectSettingsRequest;
import vn.tsolve.project.dto.ProjectSettingsResponse;

/** Reads and updates a Project's Issue Assist settings (STORY-018 to STORY-021, STORY-024). */
public interface ProjectSettingsService {

    ProjectSettingsResponse getSettings(UUID projectId);

    ProjectSettingsResponse updateSettings(UUID projectId, ProjectSettingsRequest request);

    /** The Jira project's issue types in Jira's order, read live (AC-024.1, AC-024.2). */
    List<ProjectIssueTypeResponse> listIssueTypes(UUID projectId);
}
