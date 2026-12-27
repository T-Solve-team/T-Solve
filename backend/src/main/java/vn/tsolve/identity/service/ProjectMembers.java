package vn.tsolve.identity.service;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import vn.tsolve.common.session.dto.ProjectRole;
import vn.tsolve.identity.dto.ProjectMemberCandidate;
import vn.tsolve.identity.exception.NotProjectMemberCandidateException;
import vn.tsolve.identity.exception.NotProjectMemberException;
import vn.tsolve.identity.exception.OnlyProjectManagerException;
import vn.tsolve.identity.exception.ProjectMembersFromJiraException;

/**
 * The members of a Project chosen in T-Solve, for {@code project} (STORY-017, decision ID20). Every method works in the
 * Workspace bound by {@code TenantScope}; the writes join the caller's transaction.
 */
public interface ProjectMembers {

    /** Whether the members come from Jira: the stored mapping holds at least one Jira project role (AC-017.1). */
    boolean fromJira();

    /**
     * Active Accounts that are not members of the Project — for {@code MEMBER} only those linked to a Jira account —
     * whose full name or email contains {@code q} literally, ignoring case; by full name, without a name last (AC-017.2).
     */
    List<ProjectMemberCandidate> candidates(UUID projectId, ProjectRole role, String q, int limit);

    /**
     * Adds every Account with the role, or none of them (AC-017.3, AC-017.4, AC-017.5).
     *
     * @throws ProjectMembersFromJiraException when a Jira project role is mapped
     * @throws NotProjectMemberCandidateException when an Account is not a candidate for the role
     */
    void add(UUID projectId, ProjectRole role, Collection<UUID> accountIds);

    /**
     * Removes the member and answers the role it had (AC-017.3 to AC-017.6).
     *
     * @throws ProjectMembersFromJiraException when a Jira project role is mapped
     * @throws NotProjectMemberException when the Account is not a member of the Project
     * @throws OnlyProjectManagerException when it is the only Active Project Manager of the Project
     */
    ProjectRole remove(UUID projectId, UUID accountId);
}
