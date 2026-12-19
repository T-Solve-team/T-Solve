package vn.tsolve.project.dto;

import java.util.List;
import java.util.UUID;
import vn.tsolve.project.entity.ProjectStatus;

/** One row of a Project Manager's My Projects table (STORY-017, AC-017.1). */
public record MyProjectRow(
        UUID projectId,
        String jiraProjectKey,
        String departmentName,
        List<String> projectManagers,
        int resolverCount,
        ProjectStatus status,
        ProjectState state,
        WaitingReasonResponse waitingReason) {

    public MyProjectRow {
        projectManagers = projectManagers == null ? List.of() : List.copyOf(projectManagers);
    }
}
