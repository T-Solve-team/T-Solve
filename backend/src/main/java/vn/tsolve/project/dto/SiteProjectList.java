package vn.tsolve.project.dto;

import java.util.List;

/** Every Jira project of the Workspace's site and any Active Project missing from Jira (STORY-013). */
public record SiteProjectList(List<SiteProjectRow> projects, MembersSource membersSource) {
    public SiteProjectList {
        projects = projects == null ? List.of() : List.copyOf(projects);
    }
}
