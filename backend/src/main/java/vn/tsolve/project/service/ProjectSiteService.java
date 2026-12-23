package vn.tsolve.project.service;

import java.util.UUID;
import vn.tsolve.project.dto.ActivateProjectRequest;
import vn.tsolve.project.dto.ProjectActivationResult;
import vn.tsolve.project.dto.SiteProjectList;
import vn.tsolve.project.dto.SiteProjectRow;

/** Admin operations on the Workspace's Jira site projects (STORY-013, STORY-014, STORY-016). */
public interface ProjectSiteService {

    /** Lists every Jira project of the site with its T-Solve state, plus Active Projects missing from Jira. */
    SiteProjectList listSiteProjects();

    /** Activates a new Jira project or reactivates a Removed one (STORY-014). */
    ProjectActivationResult activateProject(ActivateProjectRequest request);

    /** Deactivates an Active Project while keeping its Solutions, members and settings (STORY-016). */
    SiteProjectRow deactivateProject(UUID projectId);
}
