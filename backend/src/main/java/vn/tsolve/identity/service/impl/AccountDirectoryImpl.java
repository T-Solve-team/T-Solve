package vn.tsolve.identity.service.impl;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import vn.tsolve.identity.account.Account;
import vn.tsolve.identity.account.AccountRepository;
import vn.tsolve.identity.account.AccountStatus;
import vn.tsolve.identity.dto.DirectoryAccount;
import vn.tsolve.identity.service.AccountDirectory;
import vn.tsolve.identity.signin.port.TenantScope;

@Service
public class AccountDirectoryImpl implements AccountDirectory {
    private final TenantScope tenantScope;
    private final AccountRepository accounts;

    public AccountDirectoryImpl(TenantScope tenantScope, AccountRepository accounts) {
        this.tenantScope = tenantScope;
        this.accounts = accounts;
    }

    @Override
    public Optional<DirectoryAccount> findById(UUID accountId) {
        // Require the Workspace before the repository opens its read-only transaction.
        tenantScope.currentWorkspaceId();
        if (accountId == null) {
            return Optional.empty();
        }
        return accounts.findById(accountId).map(AccountDirectoryImpl::toDirectoryAccount);
    }

    @Override
    public Map<UUID, DirectoryAccount> findByIds(Collection<UUID> ids) {
        // Require the Workspace before the repository opens its read-only transaction.
        tenantScope.currentWorkspaceId();
        if (ids == null || ids.isEmpty()) {
            return Map.of();
        }
        Set<UUID> distinct = new LinkedHashSet<>();
        for (UUID id : ids) {
            if (id != null) {
                distinct.add(id);
            }
        }
        if (distinct.isEmpty()) {
            return Map.of();
        }
        Map<UUID, DirectoryAccount> byId = new LinkedHashMap<>();
        for (Account account : accounts.findAllById(distinct)) {
            byId.put(account.getId(), toDirectoryAccount(account));
        }
        return Map.copyOf(byId);
    }

    private static DirectoryAccount toDirectoryAccount(Account account) {
        return new DirectoryAccount(
                account.getId(),
                account.getEmail(),
                account.getFullName(),
                account.getStatus() == AccountStatus.ACTIVE);
    }
}
