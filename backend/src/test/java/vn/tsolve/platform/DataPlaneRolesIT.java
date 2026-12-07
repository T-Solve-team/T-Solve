package vn.tsolve.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.Container.ExecResult;
import vn.tsolve.support.PostgresTestBase;

class DataPlaneRolesIT {

    private record RoleUser(String name, String password, String ownDatabase) {}

    private static final List<RoleUser> SERVICE_USERS = List.of(
            new RoleUser(PostgresTestBase.APP_USER, PostgresTestBase.APP_PASSWORD, PostgresTestBase.APP_DB),
            new RoleUser(
                    PostgresTestBase.KEYCLOAK_USER, PostgresTestBase.KEYCLOAK_PASSWORD, PostgresTestBase.KEYCLOAK_DB),
            new RoleUser(PostgresTestBase.JOBS_USER, PostgresTestBase.JOBS_PASSWORD, PostgresTestBase.JOBS_DB),
            new RoleUser(
                    PostgresTestBase.REGISTRY_USER, PostgresTestBase.REGISTRY_PASSWORD, PostgresTestBase.REGISTRY_DB));

    private static final List<String> ALL_PROTECTED_DBS = List.of(
            PostgresTestBase.APP_DB,
            PostgresTestBase.KEYCLOAK_DB,
            PostgresTestBase.JOBS_DB,
            PostgresTestBase.REGISTRY_DB,
            PostgresTestBase.TEMPLATE_DB,
            "template1",
            "postgres");

    @Test
    @DisplayName("AC-001.32 the owner role and the four users have only their own attributes")
    void ac001_32_ownerRoleAndFourUsersHaveOnlyTheirOwnAttributes() throws SQLException {
        try (Connection conn = PostgresTestBase.superuserConnection("postgres")) {
            RoleAttributes owner = readRoleAttributes(conn, PostgresTestBase.OWNER_USER);
            assertThat(owner)
                    .as("owner role %s exists", PostgresTestBase.OWNER_USER)
                    .isNotNull();
            assertThat(owner.canLogin()).isTrue();
            assertThat(owner.createDb()).isTrue();
            assertThat(owner.createRole()).isTrue();
            assertThat(owner.superUser()).isFalse();
            assertThat(owner.bypassRls()).isFalse();
            assertThat(owner.replication()).isFalse();
            assertThat(owner.memberCount()).isZero();

            for (RoleUser user : SERVICE_USERS) {
                RoleAttributes attrs = readRoleAttributes(conn, user.name());
                assertThat(attrs).as("service role %s exists", user.name()).isNotNull();
                assertThat(attrs.canLogin()).as("%s canLogin", user.name()).isTrue();
                assertThat(attrs.superUser()).as("%s superUser", user.name()).isFalse();
                assertThat(attrs.bypassRls()).as("%s bypassRls", user.name()).isFalse();
                assertThat(attrs.createDb()).as("%s createDb", user.name()).isFalse();
                assertThat(attrs.createRole()).as("%s createRole", user.name()).isFalse();
                assertThat(attrs.replication())
                        .as("%s replication", user.name())
                        .isFalse();
                if (PostgresTestBase.REGISTRY_USER.equals(user.name())) {
                    assertThat(attrs.memberCount())
                            .as("%s role memberships", user.name())
                            .isOne();
                    assertThat(attrs.hasReadAllStats())
                            .as("%s member of pg_read_all_stats", user.name())
                            .isTrue();
                } else {
                    assertThat(attrs.memberCount())
                            .as("%s role memberships", user.name())
                            .isZero();
                }
            }
        }
    }

    @Test
    @DisplayName(
            "AC-001.26 AC-001.33 the four databases exist, each owned by its own user, and each user connects to its own database only")
    void ac001_26_ac001_33_fourDatabasesOwnedByOwnUserAndConnectIsolated() throws SQLException {
        try (Connection conn = PostgresTestBase.superuserConnection("postgres")) {
            for (RoleUser user : SERVICE_USERS) {
                assertThat(readDatabaseOwner(conn, user.ownDatabase()))
                        .as("owner of %s", user.ownDatabase())
                        .isEqualTo(user.name());
            }
        }

        for (RoleUser user : SERVICE_USERS) {
            try (Connection ownConn = DriverManager.getConnection(
                            PostgresTestBase.url(user.ownDatabase()), user.name(), user.password());
                    Statement st = ownConn.createStatement();
                    ResultSet rs = st.executeQuery("SELECT 1")) {
                assertThat(rs.next()).isTrue();
                assertThat(rs.getInt(1)).isEqualTo(1);
            }

            for (String db : ALL_PROTECTED_DBS) {
                if (db.equals(user.ownDatabase())) {
                    continue;
                }
                assertThatThrownBy(() ->
                                DriverManager.getConnection(PostgresTestBase.url(db), user.name(), user.password()))
                        .as("%s refused on %s", user.name(), db)
                        .isInstanceOf(SQLException.class)
                        .satisfies(ex ->
                                assertThat(((SQLException) ex).getSQLState()).isEqualTo("42501"));
            }
        }

        for (RoleUser user : SERVICE_USERS) {
            assertThatThrownBy(() -> DriverManager.getConnection(
                            PostgresTestBase.url(user.ownDatabase()),
                            PostgresTestBase.OWNER_USER,
                            PostgresTestBase.OWNER_PASSWORD))
                    .as("owner refused on %s", user.ownDatabase())
                    .isInstanceOf(SQLException.class)
                    .satisfies(
                            ex -> assertThat(((SQLException) ex).getSQLState()).isEqualTo("42501"));
        }

        assertThatThrownBy(() -> DriverManager.getConnection(
                        PostgresTestBase.url("template1"),
                        PostgresTestBase.OWNER_USER,
                        PostgresTestBase.OWNER_PASSWORD))
                .as("owner refused on template1")
                .isInstanceOf(SQLException.class)
                .satisfies(ex -> assertThat(((SQLException) ex).getSQLState()).isEqualTo("42501"));
    }

    @Test
    @DisplayName("AC-001.26 the owner creates a Workspace database from tsolve_template with vector")
    void ac001_26_ownerCreatesWorkspaceDatabaseFromTemplateWithVector() throws SQLException {
        try (Connection superConn = PostgresTestBase.superuserConnection("postgres")) {
            try (PreparedStatement ps = superConn.prepareStatement(
                    "SELECT pg_get_userbyid(datdba), datistemplate FROM pg_database WHERE datname = ?")) {
                ps.setString(1, PostgresTestBase.TEMPLATE_DB);
                try (ResultSet rs = ps.executeQuery()) {
                    assertThat(rs.next())
                            .as("%s exists", PostgresTestBase.TEMPLATE_DB)
                            .isTrue();
                    String owner = rs.getString(1);
                    boolean isTemplate = rs.getBoolean(2);
                    assertThat(isTemplate || PostgresTestBase.OWNER_USER.equals(owner))
                            .as(
                                    "%s is template or owned by %s",
                                    PostgresTestBase.TEMPLATE_DB, PostgresTestBase.OWNER_USER)
                            .isTrue();
                }
            }
        }

        try (Connection tplConn = PostgresTestBase.superuserConnection(PostgresTestBase.TEMPLATE_DB);
                Statement st = tplConn.createStatement();
                ResultSet rs = st.executeQuery("SELECT extname FROM pg_extension WHERE extname = 'vector'")) {
            assertThat(rs.next())
                    .as("vector extension in %s", PostgresTestBase.TEMPLATE_DB)
                    .isTrue();
        }

        String probeDb = "tsolve_ws_probe_1";
        try {
            try (Connection ownerConn = DriverManager.getConnection(
                            PostgresTestBase.url("postgres"),
                            PostgresTestBase.OWNER_USER,
                            PostgresTestBase.OWNER_PASSWORD);
                    Statement st = ownerConn.createStatement()) {
                st.execute("CREATE DATABASE \"" + probeDb + "\" OWNER \"" + PostgresTestBase.OWNER_USER
                        + "\" TEMPLATE \"" + PostgresTestBase.TEMPLATE_DB + "\"");
            }

            try (Connection wsConn = DriverManager.getConnection(
                            PostgresTestBase.url(probeDb),
                            PostgresTestBase.OWNER_USER,
                            PostgresTestBase.OWNER_PASSWORD);
                    Statement st = wsConn.createStatement();
                    ResultSet rs = st.executeQuery("SELECT extname FROM pg_extension WHERE extname = 'vector'")) {
                assertThat(rs.next())
                        .as("vector extension in created workspace db")
                        .isTrue();
            }
        } finally {
            try (Connection superConn = PostgresTestBase.superuserConnection("postgres");
                    Statement st = superConn.createStatement()) {
                st.execute("DROP DATABASE IF EXISTS \"" + probeDb + "\"");
            }
        }
    }

    @Test
    @DisplayName("AC-001.32 the owner role cannot escalate with CREATEROLE")
    void ac001_32_ownerRoleCannotEscalateWithCreateRole() throws SQLException {
        String escSuper = "tsolve_esc_super_probe";
        String escRls = "tsolve_esc_rls_probe";
        try (Connection ownerConn = DriverManager.getConnection(
                PostgresTestBase.url("postgres"), PostgresTestBase.OWNER_USER, PostgresTestBase.OWNER_PASSWORD)) {
            assertRefused(ownerConn, "CREATE ROLE \"" + escSuper + "\" SUPERUSER");
            assertRefused(ownerConn, "CREATE ROLE \"" + escRls + "\" BYPASSRLS");
            assertRefused(ownerConn, "ALTER ROLE \"" + PostgresTestBase.APP_USER + "\" PASSWORD 'escalated'");
            assertRefused(ownerConn, "GRANT pg_read_all_data TO \"" + PostgresTestBase.OWNER_USER + "\"");
        } finally {
            try (Connection superConn = PostgresTestBase.superuserConnection("postgres");
                    Statement st = superConn.createStatement()) {
                st.execute("DROP ROLE IF EXISTS \"" + escSuper + "\"");
                st.execute("DROP ROLE IF EXISTS \"" + escRls + "\"");
            }
        }
    }

    @Test
    @DisplayName("edge 74 an existing T-Solve user that is a superuser or BYPASSRLS stops db-init and names the role")
    void edge74_existingUserWithSuperuserOrBypassrlsStopsInitAndNamesRole() throws Exception {
        assertPrivilegedRoleStopsInit(PostgresTestBase.JOBS_USER, "BYPASSRLS", "NOBYPASSRLS");
        assertPrivilegedRoleStopsInit(PostgresTestBase.JOBS_USER, "SUPERUSER", "NOSUPERUSER");
    }

    private static void assertPrivilegedRoleStopsInit(String roleName, String grantAttr, String revokeAttr)
            throws Exception {
        try (Connection superConn = PostgresTestBase.superuserConnection("postgres");
                Statement st = superConn.createStatement()) {
            st.execute("ALTER ROLE \"" + roleName + "\" " + grantAttr);
        }

        try {
            ExecResult result =
                    PostgresTestBase.instance().execInContainer("sh", "/docker-entrypoint-initdb.d/10-tsolve-dbs.sh");
            String output = result.getStdout() + "\n" + result.getStderr();
            assertThat(result.getExitCode())
                    .as("init script exit code for %s", grantAttr)
                    .isNotZero();
            assertThat(output).contains(roleName);
            assertThat(output).containsIgnoringCase(grantAttr);
            assertThat(output)
                    .doesNotContain(
                            PostgresTestBase.SUPERUSER_PASSWORD,
                            PostgresTestBase.OWNER_PASSWORD,
                            PostgresTestBase.APP_PASSWORD,
                            PostgresTestBase.KEYCLOAK_PASSWORD,
                            PostgresTestBase.JOBS_PASSWORD,
                            PostgresTestBase.REGISTRY_PASSWORD);
        } finally {
            try (Connection superConn = PostgresTestBase.superuserConnection("postgres");
                    Statement st = superConn.createStatement()) {
                st.execute("ALTER ROLE \"" + roleName + "\" " + revokeAttr);
            }
        }
    }

    private static void assertRefused(Connection conn, String sql) {
        assertThatThrownBy(() -> {
                    try (Statement st = conn.createStatement()) {
                        st.execute(sql);
                    }
                })
                .as("refused: %s", sql)
                .isInstanceOf(SQLException.class)
                .satisfies(ex -> assertThat(((SQLException) ex).getSQLState()).isEqualTo("42501"));
    }

    private static RoleAttributes readRoleAttributes(Connection conn, String roleName) throws SQLException {
        String sql = """
                SELECT r.rolcanlogin, r.rolcreatedb, r.rolcreaterole, r.rolsuper, r.rolbypassrls, r.rolreplication,
                       (SELECT COUNT(*) FROM pg_auth_members m WHERE m.member = r.oid),
                       pg_has_role(r.rolname, 'pg_read_all_stats', 'MEMBER')
                FROM pg_roles r
                WHERE r.rolname = ?
                """;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, roleName);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }
                return new RoleAttributes(
                        rs.getBoolean(1),
                        rs.getBoolean(2),
                        rs.getBoolean(3),
                        rs.getBoolean(4),
                        rs.getBoolean(5),
                        rs.getBoolean(6),
                        rs.getInt(7),
                        rs.getBoolean(8));
            }
        }
    }

    private static String readDatabaseOwner(Connection conn, String dbName) throws SQLException {
        try (PreparedStatement ps =
                conn.prepareStatement("SELECT pg_get_userbyid(datdba) FROM pg_database WHERE datname = ?")) {
            ps.setString(1, dbName);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getString(1) : null;
            }
        }
    }

    private record RoleAttributes(
            boolean canLogin,
            boolean createDb,
            boolean createRole,
            boolean superUser,
            boolean bypassRls,
            boolean replication,
            int memberCount,
            boolean hasReadAllStats) {}
}
