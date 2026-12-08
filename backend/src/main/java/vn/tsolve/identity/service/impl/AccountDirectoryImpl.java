package vn.tsolve.identity.service.impl;

import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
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
        return accounts.findById(accountId)
                .map(account -> new DirectoryAccount(
                        account.getId(),
                        account.getEmail(),
                        account.getFullName(),
                        account.getStatus() == AccountStatus.ACTIVE));
    }
}
