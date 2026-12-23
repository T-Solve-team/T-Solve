package vn.tsolve.platform.tenantdb;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.atMost;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.mockito.MockedStatic;

class TenantDatabaseProvisionerTest {

    private final TenantDatabaseProvisioner provisioner =
            new TenantDatabaseProvisioner("localhost", 5432, "owner", "secret", "template", "ws_");
    private final Statement statement = mock(Statement.class);
    private MockedStatic<DriverManager> driverManager;

    @BeforeEach
    void stubConnection() throws SQLException {
        Connection connection = mock(Connection.class);
        when(connection.createStatement()).thenReturn(statement);
        driverManager = mockStatic(DriverManager.class);
        driverManager
                .when(() -> DriverManager.getConnection(anyString(), anyString(), anyString()))
                .thenReturn(connection);
    }

    @AfterEach
    void closeStaticMock() {
        driverManager.close();
    }

    @Test
    void retriesDropRefusedWith42501ThenDropsTheRole_BUG_512() throws SQLException {
        assertDropSucceedsAfterOneRefusal("42501");
    }

    @Test
    void retriesDropRefusedWith55006_BUG_512() throws SQLException {
        assertDropSucceedsAfterOneRefusal("55006");
    }

    @Test
    void givesUpAfterAFewRefusalsAndKeepsTheSqlState_BUG_512() throws SQLException {
        SQLException refusal = refusal("42501");
        when(statement.execute(startsWith("DROP DATABASE"))).thenThrow(refusal);

        assertThatThrownBy(() -> provisioner.drop(UUID.randomUUID()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("SQLState 42501");

        verify(statement, atLeast(2)).execute(startsWith("DROP DATABASE"));
        verify(statement, atMost(10)).execute(startsWith("DROP DATABASE"));
        verify(statement, never()).execute(startsWith("DROP ROLE"));
    }

    @Test
    void triesDropOnceForAnotherSqlState_BUG_512() throws SQLException {
        SQLException refusal = refusal("42P01");
        when(statement.execute(startsWith("DROP DATABASE"))).thenThrow(refusal);

        assertThatThrownBy(() -> provisioner.drop(UUID.randomUUID()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("SQLState 42P01");

        verify(statement, times(1)).execute(startsWith("DROP DATABASE"));
        verify(statement, never()).execute(startsWith("DROP ROLE"));
    }

    private void assertDropSucceedsAfterOneRefusal(String sqlState) throws SQLException {
        SQLException refusal = refusal(sqlState);
        when(statement.execute(startsWith("DROP DATABASE"))).thenThrow(refusal).thenReturn(false);

        assertThatCode(() -> provisioner.drop(UUID.randomUUID())).doesNotThrowAnyException();

        InOrder order = inOrder(statement);
        order.verify(statement, times(2)).execute(startsWith("DROP DATABASE"));
        order.verify(statement).execute(startsWith("DROP ROLE"));
    }

    // Build outside when(..): the SQLException constructor calls DriverManager.getLogWriter(), which is mocked here.
    private static SQLException refusal(String sqlState) {
        return new SQLException("refused", sqlState);
    }
}
