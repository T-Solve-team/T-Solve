package vn.tsolve.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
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

    private static final Pattern WORKSPACE_ROLE_NAME = Pattern.compile("[a-z][a-z0-9_]*_[0-9a-f]{32}");

    @Test
    @DisplayName(
            "AC-001.32 BUG-502 the owner role and the four users have only their own attributes, whatever Workspaces exist")
    void ac001_32_ownerRoleAndFourUsersHaveOnlyTheirOwnAttributes_BUG_502() throws SQLException {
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
            // BUG_502: TenantDatabaseProvisioner grants each Workspace runtime role to the owner (DROP DATABASE ...
            // WITH (FORCE) needs it), and another IT in this JVM may have provisioned a Workspace first. Only those
            // grants are allowed: a role named <prefix><32 hex>, plain LOGIN, with a same-named database the owner
            // owns.
            assertThat(readMemberships(conn, PostgresTestBase.OWNER_USER))
                    .as("owner role memberships other than Workspace runtime roles (BUG_502)")
                    .filteredOn(membership -> !isWorkspaceRuntimeRole(membership))
                    .isEmpty();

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
            "AC-001.26 AC-001.33 DB_NAME is owned by the owner role, the other three by their own users, and each user connects to its own database only")
    void ac001_26_ac001_33_appDatabaseOwnedByOwnerRoleOthersByOwnUserAndConnectIsolated() throws SQLException {
        try (Connection conn = PostgresTestBase.superuserConnection("postgres")) {
            for (RoleUser user : SERVICE_USERS) {
                String expectedOwner =
                        PostgresTestBase.APP_DB.equals(user.ownDatabase()) ? PostgresTestBase.OWNER_USER : user.name();
                assertThat(readDatabaseOwner(conn, user.ownDatabase()))
                        .as("owner of %s", user.ownDatabase())
                        .isEqualTo(expectedOwner);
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

        for (String db : List.of(
                PostgresTestBase.KEYCLOAK_DB, PostgresTestBase.JOBS_DB, PostgresTestBase.REGISTRY_DB, "template1")) {
            assertThatThrownBy(() -> DriverManager.getConnection(
                            PostgresTestBase.url(db), PostgresTestBase.OWNER_USER, PostgresTestBase.OWNER_PASSWORD))
                    .as("owner refused on %s", db)
                    .isInstanceOf(SQLException.class)
                    .satisfies(
                            ex -> assertThat(((SQLException) ex).getSQLState()).isEqualTo("42501"));
        }

        assertConnects(PostgresTestBase.APP_DB, PostgresTestBase.OWNER_USER, PostgresTestBase.OWNER_PASSWORD);
    }

    @Test
    @DisplayName(
            "AC-001.32 a table the owner creates in DB_NAME is readable and writable by DB_USER, which cannot create a table, truncate or drop")
    void ac001_32_runtimeUserUsesOwnerTablesButCannotCreateTruncateOrDrop() throws SQLException {
        try {
            try (Connection owner = ownerConnection(PostgresTestBase.APP_DB);
                    Statement st = owner.createStatement()) {
                st.execute("CREATE TABLE public.t7c_probe (t7c_probe_id bigserial PRIMARY KEY, note text)");
                assertThat(readTableOwner(owner, "t7c_probe")).isEqualTo(PostgresTestBase.OWNER_USER);
            }

            try (Connection app = appConnection(PostgresTestBase.APP_DB);
                    Statement st = app.createStatement()) {
                assertThat(st.executeUpdate("INSERT INTO public.t7c_probe (note) VALUES ('a')"))
                        .isOne();
                try (ResultSet rs = st.executeQuery("SELECT note FROM public.t7c_probe")) {
                    assertThat(rs.next()).isTrue();
                    assertThat(rs.getString(1)).isEqualTo("a");
                }
                assertThat(st.executeUpdate("UPDATE public.t7c_probe SET note = 'b'"))
                        .isOne();
                assertThat(st.executeUpdate("DELETE FROM public.t7c_probe")).isOne();

                assertRefused(app, "CREATE TABLE public.t7c_forbidden (x int)");
                assertRefused(app, "TRUNCATE public.t7c_probe");
                assertRefused(app, "DROP TABLE public.t7c_probe");
            }
        } finally {
            try (Connection superConn = PostgresTestBase.superuserConnection(PostgresTestBase.APP_DB);
                    Statement st = superConn.createStatement()) {
                st.execute("DROP TABLE IF EXISTS public.t7c_probe, public.t7c_forbidden");
            }
        }
    }

    @Test
    @DisplayName(
            "edge 120 a second db-init run exits 0 and keeps the owner, and a DB_NAME still owned by DB_USER keeps its owner")
    void edge120_rerunKeepsTheOwnerAndAnExistingOwnerIsNotReplaced() throws Exception {
        runInit();
        try (Connection superConn = PostgresTestBase.superuserConnection("postgres")) {
            assertThat(readDatabaseOwner(superConn, PostgresTestBase.APP_DB)).isEqualTo(PostgresTestBase.OWNER_USER);
        }
        assertConnects(PostgresTestBase.APP_DB, PostgresTestBase.APP_USER, PostgresTestBase.APP_PASSWORD);
        assertConnects(PostgresTestBase.APP_DB, PostgresTestBase.OWNER_USER, PostgresTestBase.OWNER_PASSWORD);

        String probe = "tsolve_t7c_legacy_probe";
        try {
            try (Connection superConn = PostgresTestBase.superuserConnection("postgres");
                    Statement st = superConn.createStatement()) {
                st.execute("CREATE DATABASE \"" + probe + "\" OWNER \"" + PostgresTestBase.APP_USER + "\"");
            }
            try (Connection app = appConnection(probe);
                    Statement st = app.createStatement()) {
                st.execute("CREATE TABLE public.tenant_identity (tenant_id uuid PRIMARY KEY)");
            }

            runInit("DB_NAME=" + probe);

            try (Connection superConn = PostgresTestBase.superuserConnection(probe)) {
                assertThat(readDatabaseOwner(superConn, probe)).isEqualTo(PostgresTestBase.APP_USER);
                assertThat(readTableOwner(superConn, "tenant_identity")).isEqualTo(PostgresTestBase.APP_USER);
            }
            assertConnects(probe, PostgresTestBase.APP_USER, PostgresTestBase.APP_PASSWORD);
        } finally {
            dropDatabase(probe);
        }
    }

    @Test
    @DisplayName(
            "AC-001.28 edge 121 after the owner creates tenant_identity and db-init runs, DB_USER can read it but gets 42501 on every write")
    void ac001_28_edge121_initRevokesRuntimeWritesOnTenantIdentity() throws Exception {
        String probe = "tsolve_t7c_identity_probe";
        String insert = "INSERT INTO public.tenant_identity (tenant_id) VALUES (gen_random_uuid())";
        try {
            runInit("DB_NAME=" + probe);
            try (Connection superConn = PostgresTestBase.superuserConnection("postgres")) {
                assertThat(readDatabaseOwner(superConn, probe)).isEqualTo(PostgresTestBase.OWNER_USER);
            }
            try (Connection owner = ownerConnection(probe);
                    Statement st = owner.createStatement()) {
                st.execute("CREATE TABLE public.tenant_identity (tenant_id uuid PRIMARY KEY)");
                // The risk of edge 121: the default privileges reach this table too.
                try (ResultSet rs = st.executeQuery("SELECT has_table_privilege('" + PostgresTestBase.APP_USER
                        + "', 'public.tenant_identity', 'INSERT')")) {
                    assertThat(rs.next()).isTrue();
                    assertThat(rs.getBoolean(1))
                            .as("INSERT granted by default privileges")
                            .isTrue();
                }
            }

            runInit("DB_NAME=" + probe);

            try (Connection app = appConnection(probe)) {
                assertRefused(app, insert);
                assertRefused(app, "UPDATE public.tenant_identity SET tenant_id = gen_random_uuid()");
                assertRefused(app, "DELETE FROM public.tenant_identity");
                assertRefused(app, "TRUNCATE public.tenant_identity");
                try (Statement st = app.createStatement();
                        ResultSet rs = st.executeQuery("SELECT count(*) FROM public.tenant_identity")) {
                    assertThat(rs.next()).isTrue();
                }
            }

            runInit("DB_NAME=" + probe);

            try (Connection app = appConnection(probe)) {
                assertRefused(app, insert);
            }
        } finally {
            dropDatabase(probe);
        }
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
            assertNoPasswords(output);
        } finally {
            try (Connection superConn = PostgresTestBase.superuserConnection("postgres");
                    Statement st = superConn.createStatement()) {
                st.execute("ALTER ROLE \"" + roleName + "\" " + revokeAttr);
            }
        }
    }

    private static void assertNoPasswords(String output) {
        assertThat(output)
                .doesNotContain(
                        PostgresTestBase.SUPERUSER_PASSWORD,
                        PostgresTestBase.OWNER_PASSWORD,
                        PostgresTestBase.APP_PASSWORD,
                        PostgresTestBase.KEYCLOAK_PASSWORD,
                        PostgresTestBase.JOBS_PASSWORD,
                        PostgresTestBase.REGISTRY_PASSWORD);
    }

    /** Runs the init script in the container; {@code overrides} are {@code NAME=value} environment entries. */
    private static void runInit(String... overrides) throws Exception {
        List<String> command = new ArrayList<>();
        command.add("env");
        command.addAll(List.of(overrides));
        command.add("sh");
        command.add("/docker-entrypoint-initdb.d/10-tsolve-dbs.sh");
        ExecResult result = PostgresTestBase.instance().execInContainer(command.toArray(String[]::new));
        String output = result.getStdout() + "\n" + result.getStderr();
        assertThat(result.getExitCode()).as("init script output: %s", output).isZero();
        assertNoPasswords(output);
    }

    private static Connection ownerConnection(String database) throws SQLException {
        return DriverManager.getConnection(
                PostgresTestBase.url(database), PostgresTestBase.OWNER_USER, PostgresTestBase.OWNER_PASSWORD);
    }

    private static Connection appConnection(String database) throws SQLException {
        return DriverManager.getConnection(
                PostgresTestBase.url(database), PostgresTestBase.APP_USER, PostgresTestBase.APP_PASSWORD);
    }

    private static void assertConnects(String database, String user, String password) throws SQLException {
        try (Connection conn = DriverManager.getConnection(PostgresTestBase.url(database), user, password);
                Statement st = conn.createStatement();
                ResultSet rs = st.executeQuery("SELECT 1")) {
            assertThat(rs.next()).as("%s connects to %s", user, database).isTrue();
        }
    }

    private static void dropDatabase(String name) throws SQLException {
        try (Connection superConn = PostgresTestBase.superuserConnection("postgres");
                Statement st = superConn.createStatement()) {
            st.execute("DROP DATABASE IF EXISTS \"" + name + "\" WITH (FORCE)");
        }
    }

    private static String readTableOwner(Connection conn, String table) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT tableowner FROM pg_tables WHERE schemaname = 'public' AND tablename = ?")) {
            ps.setString(1, table);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getString(1) : null;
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

    /** The roles {@code member} is a direct member of, each with the facts that tell a Workspace runtime role. */
    private static List<Membership> readMemberships(Connection conn, String member) throws SQLException {
        String sql = """
                SELECT g.rolname, g.rolcanlogin, g.rolsuper, g.rolbypassrls, g.rolcreatedb, g.rolcreaterole,
                       g.rolreplication, pg_get_userbyid(d.datdba)
                FROM pg_auth_members m
                JOIN pg_roles g ON g.oid = m.roleid
                JOIN pg_roles u ON u.oid = m.member
                LEFT JOIN pg_database d ON d.datname = g.rolname
                WHERE u.rolname = ?
                ORDER BY g.rolname
                """;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, member);
            try (ResultSet rs = ps.executeQuery()) {
                List<Membership> memberships = new ArrayList<>();
                while (rs.next()) {
                    boolean plainLogin = rs.getBoolean(2)
                            && !rs.getBoolean(3)
                            && !rs.getBoolean(4)
                            && !rs.getBoolean(5)
                            && !rs.getBoolean(6)
                            && !rs.getBoolean(7);
                    memberships.add(new Membership(rs.getString(1), plainLogin, rs.getString(8)));
                }
                return memberships;
            }
        }
    }

    /** The naming and shape {@code TenantDatabaseProvisioner.createDatabase} gives a Workspace runtime role. */
    private static boolean isWorkspaceRuntimeRole(Membership membership) {
        return WORKSPACE_ROLE_NAME.matcher(membership.role()).matches()
                && membership.plainLogin()
                && PostgresTestBase.OWNER_USER.equals(membership.sameNamedDatabaseOwner());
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

    private record Membership(String role, boolean plainLogin, String sameNamedDatabaseOwner) {}
}
