package vn.tsolve.platform.tenantdb;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.junit.jupiter.params.provider.Arguments.arguments;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.Properties;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.stream.Stream;
import liquibase.exception.LiquibaseException;
import liquibase.integration.spring.SpringLiquibase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;
import org.springframework.mock.env.MockEnvironment;
import vn.tsolve.platform.dto.WorkspaceStatus;
import vn.tsolve.platform.registry.PasswordCipher;
import vn.tsolve.platform.registry.RegistryRepository;
import vn.tsolve.platform.registry.RegistryRepository.WorkspaceDatabase;

/** The rules of the startup migration, with the Registry and the Liquibase seam as doubles. */
class TenantMigratorTest {

    private static final String KEY = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=";
    private static final String OTHER_KEY = "AQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQE=";
    private static final String SERVER = "jdbc:postgresql://tenant-db.test:6543/";
    private static final String TENANT_CHANGELOG = "classpath:db/changelog/db.changelog-master.xml";
    private static final String CATALOG_CHANGELOG = "db/changelog/catalog/catalog-master.xml";

    private final RegistryRepository registry = mock(RegistryRepository.class);
    private final TenantMigrator.ChangelogRunner runner = mock(TenantMigrator.ChangelogRunner.class);
    private final PasswordCipher cipher = cipher(KEY);
    private final TenantMigrator migrator = new TenantMigrator(registry, cipher, "tenant-db.test", 6543, runner);

    @Test
    @DisplayName("AC-008.4 AC-001.15 every row, ACTIVE and SUSPENDED, is migrated as its db_user and schema_version "
            + "is updated after each database")
    void migratesActiveAndSuspendedRowsAndRecordsSchemaVersionInOrder_AC_008_4_AC_001_15() {
        var alpha = row(cipher, "alpha", WorkspaceStatus.ACTIVE);
        var bravo = row(cipher, "bravo", WorkspaceStatus.SUSPENDED);
        when(registry.findAllConnections()).thenReturn(List.of(alpha, bravo));
        when(runner.apply(eq(SERVER + "db_alpha"), eq("user_alpha"), eq("fake-password-alpha")))
                .thenReturn("id-alpha");
        when(runner.apply(eq(SERVER + "db_bravo"), eq("user_bravo"), eq("fake-password-bravo")))
                .thenReturn("id-bravo");

        migrator.applyAll();

        var order = inOrder(runner, registry);
        order.verify(runner).apply(SERVER + "db_alpha", "user_alpha", "fake-password-alpha");
        order.verify(registry).updateSchemaVersion(alpha.workspaceId(), "id-alpha");
        order.verify(runner).apply(SERVER + "db_bravo", "user_bravo", "fake-password-bravo");
        order.verify(registry).updateSchemaVersion(bravo.workspaceId(), "id-bravo");
        verify(registry).updateSchemaVersion(eq(alpha.workspaceId()), any());
        verify(registry).updateSchemaVersion(eq(bravo.workspaceId()), any());
        verifyNoMoreInteractions(runner);
    }

    @Test
    @DisplayName("AC-008.9 edge 44 the first failure names the site, stops the run and leaves the other rows alone")
    void stopsAtTheFailingWorkspaceAndNamesIt_AC_008_9_edge_44() {
        var alpha = row(cipher, "alpha", WorkspaceStatus.ACTIVE);
        var bravo = row(cipher, "bravo", WorkspaceStatus.ACTIVE);
        var charlie = row(cipher, "charlie", WorkspaceStatus.ACTIVE);
        when(registry.findAllConnections()).thenReturn(List.of(alpha, bravo, charlie));
        when(runner.apply(eq(SERVER + "db_alpha"), anyString(), anyString())).thenReturn("id-alpha");
        when(runner.apply(eq(SERVER + "db_bravo"), anyString(), anyString()))
                .thenThrow(new IllegalStateException("changeset failed"));

        Throwable failure = catchThrowable(migrator::applyAll);

        assertThat(failure).isInstanceOf(RuntimeException.class).hasMessageContaining("bravo");
        assertThat(stackTrace(failure))
                .doesNotContain("fake-password-bravo", bravo.dbPassword())
                .doesNotContain(KEY);
        verify(runner, never()).apply(eq(SERVER + "db_charlie"), anyString(), anyString());
        verify(registry).updateSchemaVersion(alpha.workspaceId(), "id-alpha");
        verify(registry, never()).updateSchemaVersion(eq(bravo.workspaceId()), any());
        verify(registry, never()).updateSchemaVersion(eq(charlie.workspaceId()), any());
    }

    @Test
    @DisplayName("edge 44 a password stored under another key stops the run naming the site, without the secret")
    void refusesAnUndecryptablePasswordNamingTheSite_edge_44() {
        var alpha = row(cipher, "alpha", WorkspaceStatus.ACTIVE);
        var bravo = row(cipher(OTHER_KEY), "bravo", WorkspaceStatus.ACTIVE);
        when(registry.findAllConnections()).thenReturn(List.of(alpha, bravo));
        when(runner.apply(anyString(), anyString(), anyString())).thenReturn("id-alpha");

        Throwable failure = catchThrowable(migrator::applyAll);

        assertThat(failure).isInstanceOf(RuntimeException.class).hasMessageContaining("bravo");
        assertThat(stackTrace(failure))
                .doesNotContain(bravo.dbPassword(), "fake-password-bravo")
                .doesNotContain(KEY, OTHER_KEY);
        verify(runner, never()).apply(eq(SERVER + "db_bravo"), anyString(), anyString());
        verify(registry, never()).updateSchemaVersion(eq(bravo.workspaceId()), any());
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "",
                "db_bravo?sslmode=disable",
                "db_bravo/postgres",
                "db_bravo&user=postgres",
                "db_bravo%3Fsslmode=disable"
            })
    @DisplayName("AC-008.9 a db_name that is not a plain database name is refused before any connection")
    void refusesAnUnsafeDatabaseNameBeforeConnecting_AC_008_9(String dbName) {
        var good = row(cipher, "bravo", WorkspaceStatus.ACTIVE);
        var bravo = new WorkspaceDatabase(
                good.workspaceId(), "bravo", good.status(), dbName, good.dbUser(), good.dbPassword());
        when(registry.findAllConnections()).thenReturn(List.of(bravo));

        Throwable failure = catchThrowable(migrator::applyAll);

        assertThat(failure).isInstanceOf(RuntimeException.class).hasMessageContaining("bravo");
        assertThat(stackTrace(failure))
                .doesNotContain("fake-password-bravo", bravo.dbPassword())
                .doesNotContain(KEY);
        verifyNoInteractions(runner);
        verify(registry, never()).updateSchemaVersion(any(), any());
    }

    @Test
    @DisplayName("AC-008.4 an empty Registry migrates nothing and does not fail")
    void doesNothingWhenTheRegistryIsEmpty_AC_008_4() {
        when(registry.findAllConnections()).thenReturn(List.of());

        migrator.applyAll();

        verifyNoInteractions(runner);
        verify(registry, never()).updateSchemaVersion(any(), any());
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("blankConstructorArgs")
    @DisplayName("AC-008.5 a blank TENANT_DB_HOST or owner credential is refused, naming the variable")
    void refusesBlankHostOrOwnerCredentials_AC_008_5(
            String label, String host, String ownerUser, String ownerPassword, String expectedVariable) {
        assertThatThrownBy(() ->
                        new TenantMigrator(registry, cipher, host, 6543, TENANT_CHANGELOG, ownerUser, ownerPassword))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(expectedVariable);
        verifyNoInteractions(registry, runner);
    }

    static Stream<Arguments> blankConstructorArgs() {
        return Stream.of(
                arguments("empty host", "", "owner", "secret", "TENANT_DB_HOST"),
                arguments("blank host", " ", "owner", "secret", "TENANT_DB_HOST"),
                arguments("null owner user", "tenant-db.test", null, "secret", "DB_MIGRATION_USER"),
                arguments("blank owner user", "tenant-db.test", " ", "secret", "DB_MIGRATION_USER"),
                arguments("null owner password", "tenant-db.test", "owner", null, "DB_MIGRATION_PASSWORD"),
                arguments("blank owner password", "tenant-db.test", "owner", " ", "DB_MIGRATION_PASSWORD"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidApplyCalls")
    void refusesApplyWithInvalidDatabaseNameOrWithoutOwner(
            String label,
            BiFunction<RegistryRepository, PasswordCipher, TenantMigrator> factory,
            String dbName,
            String expectedMessage) {
        TenantMigrator target = factory.apply(registry, cipher);

        assertThatThrownBy(() -> target.apply(dbName))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage(expectedMessage);
        verifyNoInteractions(registry, runner);
    }

    static Stream<Arguments> invalidApplyCalls() {
        BiFunction<RegistryRepository, PasswordCipher, TenantMigrator> withOwner =
                (reg, c) -> new TenantMigrator(reg, c, "tenant-db.test", 6543, TENANT_CHANGELOG, "owner", "secret");
        BiFunction<RegistryRepository, PasswordCipher, TenantMigrator> withoutOwner =
                (reg, c) -> new TenantMigrator(reg, c, "tenant-db.test", 6543, TENANT_CHANGELOG);
        return Stream.of(
                arguments("null database name", withOwner, null, "db_name is not a plain database name"),
                arguments("unsafe database name", withOwner, "db/bad", "db_name is not a plain database name"),
                arguments(
                        "missing owner user",
                        withoutOwner,
                        "db_alpha",
                        "DB_MIGRATION_USER must be set to migrate a Workspace database"));
    }

    @Test
    void applyAllAsOwnerSkipsDecryptionAndExcludesRunAlwaysChangesets() throws SQLException {
        PasswordCipher mockCipher = mock(PasswordCipher.class);
        var alpha = new WorkspaceDatabase(
                UUID.randomUUID(), "alpha", WorkspaceStatus.ACTIVE, "db_alpha", "user_alpha", "unused-enc");
        when(registry.findAllConnections()).thenReturn(List.of(alpha));
        Connection connection = stubVersionConnection("080-latest");

        try (MockedConstruction<SpringLiquibase> liquibases = mockConstruction(SpringLiquibase.class);
                MockedStatic<DriverManager> driverManager = mockStatic(DriverManager.class)) {
            driverManager
                    .when(() -> DriverManager.getConnection(
                            eq(SERVER + "db_alpha"),
                            argThat((Properties props) -> "owner".equals(props.getProperty("user"))
                                    && "owner-pw".equals(props.getProperty("password")))))
                    .thenReturn(connection);

            new TenantMigrator(registry, mockCipher, "tenant-db.test", 6543, TENANT_CHANGELOG, "owner", "owner-pw")
                    .applyAll();

            assertThat(liquibases.constructed()).hasSize(1);
            verify(liquibases.constructed().getFirst()).setChangeLog(TENANT_CHANGELOG);
            verify(connection).prepareStatement(contains("WHERE id NOT IN ("));
            verify(registry).updateSchemaVersion(alpha.workspaceId(), "080-latest");
            verifyNoInteractions(mockCipher);
        }
    }

    @Test
    void applyReadsLatestVersionWithoutRunAlwaysExclusionWhenChangelogHasNone() throws SQLException {
        Connection connection = stubVersionConnection("C006-latest");

        try (MockedConstruction<SpringLiquibase> liquibases = mockConstruction(SpringLiquibase.class);
                MockedStatic<DriverManager> driverManager = mockStatic(DriverManager.class)) {
            driverManager
                    .when(() -> DriverManager.getConnection(eq(SERVER + "db_alpha"), any(Properties.class)))
                    .thenReturn(connection);

            String version = new TenantMigrator(
                            registry, cipher, "tenant-db.test", 6543, CATALOG_CHANGELOG, "owner", "owner-pw")
                    .apply("db_alpha");

            assertThat(version).isEqualTo("C006-latest");
            assertThat(liquibases.constructed()).hasSize(1);
            verify(liquibases.constructed().getFirst()).setChangeLog(CATALOG_CHANGELOG);
            verify(connection).prepareStatement("SELECT id FROM databasechangelog ORDER BY orderexecuted DESC LIMIT 1");
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("updateFailures")
    void wrapsLiquibaseAndChangelogReadFailures(
            String label,
            String changeLog,
            MockedConstruction.MockInitializer<SpringLiquibase> liquibaseSetup,
            String expectedMessage) {
        try (MockedConstruction<SpringLiquibase> liquibases = mockConstruction(SpringLiquibase.class, liquibaseSetup)) {
            var target = new TenantMigrator(registry, cipher, "tenant-db.test", 6543, changeLog, "owner", "owner-pw");

            assertThatThrownBy(() -> target.apply("db_alpha"))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessage(expectedMessage);
            assertThat(liquibases.constructed()).hasSize(1);
        }
    }

    static Stream<Arguments> updateFailures() {
        MockedConstruction.MockInitializer<SpringLiquibase> failLiquibase = (mock, ctx) ->
                doThrow(new LiquibaseException("broken changeset")).when(mock).afterPropertiesSet();
        MockedConstruction.MockInitializer<SpringLiquibase> noopLiquibase = (mock, ctx) -> {};
        return Stream.of(
                arguments(
                        "Liquibase execution failure", TENANT_CHANGELOG, failLiquibase, "the tenant changelog failed"),
                arguments(
                        "unreadable changelog path",
                        "classpath:db/changelog/does-not-exist.xml",
                        noopLiquibase,
                        "could not read the tenant changelog"));
    }

    private static Connection stubVersionConnection(String version) throws SQLException {
        Connection connection = mock(Connection.class);
        Statement statement = mock(Statement.class);
        PreparedStatement prepared = mock(PreparedStatement.class);
        ResultSet rows = mock(ResultSet.class);
        ResultSetMetaData meta = mock(ResultSetMetaData.class);
        when(meta.getColumnCount()).thenReturn(1);
        when(rows.getMetaData()).thenReturn(meta);
        when(rows.next()).thenReturn(true, false);
        when(rows.getString(1)).thenReturn(version);
        when(connection.createStatement()).thenReturn(statement);
        when(statement.executeQuery(anyString())).thenReturn(rows);
        when(connection.prepareStatement(anyString())).thenReturn(prepared);
        when(prepared.executeQuery()).thenReturn(rows);
        return connection;
    }

    private static WorkspaceDatabase row(PasswordCipher encryptedWith, String site, WorkspaceStatus status) {
        UUID id = UUID.randomUUID();
        return new WorkspaceDatabase(
                id, site, status, "db_" + site, "user_" + site, encryptedWith.encrypt(id, "fake-password-" + site));
    }

    private static PasswordCipher cipher(String key) {
        return new PasswordCipher(new MockEnvironment().withProperty("tsolve.registry.secret-key", key));
    }

    private static String stackTrace(Throwable failure) {
        var text = new StringWriter();
        failure.printStackTrace(new PrintWriter(text));
        return text.toString();
    }
}
