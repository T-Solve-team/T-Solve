package vn.tsolve.project.service;

import java.util.Optional;
import java.util.UUID;
import vn.tsolve.project.dto.CreateProjectRequest;
import vn.tsolve.project.dto.JiraProjectListResponse;
import vn.tsolve.project.dto.ProjectConnectionTestRequest;
import vn.tsolve.project.dto.ProjectConnectionTestResponse;
import vn.tsolve.project.dto.ProjectListResponse;
import vn.tsolve.project.dto.ProjectSaveResult;

public interface ProjectService {

    /** Tests the Jira connection and prefills settings without persisting changes. */
    ProjectConnectionTestResponse testConnection(ProjectConnectionTestRequest request);

    /**
     * Saves a new Project, or reconnects the eligible Removed one, with its manager membership and audit entry in one
     * transaction, after a fresh Jira read.
     */
    ProjectSaveResult create(CreateProjectRequest request);

    /** The caller's own Department and all its Active and Removed Projects, by key, read only (STORY-007). */
    ProjectListResponse list();

    /**
     * The Jira projects the Workspace's Jira App can see, each with whether it is already in T-Solve for the caller
     * (STORY-012); no Department other than the caller's is named.
     */
    JiraProjectListResponse listJiraProjects();

    /** The public id of the ACTIVE Project linked to this Jira project key; empty when none is. */
    Optional<UUID> findActivePublicIdByJiraProjectKey(String jiraProjectKey);

    /** The Department's public id for the given Project public id, in the bound Workspace. */
    Optional<UUID> findDepartmentPublicId(UUID projectId);
}
