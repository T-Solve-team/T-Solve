package vn.tsolve.platform.tenantdb;

import ch.qos.logback.classic.Level;
import java.io.PrintStream;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Plain CLI (no Spring context) that {@code infra/scripts/registry-adopt-workspace.sh} runs on a new server (BUG-434):
 * as the owner user it applies the tenant changelog to {@code DB_NAME}, writes {@code tenant_identity} and revokes the
 * runtime user's writes on it (AC-001.28). Safe to repeat. Prints only the last changeset id to stdout.
 */
public final class TenantBootstrapCli {

    private static final String CHANGELOG = "classpath:db/changelog/db.changelog-master.xml";
    // DB_NAME goes into the JDBC URL and DB_USER into SQL as a quoted identifier.
    private static final Pattern PLAIN_NAME = Pattern.compile("[A-Za-z0-9_-]+");
    private static final List<String> REQUIRED = List.of(
            "TENANT_DB_HOST",
            "TENANT_DB_PORT",
            "DB_NAME",
            "DB_USER",
            "DB_MIGRATION_USER",
            "DB_MIGRATION_PASSWORD",
            "TSOLVE_DEMO_WORKSPACE_ID");

    private TenantBootstrapCli() {}

    public static void main(String[] args) {
        // Without Spring, logback and Liquibase write to stdout, where the script reads the changeset id.
        PrintStream out = System.out;
        System.setOut(System.err);
        ((ch.qos.logback.classic.Logger) LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME)).setLevel(Level.WARN);
        int exit = run(args, System.getenv(), out, System.err);
        if (exit != 0) {
            System.exit(exit);
        }
    }

    public static int run(String[] args, Map<String, String> env, PrintStream out, PrintStream err) {
        for (String name : REQUIRED) {
            if (env.get(name) == null || env.get(name).isBlank()) {
                return refuse(err, name + " is not set (or empty)");
            }
        }
        for (String name : List.of("DB_NAME", "DB_USER")) {
            if (!PLAIN_NAME.matcher(env.get(name)).matches()) {
                return refuse(err, name + " must be a plain name");
            }
        }
        int port;
        try {
            port = Integer.parseInt(env.get("TENANT_DB_PORT"));
        } catch (NumberFormatException failure) {
            return refuse(err, "TENANT_DB_PORT must be a number");
        }
        UUID workspaceId;
        try {
            workspaceId = UUID.fromString(env.get("TSOLVE_DEMO_WORKSPACE_ID").trim());
        } catch (IllegalArgumentException failure) {
            return refuse(err, "TSOLVE_DEMO_WORKSPACE_ID must be a valid UUID");
        }

        String host = env.get("TENANT_DB_HOST");
        String database = env.get("DB_NAME");
        String owner = env.get("DB_MIGRATION_USER");
        String password = env.get("DB_MIGRATION_PASSWORD");
        String url = "jdbc:postgresql://" + host + ":" + port + "/" + database;
        String otherId = "tenant_identity in DB_NAME holds another Workspace id; nothing changed";
        try {
            // Checked before the migration, so a refused database stays as it was (BUG-440).
            try (Connection connection = DriverManager.getConnection(url, owner, password)) {
                if (holdsAnotherId(connection, workspaceId)) {
                    return refuse(err, otherId);
                }
            }
            String version = new TenantMigrator(null, null, host, port, CHANGELOG, owner, password).apply(database);
            try (Connection connection = DriverManager.getConnection(url, owner, password)) {
                if (!writeIdentity(connection, workspaceId, env.get("DB_USER"))) {
                    return refuse(err, otherId);
                }
            }
            out.println(version);
            return 0;
        } catch (SQLException | RuntimeException failure) {
            Throwable cause = failure;
            while (cause.getCause() != null) {
                cause = cause.getCause();
            }
            return refuse(err, "the bootstrap of DB_NAME failed: " + cause.getMessage());
        }
    }

    /** One transaction; false, with nothing changed, when the table holds another id. Closing rolls back. */
    private static boolean writeIdentity(Connection connection, UUID workspaceId, String runtimeUser)
            throws SQLException {
        connection.setAutoCommit(false);
        try (PreparedStatement insert = connection.prepareStatement(
                "INSERT INTO tenant_identity (tenant_id) VALUES (?) ON CONFLICT DO NOTHING")) {
            insert.setObject(1, workspaceId);
            insert.executeUpdate();
        }
        try (Statement statement = connection.createStatement()) {
            if (!identities(statement).equals(List.of(workspaceId))) {
                connection.rollback();
                return false;
            }
            statement.execute(
                    "REVOKE INSERT, UPDATE, DELETE, TRUNCATE ON tenant_identity FROM \"" + runtimeUser + "\"");
        }
        connection.commit();
        return true;
    }

    /** False on a database without the table (not migrated yet) or with an empty one. */
    private static boolean holdsAnotherId(Connection connection, UUID workspaceId) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            try (ResultSet table = statement.executeQuery("SELECT to_regclass('tenant_identity') IS NOT NULL")) {
                table.next();
                if (!table.getBoolean(1)) {
                    return false;
                }
            }
            List<UUID> ids = identities(statement);
            return !ids.isEmpty() && !ids.equals(List.of(workspaceId));
        }
    }

    private static List<UUID> identities(Statement statement) throws SQLException {
        List<UUID> ids = new ArrayList<>();
        try (ResultSet rows = statement.executeQuery("SELECT tenant_id FROM tenant_identity")) {
            while (rows.next()) {
                ids.add(rows.getObject(1, UUID.class));
            }
        }
        return ids;
    }

    private static int refuse(PrintStream err, String message) {
        err.println("TenantBootstrapCli: " + message);
        return 1;
    }
}
