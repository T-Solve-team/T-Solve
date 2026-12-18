package vn.tsolve.identity.service.impl;

import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import vn.tsolve.identity.repository.UserListRepository;
import vn.tsolve.identity.service.DepartmentNames;
import vn.tsolve.identity.signin.port.TenantScope;

@Service
public class DepartmentNamesImpl implements DepartmentNames {

    private final TenantScope tenantScope;
    private final UserListRepository repository;

    public DepartmentNamesImpl(TenantScope tenantScope, UserListRepository repository) {
        this.tenantScope = tenantScope;
        this.repository = repository;
    }

    @Override
    public Map<UUID, String> names(Set<UUID> departmentIds) {
        // Require the Workspace before the repository opens its read-only transaction.
        tenantScope.currentWorkspaceId();
        if (departmentIds == null || departmentIds.isEmpty()) {
            return Map.of();
        }
        Set<UUID> nonNullIds = new LinkedHashSet<>();
        for (UUID id : departmentIds) {
            if (id != null) {
                nonNullIds.add(id);
            }
        }
        if (nonNullIds.isEmpty()) {
            return Map.of();
        }
        return repository.namesByPublicIds(nonNullIds);
    }
}
