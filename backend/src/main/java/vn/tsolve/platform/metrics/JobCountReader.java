package vn.tsolve.platform.metrics;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.util.Properties;
import java.util.UUID;
import javax.sql.DataSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Counts {@code jobrunr_jobs} rows per Workspace in the Jobs database (D2): a row counts for a Workspace when its
 * {@code jobasjson} names the Workspace id, so a job naming two Workspaces counts for each. Read-only; a failure is
 * thrown for the collector to turn into a missing gauge.
 */
@Component
public class JobCountReader {

    private interface Connections {
        Connection open() throws SQLException;
    }

    private static final Duration TIMEOUT = Duration.ofSeconds(10);

    private final Connections connections;
    private final int timeoutSeconds;

    public JobCountReader(DataSource jobsDataSource) {
        this.connections = jobsDataSource::getConnection;
        this.timeoutSeconds = Math.toIntExact(TIMEOUT.toSeconds());
    }

    // shortcut: a new connection per reading, not a pool (two short queries per Workspace every 15 minutes); pool it
    // if the interval drops to seconds. Blank JOBS_DB_URL fails each reading, so the job gauges are dropped.
    @Autowired
    JobCountReader(
            @Value("${tsolve.worker.jdbc-url:}") String url,
            @Value("${tsolve.worker.username:}") String user,
            @Value("${tsolve.worker.password:}") String password) {
        this(url, user, password, TIMEOUT);
    }

    /** {@code timeout} is in whole seconds, at least one: pgjdbc and JDBC read 0 as no limit. */
    JobCountReader(String url, String user, String password, Duration timeout) {
        this.timeoutSeconds = Math.toIntExact(timeout.toSeconds());
        Properties properties = new Properties();
        properties.setProperty("user", user);
        properties.setProperty("password", password);
        // For a server that stops answering. The socket limit is longer, so the query timeout cancels a slow query
        // first.
        properties.setProperty("connectTimeout", Integer.toString(timeoutSeconds));
        properties.setProperty("socketTimeout", Integer.toString(timeoutSeconds * 2));
        this.connections = () -> DriverManager.getConnection(url, properties);
    }

    /** Jobs in state ENQUEUED whose JSON names the Workspace. */
    public long waiting(UUID workspaceId) {
        return count("state = 'ENQUEUED'", workspaceId);
    }

    /** Jobs in state FAILED, updated in the last 24 hours (UTC), whose JSON names the Workspace. */
    public long failedLast24h(UUID workspaceId) {
        // updatedat is UTC without a zone; compare in UTC whatever the JVM or session zone is.
        return count("state = 'FAILED' AND updatedat >= (now() AT TIME ZONE 'UTC') - interval '24 hours'", workspaceId);
    }

    private long count(String condition, UUID workspaceId) {
        try (Connection connection = connections.open();
                PreparedStatement select = connection.prepareStatement(
                        "SELECT count(*) FROM jobrunr_jobs WHERE " + condition + " AND strpos(jobasjson, ?) > 0")) {
            select.setQueryTimeout(timeoutSeconds);
            select.setString(1, workspaceId.toString());
            try (ResultSet rows = select.executeQuery()) {
                rows.next();
                return rows.getLong(1);
            }
        } catch (SQLException e) {
            throw new IllegalStateException("The Jobs database could not be read", e);
        }
    }
}
