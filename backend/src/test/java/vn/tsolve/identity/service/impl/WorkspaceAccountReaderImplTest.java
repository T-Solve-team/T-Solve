package vn.tsolve.identity.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import vn.tsolve.identity.account.Account;
import vn.tsolve.identity.account.AccountRepository;
import vn.tsolve.identity.account.AccountStatus;
import vn.tsolve.identity.signin.port.TenantScope;

class WorkspaceAccountReaderImplTest {

    private static final UUID WORKSPACE = UUID.randomUUID();
    private static final UUID ACCOUNT_ID = UUID.randomUUID();

    private AccountRepository accounts;
    private DataSource dataSource;
    private WorkspaceAccountReaderImpl reader;

    @BeforeEach
    void setUp() {
        accounts = mock(AccountRepository.class);
        dataSource = mock(DataSource.class);
        TenantScope scope = new TenantScope() {
            @Override
            public UUID currentWorkspaceId() {
                return WORKSPACE;
            }

            @Override
            public <T> T runIn(UUID workspaceId, Supplier<T> work) {
                assertThat(workspaceId).isEqualTo(WORKSPACE);
                return work.get();
            }
        };
        reader = new WorkspaceAccountReaderImpl(scope, accounts, dataSource);
    }

    @Test
    void countsActiveAccountsAndResolvesOrRejectsAccountEmail() {
        when(accounts.countByStatus(AccountStatus.ACTIVE)).thenReturn(4L);
        assertThat(reader.countActiveAccounts(WORKSPACE)).isEqualTo(4L);

        when(accounts.findById(ACCOUNT_ID))
                .thenReturn(Optional.of(new Account("alice@acme.test", "Alice", AccountStatus.ACTIVE, Instant.now())));
        assertThat(reader.accountEmail(WORKSPACE, ACCOUNT_ID)).isEqualTo("alice@acme.test");

        UUID missing = UUID.randomUUID();
        when(accounts.findById(missing)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> reader.accountEmail(WORKSPACE, missing))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Account not found");
    }
}
