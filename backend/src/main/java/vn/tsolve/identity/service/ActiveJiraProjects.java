package vn.tsolve.identity.service;

import java.util.List;
import vn.tsolve.identity.dto.ActiveJiraProject;

public interface ActiveJiraProjects {
    /** Returns Active Projects from the bound Workspace database. */
    List<ActiveJiraProject> listActiveProjects();
}
