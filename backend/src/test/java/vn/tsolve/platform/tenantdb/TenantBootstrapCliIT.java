package vn.tsolve.platform.tenantdb;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import liquibase.changelog.ChangeLogParameters;
import liquibase.changelog.ChangeSet;
import liquibase.parser.ChangeLogParserFactory;
import liquibase.resource.ClassLoaderResourceAccessor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.Container.ExecResult;
import vn.tsolve.support.PostgresTestBase;

/** A new server's first migration: the CLI on a fresh {@code DB_NAME} made by the real init script. */
class TenantBootstrapCliIT {

    private static final String PROBE = "tsolve_t7d_bootstrap_probe";
    private static final String CHANGELOG = "classpath:db/changelog/db.changelog-master.xml";
    private static final String GUARD_POLICIES = "053-platform-tenant-guard-policies";
    private static final String WS_ID = "11111111-1111-4111-8111-111111111111";
    private static final String OTHER_ID = "99999999-9999-4999-8999-999999999999";
    private static final List<String> WRITES = List.of("INSERT", "UPDATE", "DELETE", "TRUNCATE");

    @BeforeEach
    void freshDatabase() throws Exception {
        dropProbe();
        ExecResult result = PostgresTestBase.instance()
                .execInContainer("env", "DB_NAME=" + PROBE, "sh", "/docker-entrypoint-initdb.d/10-tsolve-dbs.sh");
        assertThat(result.getExitCode())
                .as("init script: %s", result.getStderr())
                .isZero();
    }

    @AfterEach
    void dropProbe() throws SQLException {
        try (Connection connection = PostgresTestBase.superuserConnection("postgres");
                Statement statement = connection.createStatement()) {
            statement.execute("DROP DATABASE IF EXISTS \"" + PROBE + "\" WITH (FORCE)");
        }
    }

    @Test
    @DisplayName("BUG-434 AC-001.28 migrates an empty database, writes the identity and prints the last changeset id")
    void migratesWritesIdentityAndPrintsChangesetId_BUG_434_AC_001_28() throws Exception {
        Run run = bootstrap(WS_ID);

        assertThat(run.exit()).as(run.err()).isZero();
        assertThat(changesetIds()).contains("051-platform-tenant-identity", GUARD_POLICIES);
        assertThat(identity()).containsExactly(WS_ID);
        assertThat(run.out().lines()).containsExactly(newestVersionedChangeset());
        assertThat(run.out().strip()).isNotEqualTo(GUARD_POLICIES);
        assertThat(run.out() + run.err())
                .doesNotContain(PostgresTestBase.OWNER_PASSWORD, PostgresTestBase.APP_PASSWORD);
    }

    @Test
    @DisplayName(
            "BUG-434 AC-001.28 edge 121 after the bootstrap DB_USER reads tenant_identity but gets 42501 on writes")
    void runtimeUserCannotWriteIdentityAfterBootstrap_BUG_434_AC_001_28() throws Exception {
        assertBootstraps(WS_ID);

        try (Connection app = appConnection()) {
            assertThat(column(app, "SELECT tenant_id FROM tenant_identity")).containsExactly(WS_ID);
            assertRefused(app, "INSERT INTO tenant_identity (tenant_id) VALUES (gen_random_uuid())");
            assertRefused(app, "UPDATE tenant_identity SET tenant_id = gen_random_uuid()");
            assertRefused(app, "DELETE FROM tenant_identity");
            assertRefused(app, "TRUNCATE tenant_identity");
        }
        assertThat(identityWritePrivileges()).containsExactly("f", "f", "f", "f");
    }

    @Test
    @DisplayName(
            "AC-001.32 AC-001.30 after the bootstrap DB_USER owns no tenant table and sees no row without the tenant")
    void runtimeUserOwnsNoTableAndIsGuarded_AC_001_32_AC_001_30() throws Exception {
        assertBootstraps(WS_ID);
        String insert = "INSERT INTO workspace (workspace_id, company_name, sign_in_provider) VALUES ('" + WS_ID
                + "', 'Fake company', 'GOOGLE')";

        try (Connection superuser = PostgresTestBase.superuserConnection(PROBE)) {
            assertThat(column(
                            superuser,
                            "SELECT tablename FROM pg_tables WHERE schemaname = 'public' AND tableowner = '"
                                    + PostgresTestBase.APP_USER + "'"))
                    .isEmpty();
            assertThat(column(superuser, "SELECT tableowner FROM pg_tables WHERE tablename = 'tenant_identity'"))
                    .containsExactly(PostgresTestBase.OWNER_USER);
        }
        try (Connection owner = DriverManager.getConnection(
                        PostgresTestBase.url(PROBE), PostgresTestBase.OWNER_USER, PostgresTestBase.OWNER_PASSWORD);
                Statement statement = owner.createStatement()) {
            statement.execute("SET app.tenant_id = '" + WS_ID + "'");
            statement.execute(insert);
        }
        try (Connection app = appConnection()) {
            assertThat(column(app, "SELECT count(*) FROM workspace")).containsExactly("0");
            assertRefused(app, insert);
            try (Statement statement = app.createStatement()) {
                statement.execute("SET app.tenant_id = '" + WS_ID + "'");
            }
            assertThat(column(app, "SELECT count(*) FROM workspace")).containsExactly("1");
        }
    }

    @Test
    @DisplayName("edge 122 a second run succeeds and changes nothing")
    void secondRunChangesNothing_edge_122() throws Exception {
        Run first = assertBootstraps(WS_ID);
        List<String> changesets = changesetIds();
        List<String> identity = identity();
        List<String> privileges = identityWritePrivileges();

        Run second = bootstrap(WS_ID);

        assertThat(second.exit()).as(second.err()).isZero();
        assertThat(second.out()).isEqualTo(first.out());
        assertThat(changesetIds()).containsExactlyElementsOf(changesets);
        assertThat(identity()).isEqualTo(identity);
        assertThat(identityWritePrivileges()).isEqualTo(privileges);
    }

    @Test
    @DisplayName("edge 122 a migrated database with no identity row gets it on a rerun")
    void migratedDatabaseWithoutIdentityFinishes_edge_122() throws Exception {
        // A bootstrap that stopped after the migration, made with the real migrator.
        new TenantMigrator(
                        null,
                        null,
                        PostgresTestBase.instance().getHost(),
                        PostgresTestBase.instance().getMappedPort(5432),
                        CHANGELOG,
                        PostgresTestBase.OWNER_USER,
                        PostgresTestBase.OWNER_PASSWORD)
                .apply(PROBE);
        assertThat(identity()).isEmpty();
        assertThat(identityWritePrivileges()).startsWith("t");

        Run run = bootstrap(WS_ID);

        assertThat(run.exit()).as(run.err()).isZero();
        assertThat(run.out().lines()).containsExactly(newestVersionedChangeset());
        assertThat(identity()).containsExactly(WS_ID);
        assertThat(identityWritePrivileges()).containsExactly("f", "f", "f", "f");
    }

    @Test
    @DisplayName("edge 123 another id in tenant_identity is refused and nothing changes")
    void anotherIdentityIsRefused_edge_123() throws Exception {
        assertBootstraps(OTHER_ID);

        Run run = bootstrap(WS_ID);

        assertThat(run.exit()).isNotZero();
        assertThat(run.out()).isEmpty();
        assertThat(run.err()).contains("tenant_identity");
        assertThat(identity()).containsExactly(OTHER_ID);
    }

    @Test
    @DisplayName("BUG-440 AC-001.28 edge 123 another id in tenant_identity is refused before any migration runs")
    void anotherIdentityIsRefusedBeforeAnyMigration_AC_001_28_edge_123_BUG_440() throws Exception {
        assertBootstraps(OTHER_ID);
        // The runAlways changeset rewrites its row on every Liquibase run, so any migration changes this snapshot.
        List<String> before = changelogRuns();

        Run run = bootstrap(WS_ID);

        assertThat(run.exit()).isNotZero();
        assertThat(run.err()).contains("tenant_identity", "nothing changed");
        assertThat(changelogRuns()).containsExactlyElementsOf(before);
    }

    private static List<String> changelogRuns() throws SQLException {
        try (Connection connection = PostgresTestBase.superuserConnection(PROBE)) {
            return column(
                    connection,
                    "SELECT concat_ws('|', id, dateexecuted, orderexecuted, exectype, deployment_id) "
                            + "FROM databasechangelog ORDER BY id");
        }
    }

    private record Run(int exit, String out, String err) {}

    private static Run bootstrap(String workspaceId) {
        Map<String, String> env = Map.of(
                "TENANT_DB_HOST",
                PostgresTestBase.instance().getHost(),
                "TENANT_DB_PORT",
                String.valueOf(PostgresTestBase.instance().getMappedPort(5432)),
                "DB_NAME",
                PROBE,
                "DB_USER",
                PostgresTestBase.APP_USER,
                "DB_MIGRATION_USER",
                PostgresTestBase.OWNER_USER,
                "DB_MIGRATION_PASSWORD",
                PostgresTestBase.OWNER_PASSWORD,
                "TSOLVE_DEMO_WORKSPACE_ID",
                workspaceId);
        var out = new ByteArrayOutputStream();
        var err = new ByteArrayOutputStream();
        int exit = TenantBootstrapCli.run(
                new String[0],
                env,
                new PrintStream(out, true, StandardCharsets.UTF_8),
                new PrintStream(err, true, StandardCharsets.UTF_8));
        return new Run(exit, out.toString(StandardCharsets.UTF_8), err.toString(StandardCharsets.UTF_8));
    }

    private static Run assertBootstraps(String workspaceId) {
        Run run = bootstrap(workspaceId);
        assertThat(run.exit()).as(run.err()).isZero();
        return run;
    }

    private static List<String> changesetIds() throws SQLException {
        try (Connection connection = PostgresTestBase.superuserConnection(PROBE)) {
            return column(connection, "SELECT id FROM databasechangelog ORDER BY id");
        }
    }

    private static List<String> identity() throws SQLException {
        try (Connection connection = PostgresTestBase.superuserConnection(PROBE)) {
            return column(connection, "SELECT tenant_id FROM tenant_identity");
        }
    }

    /** {@code t}/{@code f} for INSERT, UPDATE, DELETE, TRUNCATE of DB_USER on tenant_identity. */
    private static List<String> identityWritePrivileges() throws SQLException {
        List<String> held = new ArrayList<>();
        try (Connection connection = PostgresTestBase.superuserConnection(PROBE)) {
            for (String privilege : WRITES) {
                held.addAll(column(
                        connection,
                        "SELECT has_table_privilege('" + PostgresTestBase.APP_USER + "', 'public.tenant_identity', '"
                                + privilege + "')"));
            }
        }
        return held;
    }

    /** The newest executed changeset that is not runAlways: the {@code schema_version} of the Registry row. */
    private static String newestVersionedChangeset() throws Exception {
        String path = CHANGELOG.substring("classpath:".length());
        List<String> runAlways;
        try (var resources = new ClassLoaderResourceAccessor()) {
            runAlways = ChangeLogParserFactory.getInstance()
                    .getParser(path, resources)
                    .parse(path, new ChangeLogParameters(), resources)
                    .getChangeSets()
                    .stream()
                    .filter(ChangeSet::isAlwaysRun)
                    .map(ChangeSet::getId)
                    .toList();
        }
        try (Connection connection = PostgresTestBase.superuserConnection(PROBE)) {
            return column(connection, "SELECT id FROM databasechangelog ORDER BY orderexecuted DESC").stream()
                    .filter(id -> !runAlways.contains(id))
                    .findFirst()
                    .orElseThrow();
        }
    }

    private static Connection appConnection() throws SQLException {
        return DriverManager.getConnection(
                PostgresTestBase.url(PROBE), PostgresTestBase.APP_USER, PostgresTestBase.APP_PASSWORD);
    }

    private static List<String> column(Connection connection, String sql) throws SQLException {
        List<String> values = new ArrayList<>();
        try (Statement statement = connection.createStatement();
                ResultSet rows = statement.executeQuery(sql)) {
            while (rows.next()) {
                values.add(rows.getString(1));
            }
        }
        return values;
    }

    private static void assertRefused(Connection connection, String sql) {
        assertThatThrownBy(() -> {
                    try (Statement statement = connection.createStatement()) {
                        statement.execute(sql);
                    }
                })
                .as("refused: %s", sql)
                .isInstanceOfSatisfying(SQLException.class, failure -> assertThat(failure.getSQLState())
                        .isEqualTo("42501"));
    }
}
