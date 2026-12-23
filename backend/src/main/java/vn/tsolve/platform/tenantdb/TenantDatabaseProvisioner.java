package vn.tsolve.platform.tenantdb;

import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Base64;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Creates, configures and drops per-Workspace PostgreSQL databases and runtime roles as the owner user (AC-001.26,
 * AC-001.28, AC-001.32, AC-013.1, AC-013.6).
 */
public class TenantDatabaseProvisioner {

    private static final Pattern IDENTIFIER = Pattern.compile("[A-Za-z0-9_]+");
    private static final int PASSWORD_BYTES = 32;
    private static final int DROP_ATTEMPTS = 5;
    private static final long DROP_RETRY_MILLIS = 200;

    private final SecureRandom random = new SecureRandom();
    private final String serverUrl;
    private final String ownerUser;
    private final String ownerPassword;
    private final String templateDatabase;
    private final String dbPrefix;

    public TenantDatabaseProvisioner(
            String host, int port, String ownerUser, String ownerPassword, String templateDatabase, String dbPrefix) {
        if (host == null || host.isBlank()) {
            throw new IllegalStateException("TENANT_DB_HOST must be set");
        }
        if (ownerPassword == null || ownerPassword.isBlank()) {
            throw new IllegalStateException("DB_MIGRATION_PASSWORD must be set");
        }
        this.serverUrl = "jdbc:postgresql://" + host + ":" + port + "/";
        this.ownerUser = requireIdentifier(ownerUser, "DB_MIGRATION_USER");
        this.ownerPassword = ownerPassword;
        this.templateDatabase = requireIdentifier(templateDatabase, "templateDatabase");
        this.dbPrefix = requireIdentifier(dbPrefix, "dbPrefix");
    }

    /** Database and runtime role name for one Workspace ({@code <prefix><32 lowercase hex>}). */
    public String databaseName(UUID workspaceId) {
        return dbPrefix + workspaceId.toString().replace("-", "");
    }

    /**
     * Creates the runtime role, creates the database from the template, restricts {@code CONNECT} to the runtime role
     * and sets default DML privileges on {@code public} (no {@code TRUNCATE}). Returns the generated plaintext
     * password; never logs it.
     */
    public String createDatabase(UUID workspaceId) {
        String dbName = databaseName(workspaceId);
        String password = generatePassword();
        try (Connection admin = connect("postgres");
                Statement statement = admin.createStatement()) {
            statement.execute("CREATE ROLE \"" + dbName
                    + "\" LOGIN NOSUPERUSER NOBYPASSRLS NOCREATEDB NOCREATEROLE PASSWORD '" + password + "'");
            // DROP DATABASE ... WITH (FORCE) ends the runtime user's connections only for a member of its role.
            statement.execute("GRANT \"" + dbName + "\" TO \"" + ownerUser + "\"");
            statement.execute("CREATE DATABASE \"" + dbName + "\" OWNER \"" + ownerUser + "\" TEMPLATE \""
                    + templateDatabase + "\"");
            statement.execute("REVOKE ALL ON DATABASE \"" + dbName + "\" FROM PUBLIC");
            statement.execute("GRANT CONNECT ON DATABASE \"" + dbName + "\" TO \"" + dbName + "\"");
        } catch (SQLException failure) {
            throw new IllegalStateException("Could not create database or runtime role for Workspace " + workspaceId
                    + " (SQLState " + failure.getSQLState() + ")");
        }
        try (Connection tenant = connect(dbName);
                Statement statement = tenant.createStatement()) {
            statement.execute("GRANT USAGE ON SCHEMA public TO \"" + dbName + "\"");
            statement.execute("ALTER DEFAULT PRIVILEGES FOR ROLE \"" + ownerUser
                    + "\" IN SCHEMA public GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO \"" + dbName + "\"");
            statement.execute("ALTER DEFAULT PRIVILEGES FOR ROLE \"" + ownerUser
                    + "\" IN SCHEMA public GRANT USAGE, SELECT ON SEQUENCES TO \"" + dbName + "\"");
        } catch (SQLException failure) {
            throw new IllegalStateException("Could not grant schema privileges for Workspace " + workspaceId
                    + " (SQLState " + failure.getSQLState() + ")");
        }
        return password;
    }

    /** Writes the Workspace id into {@code tenant_identity} and revokes every write privilege from the runtime role. */
    public void writeIdentity(UUID workspaceId) {
        String dbName = databaseName(workspaceId);
        try (Connection tenant = connect(dbName)) {
            try (PreparedStatement insert =
                    tenant.prepareStatement("INSERT INTO tenant_identity (tenant_id) VALUES (?)")) {
                insert.setObject(1, workspaceId);
                insert.executeUpdate();
            }
            try (Statement statement = tenant.createStatement()) {
                statement.execute("REVOKE INSERT, UPDATE, DELETE, TRUNCATE ON tenant_identity FROM \"" + dbName + "\"");
            }
        } catch (SQLException failure) {
            throw new IllegalStateException("Could not write tenant_identity for Workspace " + workspaceId
                    + " (SQLState " + failure.getSQLState() + ")");
        }
    }

    /** Drops the Workspace database (forcing open connections closed) and its runtime role; idempotent. */
    public void drop(UUID workspaceId) {
        String dbName = databaseName(workspaceId);
        try (Connection admin = connect("postgres");
                Statement statement = admin.createStatement()) {
            dropDatabase(statement, dbName);
            statement.execute("DROP ROLE IF EXISTS \"" + dbName + "\"");
        } catch (SQLException failure) {
            throw new IllegalStateException("Could not drop database or role for Workspace " + workspaceId
                    + " (SQLState " + failure.getSQLState() + ")");
        }
    }

    // An autovacuum worker in the database makes FORCE fail for a non-superuser (42501) or leaves it in use (55006).
    private static void dropDatabase(Statement statement, String dbName) throws SQLException {
        for (int attempt = 1; ; attempt++) {
            try {
                statement.execute("DROP DATABASE IF EXISTS \"" + dbName + "\" WITH (FORCE)");
                return;
            } catch (SQLException failure) {
                boolean transientRefusal =
                        "42501".equals(failure.getSQLState()) || "55006".equals(failure.getSQLState());
                if (!transientRefusal || attempt == DROP_ATTEMPTS) {
                    throw failure;
                }
                try {
                    Thread.sleep(DROP_RETRY_MILLIS);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw failure;
                }
            }
        }
    }

    private Connection connect(String database) throws SQLException {
        return DriverManager.getConnection(serverUrl + database, ownerUser, ownerPassword);
    }

    private String generatePassword() {
        byte[] bytes = new byte[PASSWORD_BYTES];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static String requireIdentifier(String value, String name) {
        if (value == null || !IDENTIFIER.matcher(value).matches()) {
            throw new IllegalStateException(name + " must be a plain PostgreSQL identifier");
        }
        return value;
    }
}
