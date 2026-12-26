package vn.tsolve.identity.service.impl;

import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.tsolve.common.session.dto.ProjectRole;
import vn.tsolve.identity.dto.ProjectMemberCandidate;
import vn.tsolve.identity.exception.NotProjectMemberCandidateException;
import vn.tsolve.identity.exception.NotProjectMemberException;
import vn.tsolve.identity.exception.OnlyProjectManagerException;
import vn.tsolve.identity.exception.ProjectMembersFromJiraException;
import vn.tsolve.identity.repository.ProjectHandoverRepository;
import vn.tsolve.identity.repository.ProjectMembersRepository;
import vn.tsolve.identity.repository.UserRoleUpdateRepository;
import vn.tsolve.identity.service.ProjectMembers;
import vn.tsolve.identity.signin.port.TenantScope;

@Service
public class ProjectMembersImpl implements ProjectMembers {
    private final TenantScope scope;
    private final ProjectMembersRepository repository;
    private final UserRoleUpdateRepository updates;
    private final ProjectHandoverRepository handovers;

    public ProjectMembersImpl(
            TenantScope scope,
            ProjectMembersRepository repository,
            UserRoleUpdateRepository updates,
            ProjectHandoverRepository handovers) {
        this.scope = scope;
        this.repository = repository;
        this.updates = updates;
        this.handovers = handovers;
    }

    @Override
    @Transactional(readOnly = true)
    public boolean fromJira() {
        scope.currentWorkspaceId();
        return repository.hasRoleMapping();
    }

    @Override
    @Transactional(readOnly = true)
    public List<ProjectMemberCandidate> candidates(UUID projectId, ProjectRole role, String q, int limit) {
        scope.currentWorkspaceId();
        return repository.candidates(projectId, role, q == null ? "" : q.strip(), limit);
    }

    @Override
    @Transactional
    public void add(UUID projectId, ProjectRole role, Collection<UUID> accountIds) {
        lockAndRequireChosenInTSolve();
        Set<UUID> accounts = Set.copyOf(accountIds);
        if (accounts.isEmpty() || repository.countCandidates(projectId, role, accounts) != accounts.size()) {
            throw new NotProjectMemberCandidateException();
        }
        repository.insert(projectId, role, accounts);
        repository.deriveRoles(accounts);
    }

    @Override
    @Transactional
    public ProjectRole remove(UUID projectId, UUID accountId) {
        lockAndRequireChosenInTSolve();
        ProjectRole role = repository.roleOf(projectId, accountId).orElseThrow(NotProjectMemberException::new);
        if (role == ProjectRole.PROJECT_MANAGER) {
            if (repository.isOnlyActiveManager(projectId, accountId)) {
                throw new OnlyProjectManagerException();
            }
            // Delivered by the next synchronisation run, as when Jira removes a Project Manager (AC-017.6).
            handovers.add(projectId, accountId, UUID.randomUUID());
        }
        repository.delete(projectId, accountId);
        repository.deriveRoles(Set.of(accountId));
        return role;
    }

    /** The lock of role updates, the synchronisation and a saved Jira mapping comes before every check (AC-017.3). */
    private void lockAndRequireChosenInTSolve() {
        scope.currentWorkspaceId();
        updates.serializeUpdates();
        if (repository.hasRoleMapping()) {
            throw new ProjectMembersFromJiraException();
        }
    }
}
