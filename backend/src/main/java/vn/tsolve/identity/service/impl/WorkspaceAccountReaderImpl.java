package vn.tsolve.identity.service.impl;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import javax.sql.DataSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import vn.tsolve.identity.account.Account;
import vn.tsolve.identity.account.AccountRepository;
import vn.tsolve.identity.account.AccountRoleRepository;
import vn.tsolve.identity.account.AccountStatus;
import vn.tsolve.identity.dto.SignInActivity;
import vn.tsolve.identity.service.WorkspaceAccountReader;
import vn.tsolve.identity.signin.port.TenantScope;

@Service
public class WorkspaceAccountReaderImpl implements WorkspaceAccountReader {

    private final TenantScope tenantScope;
    private final AccountRepository accounts;
    private final AccountRoleRepository roles;

    public WorkspaceAccountReaderImpl(TenantScope tenantScope, AccountRepository accounts, DataSource dataSource) {
        this.tenantScope = tenantScope;
        this.accounts = accounts;
        this.roles = new AccountRoleRepository(new JdbcTemplate(dataSource));
    }

    @Override
    public long countActiveAccounts(UUID workspaceId) {
        return tenantScope.runIn(workspaceId, () -> accounts.countByStatus(AccountStatus.ACTIVE));
    }

    @Override
    public List<String> activeAdminEmails(UUID workspaceId) {
        return tenantScope.runIn(workspaceId, roles::findActiveAdminEmails);
    }

    @Override
    public Set<UUID> activeAdminIds(UUID workspaceId) {
        return tenantScope.runIn(workspaceId, () -> Set.copyOf(roles.findActiveAdminIds()));
    }

    @Override
    public boolean hasAdminSignedIn(UUID workspaceId) {
        return tenantScope.runIn(workspaceId, roles::hasAdminSignedIn);
    }

    @Override
    public String accountEmail(UUID workspaceId, UUID accountId) {
        return tenantScope.runIn(workspaceId, () -> accounts.findById(accountId)
                .map(Account::getEmail)
                .orElseThrow(() -> new IllegalStateException("Account not found")));
    }

    @Override
    public SignInActivity signInActivity(UUID workspaceId, Instant since) {
        return tenantScope.runIn(workspaceId, () -> {
            var summary = accounts.summarizeSignIns(since);
            return new SignInActivity(Optional.ofNullable(summary.getLastSignInAt()), summary.getSignedInSince());
        });
    }
}
