package vn.tsolve.project.dto;

import java.util.List;
import java.util.UUID;
import vn.tsolve.project.entity.ProjectStatus;

/** Project Detail header (STORY-001, AC-001.1). */
public record ProjectSummaryResponse(
        UUID id,
        String jiraProjectKey,
        String jiraProjectName,
        String departmentName,
        List<String> projectManagers,
        ProjectStatus status,
        ProjectState state,
        WaitingReasonResponse waitingReason,
        MembersSource membersSource) {

    public ProjectSummaryResponse {
        projectManagers = projectManagers == null ? List.of() : List.copyOf(projectManagers);
    }
}
