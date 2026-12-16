package vn.tsolve.identity.account;

import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.tsolve.common.exception.BusinessRuleException;
import vn.tsolve.common.security.Role;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.platform.service.FirstAdminCreator;

@Service
public class AccountFirstAdminCreator implements FirstAdminCreator {

    private final TenantScope tenantScope;
    private final AccountRepository accounts;
    private final AccountRoleRepository roles;

    public AccountFirstAdminCreator(TenantScope tenantScope, AccountRepository accounts, AccountRoleRepository roles) {
        this.tenantScope = tenantScope;
        this.accounts = accounts;
        this.roles = roles;
    }

    /**
     * Creates the Active Admin Account (empty name, no sign-in) and its Admin Role in one transaction (AC-010.1 to .7).
     * Throws before any repository call when no Workspace, or another one, is bound; refusals carry no email.
     */
    @Override
    @Transactional
    public UUID createFirstAdmin(UUID workspaceId, String email) {
        if (workspaceId == null || !workspaceId.equals(tenantScope.currentWorkspaceId())) {
            throw new IllegalStateException("the bound Workspace is not the requested one");
        }
        // shortcut: a minimal shape check (platform has the full one, a module boundary apart); the Google sign-in
        // proves the address later.
        String lower = email == null ? "" : email.strip().toLowerCase(Locale.ROOT);
        int at = lower.indexOf('@');
        if (lower.length() > 254 || at < 1 || at == lower.length() - 1 || at != lower.lastIndexOf('@')) {
            throw new BusinessRuleException("MSG03", Map.of(), "email");
        }
        if (accounts.findByEmail(lower).isPresent()) {
            throw new BusinessRuleException("MSG11", Map.of(), "email");
        }
        Instant now = Instant.now();
        Account admin = accounts.saveAndFlush(new Account(lower, "", AccountStatus.ACTIVE, now));
        roles.insert(admin.getId(), Role.ADMIN, now);
        return admin.getId();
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
