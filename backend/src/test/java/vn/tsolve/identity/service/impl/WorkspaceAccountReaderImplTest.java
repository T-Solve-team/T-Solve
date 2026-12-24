package vn.tsolve.identity.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.Statement;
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

    @Test
    void readsActiveAdminEmailsAndHasAdminSignedInThroughDataSource() throws Exception {
        Connection connection = mock(Connection.class);
        Statement statement = mock(Statement.class);
        ResultSet emailRs = mock(ResultSet.class);
        ResultSetMetaData meta = mock(ResultSetMetaData.class);
        when(meta.getColumnCount()).thenReturn(1);
        when(emailRs.getMetaData()).thenReturn(meta);
        when(emailRs.next()).thenReturn(true, false);
        when(emailRs.getString(1)).thenReturn("admin@acme.test");

        ResultSet signedInRs = mock(ResultSet.class);
        when(signedInRs.getMetaData()).thenReturn(meta);
        when(signedInRs.next()).thenReturn(true, false);
        when(signedInRs.getBoolean(1)).thenReturn(true);

        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.createStatement()).thenReturn(statement);
        when(statement.executeQuery(anyString())).thenReturn(emailRs, signedInRs);

        assertThat(reader.activeAdminEmails(WORKSPACE)).containsExactly("admin@acme.test");
        assertThat(reader.hasAdminSignedIn(WORKSPACE)).isTrue();
    }
}
