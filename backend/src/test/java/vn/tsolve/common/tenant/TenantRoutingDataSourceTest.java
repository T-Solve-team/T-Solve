package vn.tsolve.common.tenant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.SQLFeatureNotSupportedException;
import java.sql.Statement;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Stream;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.InOrder;
import org.springframework.transaction.support.TransactionSynchronizationManager;

class TenantRoutingDataSourceTest {

    private static final UUID WORKSPACE_ID = UUID.fromString("00000000-0000-4000-8000-00000000000a");

    private final TenantDataSources pools = mock(TenantDataSources.class);
    private final DataSource pool = mock(DataSource.class);
    private final Connection connection = mock(Connection.class);
    private final PreparedStatement setStatement = mock(PreparedStatement.class);
    private final Statement resetStatement = mock(Statement.class);
    private final TenantRoutingDataSource router = new TenantRoutingDataSource(pools);

    @BeforeEach
    void setUp() throws Exception {
        when(pools.poolOf(WORKSPACE_ID)).thenReturn(pool);
        when(pool.getConnection()).thenReturn(connection);
        when(connection.prepareStatement("SELECT set_config('app.tenant_id', ?, false)"))
                .thenReturn(setStatement);
        when(connection.createStatement()).thenReturn(resetStatement);
    }

    @AfterEach
    void tearDown() {
        TransactionSynchronizationManager.setActualTransactionActive(false);
        TenantBinding.clear();
    }

    @Test
    void determinesLookupKeyAndTargetPool() {
        assertThat(router.determineCurrentLookupKey()).isNull();

        TenantBinding.set(WORKSPACE_ID);

        assertThat(router.determineCurrentLookupKey()).isEqualTo(WORKSPACE_ID);
        assertThat(router.determineTargetDataSource()).isSameAs(pool);
    }

    @Test
    void returnsUnwrappedConnectionInsideActiveTransaction() throws Exception {
        TenantBinding.set(WORKSPACE_ID);
        TransactionSynchronizationManager.setActualTransactionActive(true);

        Connection result = router.getConnection();

        assertThat(result).isSameAs(connection);
        verifyNoInteractions(connection);
    }

    @Test
    void bindsTheTenantAndCleansTheConnectionBeforeItGoesBackToThePool() throws Exception {
        TenantBinding.set(WORKSPACE_ID);
        when(connection.getAutoCommit()).thenReturn(false);

        router.getConnection().close();

        // RESET after the rollback: a rollback would undo it and hand this tenant to the next borrower.
        InOrder order = inOrder(setStatement, connection, resetStatement);
        order.verify(setStatement).setString(1, WORKSPACE_ID.toString());
        order.verify(setStatement).execute();
        order.verify(connection).rollback();
        order.verify(connection).setAutoCommit(true);
        order.verify(resetStatement).execute("RESET app.tenant_id");
        order.verify(connection).close();
    }

    @Test
    void rejectsExplicitCredentials() {
        assertThatThrownBy(() -> router.getConnection("user", "pass"))
                .isInstanceOf(SQLFeatureNotSupportedException.class)
                .hasMessage("a tenant connection takes its user from the Registry");

        verifyNoInteractions(pools);
    }

    static Stream<Exception> setConfigFailures() {
        return Stream.of(new SQLException("sql failed"), new IllegalStateException("runtime failed"));
    }

    @ParameterizedTest
    @MethodSource("setConfigFailures")
    void closesConnectionAndRethrowsWhenSettingTenantFails(Exception failure) throws Exception {
        TenantBinding.set(WORKSPACE_ID);
        when(setStatement.execute()).thenThrow(failure);

        assertThatThrownBy(router::getConnection).isSameAs(failure);

        verify(setStatement).close();
        verify(connection).close();
    }

    @Test
    void delegatesProxyMethodsAndIdentity() throws Exception {
        TenantBinding.set(WORKSPACE_ID);
        when(connection.getSchema()).thenReturn("public");
        SQLException warningFailure = new SQLException("warn");
        doThrow(warningFailure).when(connection).clearWarnings();

        Connection proxy = router.getConnection();

        assertThat(proxy.equals(proxy)).isTrue();
        assertThat(proxy.equals(new Object())).isFalse();
        assertThat(proxy.hashCode()).isEqualTo(System.identityHashCode(proxy));
        assertThat(proxy.getSchema()).isEqualTo("public");
        assertThatThrownBy(proxy::clearWarnings).isSameAs(warningFailure);
    }

    @Test
    void skipsResetWhenConnectionIsAlreadyClosed() throws Exception {
        TenantBinding.set(WORKSPACE_ID);
        when(connection.isClosed()).thenReturn(true);

        Connection proxy = router.getConnection();
        proxy.close();

        verify(connection).close();
        verify(connection, never()).getAutoCommit();
        verify(connection, never()).rollback();
        verify(connection, never()).createStatement();
    }

    @Test
    void resetsWithoutRollbackWhenAutoCommitIsEnabled() throws Exception {
        TenantBinding.set(WORKSPACE_ID);
        when(connection.getAutoCommit()).thenReturn(true);

        Connection proxy = router.getConnection();
        proxy.close();

        verify(connection, never()).rollback();
        verify(connection, never()).setAutoCommit(true);
        verify(resetStatement).execute("RESET app.tenant_id");
        verify(resetStatement).close();
        verify(connection).close();
    }

    @Test
    void abortsAndClosesConnectionWhenResetFails() throws Exception {
        TenantBinding.set(WORKSPACE_ID);
        when(connection.getAutoCommit()).thenReturn(true);
        SQLException failure = new SQLException("reset failed");
        when(resetStatement.execute("RESET app.tenant_id")).thenThrow(failure);
        AtomicBoolean abortExecutorRan = new AtomicBoolean();
        doAnswer(invocation -> {
                    invocation.<Executor>getArgument(0).execute(() -> abortExecutorRan.set(true));
                    return null;
                })
                .when(connection)
                .abort(any());

        Connection proxy = router.getConnection();

        assertThatThrownBy(proxy::close).isSameAs(failure);
        assertThat(abortExecutorRan).isTrue();
        verify(connection).abort(any());
        verify(connection).close();
    }
}
