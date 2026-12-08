package vn.tsolve.identity.account;

import java.util.UUID;
import org.springframework.stereotype.Service;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.platform.service.FirstAdminCreator;

@Service
public class AccountFirstAdminCreator implements FirstAdminCreator {

    private final TenantScope tenantScope;
    private final AccountRepository accounts;

    public AccountFirstAdminCreator(TenantScope tenantScope, AccountRepository accounts) {
        this.tenantScope = tenantScope;
        this.accounts = accounts;
    }

    /** Reads only; the messages carry no email and no id. Throws before answering when the scope or Account is wrong. */
    @Override
    public boolean hasSignedIn(UUID workspaceId, UUID accountId) {
        if (workspaceId == null || accountId == null) {
            throw new IllegalArgumentException("workspace and account are required");
        }
        // Throws when no Workspace is bound (before the repository opens its transaction).
        if (!workspaceId.equals(tenantScope.currentWorkspaceId())) {
            throw new IllegalStateException("the bound Workspace is not the requested one");
        }
        return accounts.findById(accountId)
                        .orElseThrow(() -> new IllegalStateException("no such Account in the Workspace"))
                        .getFirstSignInAt()
                != null;
    }
}
