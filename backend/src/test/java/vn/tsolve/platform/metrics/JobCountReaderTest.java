package vn.tsolve.platform.metrics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Properties;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

class JobCountReaderTest {

    private static final UUID WORKSPACE_ID = UUID.fromString("11111111-1111-4111-8111-111111111111");

    @Test
    void countsWaitingJobsThroughDataSourceWithQueryTimeout() throws SQLException {
        DataSource dataSource = mock(DataSource.class);
        Connection connection = mock(Connection.class);
        PreparedStatement select = mock(PreparedStatement.class);
        ResultSet rows = mock(ResultSet.class);
        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.prepareStatement(contains("state = 'ENQUEUED'"))).thenReturn(select);
        when(select.executeQuery()).thenReturn(rows);
        when(rows.next()).thenReturn(true);
        when(rows.getLong(1)).thenReturn(7L);

        long count = new JobCountReader(dataSource).waiting(WORKSPACE_ID);

        assertThat(count).isEqualTo(7L);
        verify(select).setQueryTimeout(10);
        verify(select).setString(1, WORKSPACE_ID.toString());
    }

    @Test
    void countsFailedJobsThroughDriverManagerWithConnectAndSocketTimeouts() throws SQLException {
        Connection connection = mock(Connection.class);
        PreparedStatement select = mock(PreparedStatement.class);
        ResultSet rows = mock(ResultSet.class);
        when(connection.prepareStatement(contains("state = 'FAILED'"))).thenReturn(select);
        when(select.executeQuery()).thenReturn(rows);
        when(rows.next()).thenReturn(true);
        when(rows.getLong(1)).thenReturn(3L);

        try (MockedStatic<DriverManager> driverManager = mockStatic(DriverManager.class)) {
            driverManager
                    .when(() -> DriverManager.getConnection(
                            eq("jdbc:postgresql://jobs.invalid:5432/jobs"),
                            argThat((Properties props) -> "jobs_user".equals(props.getProperty("user"))
                                    && "jobs_pw".equals(props.getProperty("password"))
                                    && "10".equals(props.getProperty("connectTimeout"))
                                    && "20".equals(props.getProperty("socketTimeout")))))
                    .thenReturn(connection);

            long count = new JobCountReader("jdbc:postgresql://jobs.invalid:5432/jobs", "jobs_user", "jobs_pw")
                    .failedLast24h(WORKSPACE_ID);

            assertThat(count).isEqualTo(3L);
            verify(select).setQueryTimeout(10);
            verify(select).setString(1, WORKSPACE_ID.toString());
        }
    }

    @Test
    void wrapsSqlFailureAsIllegalStateException() throws SQLException {
        DataSource dataSource = mock(DataSource.class);
        SQLException failure = new SQLException("jobs db down");
        when(dataSource.getConnection()).thenThrow(failure);

        assertThatThrownBy(() -> new JobCountReader(dataSource).waiting(WORKSPACE_ID))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("The Jobs database could not be read")
                .hasCause(failure);
    }
}
