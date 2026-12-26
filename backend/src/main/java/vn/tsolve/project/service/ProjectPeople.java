package vn.tsolve.project.service;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import vn.tsolve.project.dto.OwnProject;
import vn.tsolve.project.dto.PersonDepartment;

/** Project-integration port for a Project's people and their Active Departments (design W2). */
public interface ProjectPeople {
    /** Active Project Manager account ids of the Project in the bound Workspace (AC-015.2, AC-015.5, AC-015.6). */
    Set<UUID> projectManagers(UUID projectId);

    /** Active Resolver account ids of the Project in the bound Workspace (AC-020.1, AC-020.2, AC-020.5, AC-022.3). */
    Set<UUID> resolvers(UUID projectId);

    /** Whether the account is an Active Project Manager of the Project in the bound Workspace (AC-001.3). */
    boolean isProjectManager(UUID accountId, UUID projectId);

    /**
     * Full name and Active Department of the account, or empty when no account has the id (AC-015.2, AC-015.6). An
     * inactive or missing Department yields {@code null} department fields.
     */
    Optional<PersonDepartment> departmentOf(UUID accountId);

    /** The Active Projects where the account is an Active Resolver or Project Manager, by key (tracker STORY-024). */
    List<OwnProject> ownProjects(UUID accountId);
}
