package vn.tsolve.integration;

import org.springframework.stereotype.Component;
import vn.tsolve.identity.service.JiraSync;
import vn.tsolve.project.service.JiraSyncRequests;

/**
 * Bridges project-integration's {@link JiraSyncRequests} port (AC-014.4; OD8-A) to identity's {@link JiraSync}, so
 * activating a Project queues a Jira user synchronisation run of the bound Workspace. A failure propagates; the caller
 * logs it with the Project id only (AC-014.5).
 */
@Component
public class ProjectJiraSyncRequestsAdapter implements JiraSyncRequests {

    private final JiraSync jiraSync;

    public ProjectJiraSyncRequestsAdapter(JiraSync jiraSync) {
        this.jiraSync = jiraSync;
    }

    @Override
    public void requestRun() {
        jiraSync.requestRun();
    }
}
