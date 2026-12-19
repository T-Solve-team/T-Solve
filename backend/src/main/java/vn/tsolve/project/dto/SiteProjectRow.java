package vn.tsolve.project.dto;

import java.util.List;
import java.util.UUID;

/** One row of the Admin's Jira Integration site projects table (STORY-013, AC-013.1 to AC-013.3). */
public record SiteProjectRow(
        String jiraProjectKey,
        String name,
        String categoryName,
        State state,
        boolean notInJira,
        UUID projectId,
        String departmentName,
        List<String> projectManagers,
        WaitingReasonResponse waitingReason) {

    public SiteProjectRow {
        projectManagers = projectManagers == null ? List.of() : List.copyOf(projectManagers);
    }

    public enum State {
        NOT_IN_TSOLVE,
        ACTIVE,
        WAITING_TO_COMPLETE,
        REMOVED
    }
}
