package vn.tsolve.identity.service.impl;

import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import vn.tsolve.common.session.dto.ProjectRole;
import vn.tsolve.identity.repository.ProjectRolesRepository;
import vn.tsolve.identity.service.ProjectRoles;
import vn.tsolve.identity.signin.port.TenantScope;

@Service
public class ProjectRolesImpl implements ProjectRoles {
    private final TenantScope tenantScope;
    private final ProjectRolesRepository repository;

    public ProjectRolesImpl(TenantScope tenantScope, ProjectRolesRepository repository) {
        this.tenantScope = tenantScope;
        this.repository = repository;
    }

    @Override
    public Set<UUID> projectManagers(UUID projectId) {
        return findAccounts(projectId, ProjectRole.PROJECT_MANAGER);
    }

    @Override
    public Set<UUID> resolvers(UUID projectId) {
        return findAccounts(projectId, ProjectRole.MEMBER);
    }

    @Override
    public boolean isProjectManager(UUID accountId, UUID projectId) {
        return hasRole(accountId, projectId, ProjectRole.PROJECT_MANAGER);
    }

    @Override
    public boolean isResolver(UUID accountId, UUID projectId) {
        return hasRole(accountId, projectId, ProjectRole.MEMBER);
    }

    private Set<UUID> findAccounts(UUID projectId, ProjectRole role) {
        tenantScope.currentWorkspaceId();
        return projectId == null ? Set.of() : repository.findAccounts(projectId, role);
    }

    private boolean hasRole(UUID accountId, UUID projectId, ProjectRole role) {
        tenantScope.currentWorkspaceId();
        return accountId != null && projectId != null && repository.hasRole(accountId, projectId, role);
    }
}
