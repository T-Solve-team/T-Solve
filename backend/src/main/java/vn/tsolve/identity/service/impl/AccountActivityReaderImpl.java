package vn.tsolve.identity.service.impl;

import java.time.Duration;
import java.util.UUID;
import org.springframework.stereotype.Service;
import vn.tsolve.identity.account.AccountRepository;
import vn.tsolve.identity.service.AccountActivityReader;
import vn.tsolve.identity.signin.IdentityClock;
import vn.tsolve.identity.signin.port.TenantScope;

@Service
public class AccountActivityReaderImpl implements AccountActivityReader {

    private static final Duration WINDOW = Duration.ofHours(24);

    private final TenantScope tenantScope;
    private final AccountRepository accounts;
    private final IdentityClock clock;

    public AccountActivityReaderImpl(TenantScope tenantScope, AccountRepository accounts, IdentityClock clock) {
        this.tenantScope = tenantScope;
        this.accounts = accounts;
        this.clock = clock;
    }

    @Override
    public long activeAccountsInLast24Hours(UUID workspaceId) {
        return tenantScope.runIn(
                workspaceId, () -> accounts.countSignedInSince(clock.now().minus(WINDOW)));
    }
}
