package vn.tsolve.platform.tenantdb;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.params.provider.Arguments.arguments;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;

class TenantBootstrapCliTest {

    private static final String PASSWORD = "fake-bootstrap-owner-password";
    private static final UUID WORKSPACE_ID = UUID.fromString("11111111-1111-4111-8111-111111111111");
    private static final UUID OTHER_WORKSPACE_ID = UUID.fromString("22222222-2222-4222-8222-222222222222");
    private static final String URL = "jdbc:postgresql://127.0.0.1:1/tsolve_t7d_unit";

    @ParameterizedTest(name = "edge 14 refuses {0}={1}, names it and prints no password")
    @MethodSource("badValues")
    void refusesMissingOrInvalidVariable_edge_14(String name, String value) {
        Map<String, String> env = validEnv();
        if (value == null) {
            env.remove(name);
        } else {
            env.put(name, value);
        }
        var out = new ByteArrayOutputStream();
        var err = new ByteArrayOutputStream();

        int exit = TenantBootstrapCli.run(new String[0], env, print(out), print(err));

        assertThat(exit).isNotZero();
        assertThat(out.toString(StandardCharsets.UTF_8)).isEmpty();
        assertThat(err.toString(StandardCharsets.UTF_8)).contains(name).doesNotContain(PASSWORD);
    }

    static Stream<Arguments> badValues() {
        List<Arguments> cases = new ArrayList<>();
        for (String name : validEnv().keySet().stream().sorted().toList()) {
            cases.add(arguments(name, null));
            cases.add(arguments(name, " "));
        }
        cases.add(arguments("TENANT_DB_PORT", "not-a-port"));
        cases.add(arguments("TSOLVE_DEMO_WORKSPACE_ID", "not-a-uuid"));
        cases.add(arguments("DB_NAME", "a/b?c"));
        cases.add(arguments("DB_USER", "bad;user"));
        return cases.stream();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("safeInitialIdentityStates")
    void bootstrapsAndWritesIdentityWhenSafe(String label, boolean tableExists, List<UUID> existingIds)
            throws SQLException {
        Connection checkConnection = checkConnection(tableExists, existingIds);
        PreparedStatement insert = mock(PreparedStatement.class);
        Statement writeStatement = identityStatement(List.of(WORKSPACE_ID));
        Connection writeConnection = mock(Connection.class);
        when(writeConnection.prepareStatement(anyString())).thenReturn(insert);
        when(writeConnection.createStatement()).thenReturn(writeStatement);

        var out = new ByteArrayOutputStream();
        var err = new ByteArrayOutputStream();

        try (MockedStatic<DriverManager> driverManager = mockStatic(DriverManager.class);
                MockedConstruction<TenantMigrator> migrators =
                        mockConstruction(TenantMigrator.class, (mock, ctx) -> when(mock.apply("tsolve_t7d_unit"))
                                .thenReturn("080-latest"))) {
            driverManager
                    .when(() -> DriverManager.getConnection(URL, "tsolve_t7d_owner", PASSWORD))
                    .thenReturn(checkConnection, writeConnection);

            int exit = TenantBootstrapCli.run(new String[0], validEnv(), print(out), print(err));

            assertThat(exit).isZero();
            assertThat(out.toString(StandardCharsets.UTF_8).strip()).isEqualTo("080-latest");
            assertThat(err.toString(StandardCharsets.UTF_8)).isEmpty();
            assertThat(migrators.constructed()).hasSize(1);
            verify(writeConnection).setAutoCommit(false);
            verify(insert).setObject(1, WORKSPACE_ID);
            verify(insert).executeUpdate();
            verify(writeStatement)
                    .execute("REVOKE INSERT, UPDATE, DELETE, TRUNCATE ON tenant_identity FROM \"tsolve_t7d_app\"");
            verify(writeConnection).commit();
        }
    }

    static Stream<Arguments> safeInitialIdentityStates() {
        return Stream.of(
                arguments("table not created yet", false, List.of()),
                arguments("table exists and is empty", true, List.of()),
                arguments("table already holds this Workspace id", true, List.of(WORKSPACE_ID)));
    }

    @Test
    void refusesWhenTenantIdentityHoldsAnotherWorkspaceBeforeMigration() throws SQLException {
        Connection checkConnection = checkConnection(true, List.of(OTHER_WORKSPACE_ID));
        var out = new ByteArrayOutputStream();
        var err = new ByteArrayOutputStream();

        try (MockedStatic<DriverManager> driverManager = mockStatic(DriverManager.class);
                MockedConstruction<TenantMigrator> migrators = mockConstruction(TenantMigrator.class)) {
            driverManager
                    .when(() -> DriverManager.getConnection(URL, "tsolve_t7d_owner", PASSWORD))
                    .thenReturn(checkConnection);

            int exit = TenantBootstrapCli.run(new String[0], validEnv(), print(out), print(err));

            assertThat(exit).isEqualTo(1);
            assertThat(out.toString(StandardCharsets.UTF_8)).isEmpty();
            assertThat(err.toString(StandardCharsets.UTF_8))
                    .contains("tenant_identity in DB_NAME holds another Workspace id; nothing changed");
            assertThat(migrators.constructed()).isEmpty();
        }
    }

    @Test
    void rollsBackAndRefusesWhenAnotherWorkspaceWinsIdentityRace() throws SQLException {
        Connection checkConnection = checkConnection(false, List.of());
        PreparedStatement insert = mock(PreparedStatement.class);
        Statement writeStatement = identityStatement(List.of(OTHER_WORKSPACE_ID));
        Connection writeConnection = mock(Connection.class);
        when(writeConnection.prepareStatement(anyString())).thenReturn(insert);
        when(writeConnection.createStatement()).thenReturn(writeStatement);

        var out = new ByteArrayOutputStream();
        var err = new ByteArrayOutputStream();

        try (MockedStatic<DriverManager> driverManager = mockStatic(DriverManager.class);
                MockedConstruction<TenantMigrator> migrators =
                        mockConstruction(TenantMigrator.class, (mock, ctx) -> when(mock.apply("tsolve_t7d_unit"))
                                .thenReturn("080-latest"))) {
            driverManager
                    .when(() -> DriverManager.getConnection(URL, "tsolve_t7d_owner", PASSWORD))
                    .thenReturn(checkConnection, writeConnection);

            int exit = TenantBootstrapCli.run(new String[0], validEnv(), print(out), print(err));

            assertThat(exit).isEqualTo(1);
            assertThat(out.toString(StandardCharsets.UTF_8)).isEmpty();
            assertThat(err.toString(StandardCharsets.UTF_8))
                    .contains("tenant_identity in DB_NAME holds another Workspace id; nothing changed");
            assertThat(migrators.constructed()).hasSize(1);
            verify(writeConnection).rollback();
            verify(writeConnection, never()).commit();
            verify(writeStatement, never()).execute(anyString());
        }
    }

    @Test
    void reportsRootCauseWhenDatabaseConnectionFails() {
        SQLException failure = new SQLException("outer", new SQLException("connection refused"));
        var out = new ByteArrayOutputStream();
        var err = new ByteArrayOutputStream();

        try (MockedStatic<DriverManager> driverManager = mockStatic(DriverManager.class)) {
            driverManager
                    .when(() -> DriverManager.getConnection(eq(URL), eq("tsolve_t7d_owner"), eq(PASSWORD)))
                    .thenThrow(failure);

            int exit = TenantBootstrapCli.run(new String[0], validEnv(), print(out), print(err));

            assertThat(exit).isEqualTo(1);
            assertThat(out.toString(StandardCharsets.UTF_8)).isEmpty();
            assertThat(err.toString(StandardCharsets.UTF_8))
                    .contains("the bootstrap of DB_NAME failed: connection refused")
                    .doesNotContain(PASSWORD);
        }
    }

    private static Connection checkConnection(boolean tableExists, List<UUID> existingIds) throws SQLException {
        ResultSet tableCheck = mock(ResultSet.class);
        when(tableCheck.next()).thenReturn(true);
        when(tableCheck.getBoolean(1)).thenReturn(tableExists);
        Statement statement = identityStatement(existingIds);
        when(statement.executeQuery("SELECT to_regclass('tenant_identity') IS NOT NULL"))
                .thenReturn(tableCheck);
        Connection connection = mock(Connection.class);
        when(connection.createStatement()).thenReturn(statement);
        return connection;
    }

    private static Statement identityStatement(List<UUID> ids) throws SQLException {
        ResultSet rows = mock(ResultSet.class);
        if (ids.isEmpty()) {
            when(rows.next()).thenReturn(false);
        } else {
            Boolean[] rest = new Boolean[ids.size()];
            for (int i = 0; i < ids.size() - 1; i++) {
                rest[i] = true;
            }
            rest[ids.size() - 1] = false;
            when(rows.next()).thenReturn(true, rest);
            UUID[] tail = ids.subList(1, ids.size()).toArray(UUID[]::new);
            when(rows.getObject(1, UUID.class)).thenReturn(ids.getFirst(), tail);
        }
        Statement statement = mock(Statement.class);
        when(statement.executeQuery("SELECT tenant_id FROM tenant_identity")).thenReturn(rows);
        return statement;
    }

    // Port 1 has no server, so a run that wrongly connects fails instead of passing.
    private static Map<String, String> validEnv() {
        Map<String, String> env = new HashMap<>();
        env.put("TENANT_DB_HOST", "127.0.0.1");
        env.put("TENANT_DB_PORT", "1");
        env.put("DB_NAME", "tsolve_t7d_unit");
        env.put("DB_USER", "tsolve_t7d_app");
        env.put("DB_MIGRATION_USER", "tsolve_t7d_owner");
        env.put("DB_MIGRATION_PASSWORD", PASSWORD);
        env.put("TSOLVE_DEMO_WORKSPACE_ID", WORKSPACE_ID.toString());
        return env;
    }

    private static PrintStream print(ByteArrayOutputStream bytes) {
        return new PrintStream(bytes, true, StandardCharsets.UTF_8);
    }
}
