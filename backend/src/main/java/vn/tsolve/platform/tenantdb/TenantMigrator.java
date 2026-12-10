package vn.tsolve.platform.tenantdb;

import java.util.List;
import java.util.regex.Pattern;
import javax.sql.DataSource;
import liquibase.changelog.ChangeLogParameters;
import liquibase.changelog.ChangeSet;
import liquibase.exception.LiquibaseException;
import liquibase.integration.spring.SpringLiquibase;
import liquibase.parser.ChangeLogParserFactory;
import liquibase.resource.ClassLoaderResourceAccessor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.DefaultResourceLoader;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import vn.tsolve.platform.registry.PasswordCipher;
import vn.tsolve.platform.registry.RegistryRepository;
import vn.tsolve.platform.registry.RegistryRepository.WorkspaceDatabase;

/**
 * Applies the tenant changelog to Workspace databases as the owner user (AC-008.4, AC-013.1 step 2): the runtime user
 * cannot run the runAlways changeset. Built without an owner, {@link #applyAll()} connects as each row's own user, for
 * databases that user owns. A bean through {@link TenantMigratorConfig}.
 */
public class TenantMigrator {

    private static final Logger LOG = LoggerFactory.getLogger(TenantMigrator.class);
    // The name goes into the JDBC URL, where '?', '/' or '%' would change what is connected to, and how.
    private static final Pattern DATABASE_NAME = Pattern.compile("[A-Za-z0-9_-]+");

    /** The only Liquibase code: applies the tenant changelog over one connection; returns the last changeset id. */
    interface ChangelogRunner {
        String apply(String url, String user, String password);
    }

    private final RegistryRepository registry;
    private final PasswordCipher cipher;
    private final String serverUrl;
    private final ChangelogRunner runner;
    private final String ownerUser;
    private final String ownerPassword;

    public TenantMigrator(RegistryRepository registry, PasswordCipher cipher, String host, int port, String changeLog) {
        this(registry, cipher, host, port, (url, user, password) -> update(changeLog, url, user, password), null, null);
    }

    public TenantMigrator(
            RegistryRepository registry,
            PasswordCipher cipher,
            String host,
            int port,
            String changeLog,
            String ownerUser,
            String ownerPassword) {
        this(
                registry,
                cipher,
                host,
                port,
                (url, user, password) -> update(changeLog, url, user, password),
                requireNonBlank(ownerUser, "DB_MIGRATION_USER"),
                requireNonBlank(ownerPassword, "DB_MIGRATION_PASSWORD"));
    }

    TenantMigrator(RegistryRepository registry, PasswordCipher cipher, String host, int port, ChangelogRunner runner) {
        this(registry, cipher, host, port, runner, null, null);
    }

    private TenantMigrator(
            RegistryRepository registry,
            PasswordCipher cipher,
            String host,
            int port,
            ChangelogRunner runner,
            String ownerUser,
            String ownerPassword) {
        // This runs before the routing DataSource and its own check of the host exist (AC-008.5).
        if (host.isBlank()) {
            throw new IllegalStateException("TENANT_DB_HOST must be set where tenant routing is on");
        }
        this.registry = registry;
        this.cipher = cipher;
        this.serverUrl = "jdbc:postgresql://" + host + ":" + port + "/";
        this.runner = runner;
        this.ownerUser = ownerUser;
        this.ownerPassword = ownerPassword;
    }

    /** Applies the tenant changelog to one Workspace database as the owner user; returns the newest non-runAlways id. */
    public String apply(String databaseName) {
        if (databaseName == null || !DATABASE_NAME.matcher(databaseName).matches()) {
            throw new IllegalStateException("db_name is not a plain database name");
        }
        if (ownerUser == null) {
            throw new IllegalStateException("DB_MIGRATION_USER must be set to migrate a Workspace database");
        }
        return runner.apply(serverUrl + databaseName, ownerUser, ownerPassword);
    }

    /** Every row in {@code site_name} order. The first failure stops the run and names its Workspace (AC-008.9). */
    public void applyAll() {
        for (WorkspaceDatabase workspace : registry.findAllConnections()) {
            try {
                migrate(workspace);
            } catch (RuntimeException failure) {
                throw new IllegalStateException(
                        "Migration of the database of Workspace " + workspace.siteName() + " failed", failure);
            }
        }
    }

    private void migrate(WorkspaceDatabase workspace) {
        if (!DATABASE_NAME.matcher(workspace.dbName()).matches()) {
            throw new IllegalStateException("db_name is not a plain database name");
        }
        String user = ownerUser != null ? ownerUser : workspace.dbUser();
        String password =
                ownerUser != null ? ownerPassword : cipher.decrypt(workspace.workspaceId(), workspace.dbPassword());
        String version = runner.apply(serverUrl + workspace.dbName(), user, password);
        registry.updateSchemaVersion(workspace.workspaceId(), version);
        LOG.info("The database of Workspace {} is at changeset {}", workspace.siteName(), version);
    }

    private static String requireNonBlank(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalStateException(name + " must be set");
        }
        return value;
    }

    private static String update(String changeLog, String url, String user, String password) {
        var database = new DriverManagerDataSource(url, user, password);
        var liquibase = new SpringLiquibase();
        liquibase.setDataSource(database);
        liquibase.setResourceLoader(new DefaultResourceLoader());
        liquibase.setChangeLog(changeLog);
        try {
            liquibase.afterPropertiesSet();
        } catch (LiquibaseException failure) {
            throw new IllegalStateException("the tenant changelog failed", failure);
        }
        return latestSchemaVersion(database, runAlwaysChangeSetIds(changeLog));
    }

    private static List<String> runAlwaysChangeSetIds(String changeLog) {
        String path = changeLog.startsWith("classpath:") ? changeLog.substring("classpath:".length()) : changeLog;
        try (var resources = new ClassLoaderResourceAccessor()) {
            return ChangeLogParserFactory.getInstance()
                    .getParser(path, resources)
                    .parse(path, new ChangeLogParameters(), resources)
                    .getChangeSets()
                    .stream()
                    .filter(ChangeSet::isAlwaysRun)
                    .map(ChangeSet::getId)
                    .toList();
        } catch (Exception failure) {
            throw new IllegalStateException("could not read the tenant changelog", failure);
        }
    }

    private static String latestSchemaVersion(DataSource database, List<String> runAlwaysIds) {
        // The latest executed non-runAlways changeset, as infra/scripts/registry-adopt-workspace.sh reads it (BUG-414).
        var jdbc = JdbcClient.create(database);
        if (runAlwaysIds.isEmpty()) {
            return jdbc.sql("SELECT id FROM databasechangelog ORDER BY orderexecuted DESC LIMIT 1")
                    .query(String.class)
                    .single();
        }
        return jdbc.sql(
                        "SELECT id FROM databasechangelog WHERE id NOT IN (:excluded) ORDER BY orderexecuted DESC LIMIT 1")
                .param("excluded", runAlwaysIds)
                .query(String.class)
                .single();
    }
}
