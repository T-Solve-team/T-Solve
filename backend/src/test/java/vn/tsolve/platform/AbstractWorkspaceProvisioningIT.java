package vn.tsolve.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import liquibase.integration.spring.SpringLiquibase;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.core.io.DefaultResourceLoader;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.mock.env.MockEnvironment;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.common.tenant.ThreadLocalTenantContext;
import vn.tsolve.identity.signin.port.WorkspaceSignInProvisioner;
import vn.tsolve.platform.registry.PasswordCipher;
import vn.tsolve.platform.registry.RegistryRepository;
import vn.tsolve.platform.registry.TenantPoolRegistry;
import vn.tsolve.platform.registry.TenantPoolRegistryFactory;
import vn.tsolve.platform.service.FirstAdminCreator;
import vn.tsolve.platform.service.InvitationJobQueue;
import vn.tsolve.platform.service.impl.WorkspaceProvisioningService;
import vn.tsolve.platform.tenantdb.TenantDatabaseProvisioner;
import vn.tsolve.platform.tenantdb.TenantMigrator;
import vn.tsolve.support.PostgresTestBase;

/**
 * The {@code WorkspaceProvisioningService} fixture: the shared {@link PostgresTestBase} server with a Registry database
 * per test class, spies on the real database collaborators and mocked external ports.
 */
abstract class AbstractWorkspaceProvisioningIT {

    static final String KEY = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=";
    static final String TENANT_MASTER = "db/changelog/db.changelog-master.xml";
    static final String DB_PREFIX = "tsolve_test_ws_";
    private static final String DATABASES_QUERY = "SELECT datname FROM pg_database WHERE datname LIKE ?";
    private static final String ROLES_QUERY = "SELECT rolname FROM pg_roles WHERE rolname LIKE ?";
    private static final String CATALOG_CHANGELOG = "classpath:db/changelog/catalog/catalog-master.xml";
    private static final String BOOT_TENANT_MASTER = "classpath:" + TENANT_MASTER;

    static String registryUrl;
    private static String registryDbName;

    PasswordCipher cipher;
    DriverManagerDataSource registryDataSource;
    RegistryRepository registry;
    TenantDatabaseProvisioner dbProvisioner;
    TenantMigrator migrator;
    TenantPoolRegistry poolRegistry;
    WorkspaceSignInProvisioner signInProvisioner;
    FirstAdminCreator firstAdminCreator;
    InvitationJobQueue invitationJobQueue;
    TenantContext tenantContext;
    List<Object> publishedEvents;
    WorkspaceProvisioningService service;

    @BeforeAll
    static void initRegistryDatabase() throws Exception {
        registryUrl = PostgresTestBase.emptyDatabase("prov");
        registryDbName = registryUrl.substring(registryUrl.lastIndexOf('/') + 1);
        var ds = new DriverManagerDataSource(
                registryUrl, PostgresTestBase.REGISTRY_USER, PostgresTestBase.REGISTRY_PASSWORD);
        var liquibase = new SpringLiquibase();
        liquibase.setDataSource(ds);
        liquibase.setResourceLoader(new DefaultResourceLoader());
        liquibase.setChangeLog(CATALOG_CHANGELOG);
        liquibase.afterPropertiesSet();
        try (Connection conn = PostgresTestBase.superuserConnection("postgres");
                Statement st = conn.createStatement()) {
            st.execute("REVOKE CONNECT ON DATABASE \"" + registryDbName + "\" FROM PUBLIC");
        }
    }

    @BeforeEach
    void setUp() throws Exception {
        cipher = new PasswordCipher(new MockEnvironment().withProperty("tsolve.registry.secret-key", KEY));
        registryDataSource = new DriverManagerDataSource(
                registryUrl, PostgresTestBase.REGISTRY_USER, PostgresTestBase.REGISTRY_PASSWORD);
        try (Connection conn = registryDataSource.getConnection();
                Statement st = conn.createStatement()) {
            st.execute("TRUNCATE TABLE workspace_email, tenant_workspace CASCADE");
        }

        String host = PostgresTestBase.instance().getHost();
        int port = PostgresTestBase.instance().getMappedPort(5432);

        registry = spy(new RegistryRepository(JdbcClient.create(registryDataSource)));
        dbProvisioner = spy(new TenantDatabaseProvisioner(
                host,
                port,
                PostgresTestBase.OWNER_USER,
                PostgresTestBase.OWNER_PASSWORD,
                PostgresTestBase.TEMPLATE_DB,
                DB_PREFIX));
        migrator = spy(new TenantMigrator(
                registry,
                cipher,
                host,
                port,
                BOOT_TENANT_MASTER,
                PostgresTestBase.OWNER_USER,
                PostgresTestBase.OWNER_PASSWORD));
        poolRegistry = TenantPoolRegistryFactory.create(registry, cipher, host, port, 5);
        signInProvisioner = mock(WorkspaceSignInProvisioner.class);
        firstAdminCreator = mock(FirstAdminCreator.class);
        invitationJobQueue = mock(InvitationJobQueue.class);
        tenantContext = new ThreadLocalTenantContext(id -> registry.findById(id).isPresent());
        publishedEvents = new CopyOnWriteArrayList<>();

        service = new WorkspaceProvisioningService(
                dbProvisioner,
                migrator,
                registry,
                cipher,
                poolRegistry,
                signInProvisioner,
                firstAdminCreator,
                invitationJobQueue,
                tenantContext,
                new DataSourceTransactionManager(registryDataSource),
                publishedEvents::add);
    }

    @AfterEach
    void tearDown() throws Exception {
        if (poolRegistry != null) {
            poolRegistry.close();
        }
        dropProvisionedDatabasesAndRoles();
    }

    static String expectedDbName(UUID workspaceId) {
        return DB_PREFIX + workspaceId.toString().replace("-", "");
    }

    Optional<String> databaseOwner(String dbName) {
        try (Connection conn = PostgresTestBase.superuserConnection("postgres");
                PreparedStatement ps = conn.prepareStatement("SELECT r.rolname FROM pg_database d "
                        + "JOIN pg_roles r ON r.oid = d.datdba WHERE d.datname = ?")) {
            ps.setString(1, dbName);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(rs.getString(1)) : Optional.empty();
            }
        } catch (SQLException ex) {
            throw new IllegalStateException(ex);
        }
    }

    boolean roleExists(String roleName) {
        try (Connection conn = PostgresTestBase.superuserConnection("postgres");
                PreparedStatement ps = conn.prepareStatement("SELECT 1 FROM pg_roles WHERE rolname = ?")) {
            ps.setString(1, roleName);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        } catch (SQLException ex) {
            throw new IllegalStateException(ex);
        }
    }

    RegistryRow readRegistryRow(UUID workspaceId) {
        try (Connection conn = registryDataSource.getConnection();
                PreparedStatement ps = conn.prepareStatement("SELECT status, company_name, google_domain, db_name, "
                        + "db_user, db_password, keycloak_organization_id, first_admin_account_id, schema_version "
                        + "FROM tenant_workspace WHERE workspace_id = ?")) {
            ps.setObject(1, workspaceId);
            try (ResultSet rs = ps.executeQuery()) {
                assertThat(rs.next()).as("Registry row for " + workspaceId).isTrue();
                return new RegistryRow(
                        rs.getString("status"),
                        rs.getString("company_name"),
                        rs.getString("google_domain"),
                        rs.getString("db_name"),
                        rs.getString("db_user"),
                        rs.getString("db_password"),
                        rs.getString("keycloak_organization_id"),
                        rs.getObject("first_admin_account_id", UUID.class),
                        rs.getString("schema_version"));
            }
        } catch (SQLException ex) {
            throw new IllegalStateException(ex);
        }
    }

    Optional<UUID> readEmailOwner(String email) {
        try (Connection conn = registryDataSource.getConnection();
                PreparedStatement ps =
                        conn.prepareStatement("SELECT workspace_id FROM workspace_email WHERE email = ?")) {
            ps.setString(1, email);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(rs.getObject(1, UUID.class)) : Optional.empty();
            }
        } catch (SQLException ex) {
            throw new IllegalStateException(ex);
        }
    }

    static List<String> provisionedDatabases() {
        return namesWithPrefix(DATABASES_QUERY);
    }

    static List<String> provisionedRoles() {
        return namesWithPrefix(ROLES_QUERY);
    }

    private static List<String> namesWithPrefix(String query) {
        try (Connection conn = PostgresTestBase.superuserConnection("postgres")) {
            return namesWithPrefix(conn, query);
        } catch (SQLException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static List<String> namesWithPrefix(Connection conn, String query) {
        try (PreparedStatement ps = conn.prepareStatement(query)) {
            ps.setString(1, DB_PREFIX + "%");
            try (ResultSet rs = ps.executeQuery()) {
                List<String> names = new ArrayList<>();
                while (rs.next()) {
                    names.add(rs.getString(1));
                }
                return names;
            }
        } catch (SQLException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static void dropProvisionedDatabasesAndRoles() throws SQLException {
        try (Connection conn = PostgresTestBase.superuserConnection("postgres")) {
            for (String db : namesWithPrefix(conn, DATABASES_QUERY)) {
                try (Statement st = conn.createStatement()) {
                    st.execute("DROP DATABASE IF EXISTS \"" + db + "\" WITH (FORCE)");
                }
            }
            for (String role : namesWithPrefix(conn, ROLES_QUERY)) {
                try (Statement st = conn.createStatement()) {
                    st.execute("DROP ROLE IF EXISTS \"" + role + "\"");
                }
            }
        }
    }

    record RegistryRow(
            String status,
            String companyName,
            String googleDomain,
            String dbName,
            String dbUser,
            String dbPassword,
            String keycloakOrganizationId,
            UUID firstAdminAccountId,
            String schemaVersion) {}
}
