package vn.tsolve.identity.service.impl;

import java.util.UUID;
import org.springframework.stereotype.Service;
import vn.tsolve.identity.account.AccountRepository;
import vn.tsolve.identity.account.AccountStatus;
import vn.tsolve.identity.service.WorkspaceAccountReader;
import vn.tsolve.identity.signin.port.TenantScope;

@Service
public class WorkspaceAccountReaderImpl implements WorkspaceAccountReader {

    private final TenantScope tenantScope;
    private final AccountRepository accounts;

    public WorkspaceAccountReaderImpl(TenantScope tenantScope, AccountRepository accounts) {
        this.tenantScope = tenantScope;
        this.accounts = accounts;
    }

    @Override
    public long countActiveAccounts(UUID workspaceId) {
        return tenantScope.runIn(workspaceId, () -> accounts.countByStatus(AccountStatus.ACTIVE));
    }
}
