package vn.tsolve.project.dto;

import java.util.List;

/** {@code GET /api/v1/projects/jira-projects} (STORY-012): the Jira projects the Jira App can see, by key. */
public record JiraProjectListResponse(List<JiraProjectResponse> projects) {

    public JiraProjectListResponse {
        projects = List.copyOf(projects);
    }
}
