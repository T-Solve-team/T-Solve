package vn.tsolve.identity.service.impl;

import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import vn.tsolve.identity.dto.DirectoryAccount;
import vn.tsolve.identity.repository.AssignableAccountsRepository;
import vn.tsolve.identity.service.AssignableAccounts;
import vn.tsolve.identity.signin.port.TenantScope;

@Service
public class AssignableAccountsImpl implements AssignableAccounts {

    private final TenantScope tenantScope;
    private final AssignableAccountsRepository repository;

    public AssignableAccountsImpl(TenantScope tenantScope, AssignableAccountsRepository repository) {
        this.tenantScope = tenantScope;
        this.repository = repository;
    }

    @Override
    public List<DirectoryAccount> search(String q, int limit) {
        // Require the Workspace before the repository opens its read-only transaction.
        tenantScope.currentWorkspaceId();
        if (limit <= 0) {
            return List.of();
        }
        return repository.search(q == null ? "" : q, limit);
    }

    @Override
    public boolean isAssignable(UUID accountId) {
        // Require the Workspace before the repository opens its read-only transaction.
        tenantScope.currentWorkspaceId();
        if (accountId == null) {
            return false;
        }
        return repository.isAssignable(accountId);
    }
}
