package vn.tsolve.project.service;

import java.util.Optional;
import java.util.UUID;

public interface ProjectService {

    /** The public id of the ACTIVE Project linked to this Jira project key; empty when none is. */
    Optional<UUID> findActivePublicIdByJiraProjectKey(String jiraProjectKey);

    /** The Department's public id for the given Project public id, in the bound Workspace. */
    Optional<UUID> findDepartmentPublicId(UUID projectId);
}
