package vn.tsolve.identity.keycloak;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.dao.DataAccessException;
import vn.tsolve.common.tenant.NoTenantException;

/**
 * The provisioning lock without a database (AC-001.59, review S3). The DataSource and Connection are mocks that record
 * every SQL text that is issued. A statement that releases a session lock ({@code pg_advisory_unlock}) fails like a
 * dead connection would, so the tests prove that no release step of the lock can replace the caller's result or
 * failure. No Docker.
 */
class ProvisioningLockTest {

    private final List<String> sql = new ArrayList<>();
    private Connection connection;
    private ProvisioningLock lock;
    /** Set by the tests of edge 1: a release step that fails, as on a dead connection. */
    private boolean sessionUnlockFails;

    @BeforeEach
    void setUp() throws SQLException {
        connection = mock(Connection.class);
        DataSource dataSource = mock(DataSource.class);
        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.prepareStatement(anyString())).thenAnswer(invocation -> {
            String text = invocation.getArgument(0);
            sql.add(text);
            PreparedStatement statement = mock(PreparedStatement.class);
            when(statement.executeQuery()).thenReturn(mock(ResultSet.class));
            if (sessionUnlockFails && text.contains("unlock")) {
                when(statement.execute()).thenThrow(new SQLException("connection is dead", "08006"));
                when(statement.executeQuery()).thenThrow(new SQLException("connection is dead", "08006"));
            }
            return statement;
        });
        Statement plain = mock(Statement.class);
        when(connection.createStatement()).thenReturn(plain);
        when(plain.execute(anyString())).thenAnswer(invocation -> {
            sql.add(invocation.getArgument(0));
            return false;
        });
        when(plain.executeUpdate(anyString())).thenAnswer(invocation -> {
            sql.add(invocation.getArgument(0));
            return 0;
        });
        when(plain.executeQuery(anyString())).thenAnswer(invocation -> {
            sql.add(invocation.getArgument(0));
            return mock(ResultSet.class);
        });
        lock = new ProvisioningLock(dataSource);
    }

    @Test
    @DisplayName("AC-001.59 S3 edge 1 a failing release step after a successful action does not replace the result")
    void releaseFailureKeepsResult_AC_001_59_edge1() throws SQLException {
        sessionUnlockFails = true;
        doThrow(new SQLException("commit failed", "08006")).when(connection).commit();
        doThrow(new SQLException("rollback failed", "08006")).when(connection).rollback();

        String result = lock.runLocked(() -> "organization-id");

        assertThat(result).isEqualTo("organization-id");
    }

    @Test
    @DisplayName("AC-001.59 S3 edge 1 a failing release step does not replace the action's own failure")
    void releaseFailureKeepsActionFailure_AC_001_59_edge1() throws SQLException {
        sessionUnlockFails = true;
        doThrow(new SQLException("commit failed", "08006")).when(connection).commit();
        doThrow(new SQLException("rollback failed", "08006")).when(connection).rollback();
        IllegalStateException failure = new IllegalStateException("the Keycloak write failed");

        assertThatThrownBy(() -> lock.runLocked(() -> {
                    throw failure;
                }))
                .isSameAs(failure);
    }

    @Test
    @DisplayName(
            "AC-001.59 S3 edge 2 / edge 3 an exception of the action propagates unchanged, rolls back, and closes the connection")
    void actionFailurePropagatesRollsBackAndReleasesConnection_AC_001_59_edge2_edge3() throws SQLException {
        IllegalStateException failure = new IllegalStateException("the Keycloak write failed");

        assertThatThrownBy(() -> lock.runLocked(() -> {
                    throw failure;
                }))
                .isSameAs(failure);

        verify(connection).rollback();
        verify(connection).close();
    }

    @Test
    @DisplayName("AC-001.59 S3 edge 3 the lock is transaction-scoped and a lock timeout is set before it is taken")
    void lockEndsWithTheTransactionAndHasATimeout_AC_001_59_edge3() throws SQLException {
        String result = lock.runLocked(() -> "done");

        assertThat(result).isEqualTo("done");
        assertThat(sql).anyMatch(text -> text.contains("pg_advisory_xact_lock"));
        assertThat(sql)
                .as("no session lock that outlives the transaction")
                .noneMatch(text -> text.contains("pg_advisory_lock") || text.contains("pg_advisory_unlock"));
        int timeout = indexOf("lock_timeout");
        int taken = indexOf("pg_advisory_xact_lock");
        assertThat(timeout).as("a lock_timeout statement was issued").isGreaterThanOrEqualTo(0);
        assertThat(timeout).as("the timeout is set before the lock is taken").isLessThan(taken);
        verify(connection).setAutoCommit(false);
        verify(connection).commit();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void throwsDataAccessExceptionWhenLockAcquisitionFailsBeforeOrAfterConnection(boolean failOnGetConnection)
            throws SQLException {
        DataSource failingSource = mock(DataSource.class);
        if (failOnGetConnection) {
            when(failingSource.getConnection()).thenThrow(new SQLException("pool down", "08001"));
        } else {
            Connection acquired = mock(Connection.class);
            when(failingSource.getConnection()).thenReturn(acquired);
            doThrow(new SQLException("lock timeout", "55P03")).when(acquired).setAutoCommit(false);
            doThrow(new SQLException("abort failed")).when(acquired).abort(any());
            doThrow(new SQLException("close failed")).when(acquired).close();
        }

        assertThatThrownBy(() -> new ProvisioningLock(failingSource).runLocked(() -> "never"))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining(failOnGetConnection ? "08001" : "55P03");
    }

    @Test
    void swallowsAbortAndCloseFailuresDuringRelease() throws SQLException {
        doThrow(new SQLException("commit failed", "08006")).when(connection).commit();
        doThrow(new SQLException("abort failed")).when(connection).abort(any());
        doThrow(new SQLException("close failed")).when(connection).close();

        assertThat(lock.runLocked(() -> "ok")).isEqualTo("ok");
        verify(connection).abort(any());
        verify(connection).close();
    }

    @Test
    @DisplayName("AC-001.59 the lock runs unbound with routing on, on the Registry pool")
    void runsUnboundOnRegistryPoolWhenRoutingIsOn_AC_001_59() throws SQLException {
        DataSource primary = mock(DataSource.class);
        when(primary.getConnection()).thenThrow(new NoTenantException("no workspace bound"));
        DataSource registry = mock(DataSource.class);
        when(registry.getConnection()).thenReturn(connection);

        new ApplicationContextRunner()
                .withPropertyValues(
                        "spring.profiles.active=ops",
                        "tsolve.keycloak-provisioning.admin-client-secret=fake-secret",
                        "tsolve.keycloak-provisioning.google-client-id=fake-id",
                        "tsolve.keycloak-provisioning.google-client-secret=fake-google-secret")
                .withBean("dataSource", DataSource.class, () -> primary, bd -> bd.setPrimary(true))
                .withBean("registryDataSource", DataSource.class, () -> registry)
                .withUserConfiguration(ProvisioningLock.class)
                .run(context -> {
                    assertThat(context).hasNotFailed().hasSingleBean(ProvisioningLock.class);
                    String result = context.getBean(ProvisioningLock.class).runLocked(() -> "ok");
                    assertThat(result).isEqualTo("ok");
                });

        verify(registry).getConnection();
        verify(primary, never()).getConnection();
    }

    private int indexOf(String fragment) {
        for (int i = 0; i < sql.size(); i++) {
            if (sql.get(i).toLowerCase().contains(fragment)) {
                return i;
            }
        }
        return -1;
    }
}
