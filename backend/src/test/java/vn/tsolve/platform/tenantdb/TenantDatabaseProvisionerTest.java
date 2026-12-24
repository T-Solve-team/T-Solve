package vn.tsolve.platform.tenantdb;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.params.provider.Arguments.arguments;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InOrder;
import org.mockito.MockedStatic;

class TenantDatabaseProvisionerTest {

    private final TenantDatabaseProvisioner provisioner =
            new TenantDatabaseProvisioner("localhost", 5432, "owner", "secret", "template", "ws_");
    private final Connection adminConnection = mock(Connection.class);
    private final Connection tenantConnection = mock(Connection.class);
    private final Statement adminStatement = mock(Statement.class);
    private final Statement tenantStatement = mock(Statement.class);
    private final PreparedStatement preparedStatement = mock(PreparedStatement.class);
    private MockedStatic<DriverManager> driverManager;

    @BeforeEach
    void stubConnection() throws SQLException {
        when(adminConnection.createStatement()).thenReturn(adminStatement);
        when(tenantConnection.createStatement()).thenReturn(tenantStatement);
        when(tenantConnection.prepareStatement(anyString())).thenReturn(preparedStatement);
        driverManager = mockStatic(DriverManager.class);
        driverManager
                .when(() -> DriverManager.getConnection(
                        "jdbc:postgresql://localhost:5432/ws_11111111222233334444555555555555", "owner", "secret"))
                .thenReturn(tenantConnection);
        driverManager
                .when(() -> DriverManager.getConnection("jdbc:postgresql://localhost:5432/postgres", "owner", "secret"))
                .thenReturn(adminConnection);
    }

    @AfterEach
    void closeStaticMock() {
        driverManager.close();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidConstructorArgs")
    void rejectsInvalidConstructorArguments(
            String label,
            String host,
            String ownerUser,
            String ownerPassword,
            String templateDatabase,
            String dbPrefix,
            String expectedMessage) {
        assertThatThrownBy(() ->
                        new TenantDatabaseProvisioner(host, 5432, ownerUser, ownerPassword, templateDatabase, dbPrefix))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage(expectedMessage);
    }

    static Stream<Arguments> invalidConstructorArgs() {
        return Stream.of(
                arguments("null host", null, "owner", "secret", "template", "ws_", "TENANT_DB_HOST must be set"),
                arguments("blank host", " ", "owner", "secret", "template", "ws_", "TENANT_DB_HOST must be set"),
                arguments(
                        "null password",
                        "localhost",
                        "owner",
                        null,
                        "template",
                        "ws_",
                        "DB_MIGRATION_PASSWORD must be set"),
                arguments(
                        "blank password",
                        "localhost",
                        "owner",
                        " ",
                        "template",
                        "ws_",
                        "DB_MIGRATION_PASSWORD must be set"),
                arguments(
                        "null owner user",
                        "localhost",
                        null,
                        "secret",
                        "template",
                        "ws_",
                        "DB_MIGRATION_USER must be a plain PostgreSQL identifier"),
                arguments(
                        "unsafe owner user",
                        "localhost",
                        "bad-user",
                        "secret",
                        "template",
                        "ws_",
                        "DB_MIGRATION_USER must be a plain PostgreSQL identifier"),
                arguments(
                        "unsafe template",
                        "localhost",
                        "owner",
                        "secret",
                        "bad;tpl",
                        "ws_",
                        "templateDatabase must be a plain PostgreSQL identifier"),
                arguments(
                        "unsafe prefix",
                        "localhost",
                        "owner",
                        "secret",
                        "template",
                        "bad-prefix",
                        "dbPrefix must be a plain PostgreSQL identifier"));
    }

    @Test
    void createsDatabaseAndGrantsSchemaPrivileges() throws SQLException {
        UUID workspaceId = UUID.fromString("11111111-2222-3333-4444-555555555555");
        String dbName = "ws_11111111222233334444555555555555";

        String password = provisioner.createDatabase(workspaceId);

        assertThat(password).isNotBlank().hasSize(43);
        InOrder order = inOrder(adminStatement, tenantStatement);
        order.verify(adminStatement)
                .execute("CREATE ROLE \"" + dbName
                        + "\" LOGIN NOSUPERUSER NOBYPASSRLS NOCREATEDB NOCREATEROLE PASSWORD '" + password + "'");
        order.verify(adminStatement).execute("GRANT \"" + dbName + "\" TO \"owner\"");
        order.verify(adminStatement)
                .execute("CREATE DATABASE \"" + dbName + "\" OWNER \"owner\" TEMPLATE \"template\"");
        order.verify(adminStatement).execute("REVOKE ALL ON DATABASE \"" + dbName + "\" FROM PUBLIC");
        order.verify(adminStatement).execute("GRANT CONNECT ON DATABASE \"" + dbName + "\" TO \"" + dbName + "\"");
        order.verify(tenantStatement).execute("GRANT USAGE ON SCHEMA public TO \"" + dbName + "\"");
        order.verify(tenantStatement)
                .execute("ALTER DEFAULT PRIVILEGES FOR ROLE \"owner\" IN SCHEMA public GRANT SELECT, INSERT, UPDATE, "
                        + "DELETE ON TABLES TO \"" + dbName + "\"");
        order.verify(tenantStatement)
                .execute("ALTER DEFAULT PRIVILEGES FOR ROLE \"owner\" IN SCHEMA public GRANT USAGE, SELECT ON "
                        + "SEQUENCES TO \"" + dbName + "\"");
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("createDatabaseFailures")
    void wrapsCreateDatabaseSqlFailures(
            String label, BiConsumer<Statement, Statement> failStatement, String expectedMessagePrefix) {
        UUID workspaceId = UUID.fromString("11111111-2222-3333-4444-555555555555");
        failStatement.accept(adminStatement, tenantStatement);

        assertThatThrownBy(() -> provisioner.createDatabase(workspaceId))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage(expectedMessagePrefix + workspaceId + " (SQLState 42501)");
    }

    static Stream<Arguments> createDatabaseFailures() {
        SQLException adminFailure = refusal("42501");
        SQLException tenantFailure = refusal("42501");
        return Stream.of(
                arguments(
                        "admin create failure",
                        (BiConsumer<Statement, Statement>) (admin, tenant) -> {
                            try {
                                when(admin.execute(anyString())).thenThrow(adminFailure);
                            } catch (SQLException e) {
                                throw new AssertionError(e);
                            }
                        },
                        "Could not create database or runtime role for Workspace "),
                arguments(
                        "tenant schema grant failure",
                        (BiConsumer<Statement, Statement>) (admin, tenant) -> {
                            try {
                                when(tenant.execute(anyString())).thenThrow(tenantFailure);
                            } catch (SQLException e) {
                                throw new AssertionError(e);
                            }
                        },
                        "Could not grant schema privileges for Workspace "));
    }

    @Test
    void writesIdentityAndRevokesRuntimeWrites() throws SQLException {
        UUID workspaceId = UUID.fromString("11111111-2222-3333-4444-555555555555");
        String dbName = "ws_11111111222233334444555555555555";

        provisioner.writeIdentity(workspaceId);

        InOrder order = inOrder(tenantConnection, preparedStatement, tenantStatement);
        order.verify(tenantConnection).prepareStatement("INSERT INTO tenant_identity (tenant_id) VALUES (?)");
        order.verify(preparedStatement).setObject(1, workspaceId);
        order.verify(preparedStatement).executeUpdate();
        order.verify(tenantStatement)
                .execute("REVOKE INSERT, UPDATE, DELETE, TRUNCATE ON tenant_identity FROM \"" + dbName + "\"");
    }

    @Test
    void wrapsWriteIdentitySqlFailure() throws SQLException {
        UUID workspaceId = UUID.fromString("11111111-2222-3333-4444-555555555555");
        SQLException failure = refusal("23505");
        when(preparedStatement.executeUpdate()).thenThrow(failure);

        assertThatThrownBy(() -> provisioner.writeIdentity(workspaceId))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Could not write tenant_identity for Workspace " + workspaceId + " (SQLState 23505)");
    }

    @ParameterizedTest
    @ValueSource(strings = {"42501", "55006"})
    void retriesDropRefusedWithTransientSqlStateThenDropsTheRole_BUG_512(String sqlState) throws SQLException {
        SQLException refusal = refusal(sqlState);
        when(adminStatement.execute(startsWith("DROP DATABASE")))
                .thenThrow(refusal)
                .thenReturn(false);

        assertThatCode(() -> provisioner.drop(UUID.randomUUID())).doesNotThrowAnyException();

        InOrder order = inOrder(adminStatement);
        order.verify(adminStatement, times(2)).execute(startsWith("DROP DATABASE"));
        order.verify(adminStatement).execute(startsWith("DROP ROLE"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("dropStopCases")
    void stopsDropRetriesWhenNonTransientExhaustedOrInterrupted_BUG_512(
            String label, String sqlState, Runnable beforeThrow, int expectedAttempts, boolean expectInterrupted)
            throws SQLException {
        SQLException refusal = refusal(sqlState);
        when(adminStatement.execute(startsWith("DROP DATABASE"))).thenAnswer(invocation -> {
            beforeThrow.run();
            throw refusal;
        });

        assertThatThrownBy(() -> provisioner.drop(UUID.randomUUID()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("SQLState " + sqlState);

        assertThat(Thread.interrupted()).isEqualTo(expectInterrupted);
        verify(adminStatement, times(expectedAttempts)).execute(startsWith("DROP DATABASE"));
        verify(adminStatement, never()).execute(startsWith("DROP ROLE"));
    }

    static Stream<Arguments> dropStopCases() {
        return Stream.of(
                arguments("exhausts retries on 42501", "42501", (Runnable) () -> {}, 5, false),
                arguments("tries once on non-transient SQLState", "42P01", (Runnable) () -> {}, 1, false),
                arguments(
                        "stops immediately when interrupted during retry wait",
                        "42501",
                        (Runnable) () -> Thread.currentThread().interrupt(),
                        1,
                        true));
    }

    // Build outside when(..): the SQLException constructor calls DriverManager.getLogWriter(), which is mocked here.
    private static SQLException refusal(String sqlState) {
        return new SQLException("refused", sqlState);
    }
}
