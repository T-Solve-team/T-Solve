package vn.tsolve.identity.service.impl;

import java.util.UUID;
import org.springframework.stereotype.Service;
import vn.tsolve.identity.account.AccountRepository;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.platform.service.AccountEmailLookup;

/** Reads an Account's email for the first-Admin invitation job (AC-010.11). Reads only; logs nothing. */
@Service
public class AccountEmailLookupImpl implements AccountEmailLookup {

    private final TenantScope tenantScope;
    private final AccountRepository accounts;

    public AccountEmailLookupImpl(TenantScope tenantScope, AccountRepository accounts) {
        this.tenantScope = tenantScope;
        this.accounts = accounts;
    }

    /** Any status counts; the messages carry no email, name or id. Throws before reading when the scope is wrong. */
    @Override
    public String emailOf(UUID workspaceId, UUID accountId) {
        if (workspaceId == null || accountId == null) {
            throw new IllegalArgumentException("workspace and account are required");
        }
        // Throws when no Workspace is bound (before the repository opens its transaction).
        if (!workspaceId.equals(tenantScope.currentWorkspaceId())) {
            throw new IllegalStateException("the bound Workspace is not the requested one");
        }
        return accounts.findById(accountId)
                .orElseThrow(() -> new IllegalStateException("no such Account in the Workspace"))
                .getEmail();
    }
}
