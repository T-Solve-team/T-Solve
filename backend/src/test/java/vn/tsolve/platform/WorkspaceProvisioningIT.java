package vn.tsolve.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.lang.reflect.Method;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import javax.sql.DataSource;
import liquibase.changelog.ChangeLogParameters;
import liquibase.changelog.ChangeSet;
import liquibase.integration.spring.SpringLiquibase;
import liquibase.parser.ChangeLogParserFactory;
import liquibase.resource.ClassLoaderResourceAccessor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InOrder;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.core.io.DefaultResourceLoader;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.mock.env.MockEnvironment;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.common.tenant.ThreadLocalTenantContext;
import vn.tsolve.identity.signin.port.WorkspaceSignInProvisioner;
import vn.tsolve.platform.dto.WorkspaceStatus;
import vn.tsolve.platform.dto.WorkspaceSummary;
import vn.tsolve.platform.registry.PasswordCipher;
import vn.tsolve.platform.registry.RegistryRepository;
import vn.tsolve.platform.registry.TenantPoolRegistry;
import vn.tsolve.platform.registry.TenantPoolRegistryFactory;
import vn.tsolve.platform.service.FirstAdminCreator;
import vn.tsolve.platform.service.InvitationJobQueue;
import vn.tsolve.platform.service.WorkspaceProvisioning;
import vn.tsolve.platform.service.impl.WorkspaceProvisioningService;
import vn.tsolve.platform.tenantdb.TenantDatabaseProvisioner;
import vn.tsolve.platform.tenantdb.TenantMigrator;
import vn.tsolve.support.PostgresTestBase;

/**
 * Integration tests for the Workspace creation saga (Task 7a, STORY-013) on the shared {@link PostgresTestBase} server
 * with its own Registry database and mocked external ports.
 */
@ExtendWith(OutputCaptureExtension.class)
class WorkspaceProvisioningIT {

    private static final String KEY = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=";
    private static final String CATALOG_CHANGELOG = "classpath:db/changelog/catalog/catalog-master.xml";
    private static final String TENANT_MASTER = "db/changelog/db.changelog-master.xml";
    private static final String BOOT_TENANT_MASTER = "classpath:" + TENANT_MASTER;
    private static final String DB_PREFIX = "tsolve_test_ws_";

    private static String registryUrl;
    private static String registryDbName;

    private PasswordCipher cipher;
    private DriverManagerDataSource registryDataSource;
    private RegistryRepository registry;
    private TenantDatabaseProvisioner dbProvisioner;
    private TenantMigrator migrator;
    private TenantPoolRegistry poolRegistry;
    private WorkspaceSignInProvisioner signInProvisioner;
    private FirstAdminCreator firstAdminCreator;
    private InvitationJobQueue invitationJobQueue;
    private TenantContext tenantContext;
    private WorkspaceProvisioningService service;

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
                new DataSourceTransactionManager(registryDataSource));
    }

    @AfterEach
    void tearDown() throws Exception {
        if (poolRegistry != null) {
            poolRegistry.close();
        }
        dropProvisionedDatabasesAndRoles();
    }

    @Test
    @DisplayName(
            "AC-013.1 AC-013.11 AC-013.13 AC-013.22 AC-013.24 AC-001.35 create runs every step and leaves one Active, "
                    + "resolvable Workspace")
    void
            createRunsEveryStepAndLeavesOneActiveResolvableWorkspace_AC_013_1_AC_013_11_AC_013_13_AC_013_22_AC_013_24_AC_001_35()
                    throws Exception {
        UUID adminId = UUID.randomUUID();
        when(signInProvisioner.provision(any(), eq("acme"), eq("acme.test"))).thenReturn(Optional.of("org-acme"));
        when(firstAdminCreator.createFirstAdmin(any(), eq("admin@acme.test"))).thenReturn(adminId);

        WorkspaceSummary summary = service.create("acme", "Admin@ACME.test", "Acme.TEST", "  Acme Ltd  ");

        assertThat(summary.id()).isNotNull();
        assertThat(summary.siteName()).isEqualTo("acme");
        assertThat(summary.companyName()).isEqualTo("Acme Ltd");
        assertThat(summary.status()).isEqualTo(WorkspaceStatus.ACTIVE);
        assertThat(summary.googleDomain()).isEqualTo("acme.test");
        assertThat(summary.keycloakOrganizationId()).contains("org-acme");

        String dbName = expectedDbName(summary.id());
        assertThat(databaseOwner(dbName)).contains(PostgresTestBase.OWNER_USER);
        assertThat(countTenantChangelogRows(dbName))
                .isEqualTo(masterChangeSets().size());
        assertThat(readTenantIdentity(dbName)).isEqualTo(summary.id());

        RegistryRow row = readRegistryRow(summary.id());
        assertThat(row.status()).isEqualTo("ACTIVE");
        assertThat(row.companyName()).isEqualTo("Acme Ltd");
        assertThat(row.googleDomain()).isEqualTo("acme.test");
        assertThat(row.dbName()).isEqualTo(dbName);
        assertThat(row.dbUser()).isEqualTo(dbName);
        assertThat(row.dbPassword()).startsWith("v1:");
        assertThat(cipher.decrypt(summary.id(), row.dbPassword())).isNotBlank();
        assertThat(row.keycloakOrganizationId()).isEqualTo("org-acme");
        assertThat(row.firstAdminAccountId()).isEqualTo(adminId);
        assertThat(row.schemaVersion()).isEqualTo(lastNonRunAlwaysChangeSetId());
        assertThat(readEmailOwner("admin@acme.test")).contains(summary.id());

        var freshRegistry = new RegistryRepository(JdbcClient.create(registryDataSource));
        assertThat(freshRegistry.findBySiteName("acme")).contains(summary);

        DataSource tenantPool = poolRegistry.poolOf(summary.id());
        try (Connection conn = tenantPool.getConnection();
                Statement st = conn.createStatement();
                ResultSet rs = st.executeQuery("SELECT current_user, current_database()")) {
            assertThat(rs.next()).isTrue();
            assertThat(rs.getString(1)).isEqualTo(dbName);
            assertThat(rs.getString(2)).isEqualTo(dbName);
        }

        assertThat(Arrays.stream(WorkspaceProvisioning.class.getDeclaredMethods())
                        .map(Method::getName))
                .doesNotContain("activate");
        assertThat(WorkspaceStatus.values())
                .containsExactlyInAnyOrder(WorkspaceStatus.ACTIVE, WorkspaceStatus.SUSPENDED);
    }

    @Test
    @DisplayName(
            "AC-013.14 AC-013.1 steps run in order and createFirstAdmin gets the id and the lower-case email inside runIn")
    void stepsRunInOrderAndCreateFirstAdminGetsIdAndLowerCaseEmailInsideRunIn_AC_013_14_AC_013_1() {
        UUID adminId = UUID.randomUUID();
        AtomicReference<Optional<UUID>> boundDuringFirstAdmin = new AtomicReference<>(Optional.empty());
        AtomicReference<String> orgDuringFirstAdmin = new AtomicReference<>();

        when(signInProvisioner.provision(any(), eq("order-site"), eq("order.test")))
                .thenAnswer(inv -> {
                    UUID id = inv.getArgument(0);
                    assertThat(readRegistryRow(id).status()).isEqualTo("ACTIVE");
                    return Optional.of("org-order");
                });
        when(firstAdminCreator.createFirstAdmin(any(), eq("admin@order.test"))).thenAnswer(inv -> {
            UUID id = inv.getArgument(0);
            boundDuringFirstAdmin.set(tenantContext.currentWorkspaceId());
            orgDuringFirstAdmin.set(readRegistryRow(id).keycloakOrganizationId());
            return adminId;
        });

        WorkspaceSummary summary = service.create("order-site", "Admin@Order.TEST", "Order.TEST", "Order Co");

        assertThat(boundDuringFirstAdmin.get()).contains(summary.id());
        assertThat(orgDuringFirstAdmin.get()).isEqualTo("org-order");

        InOrder order = inOrder(signInProvisioner, firstAdminCreator, invitationJobQueue);
        order.verify(signInProvisioner).provision(summary.id(), "order-site", "order.test");
        order.verify(firstAdminCreator).createFirstAdmin(summary.id(), "admin@order.test");
        order.verify(invitationJobQueue).queueFirstAdminInvitation(summary.id(), adminId);
    }

    @ParameterizedTest(name = "step {0}")
    @ValueSource(ints = {1, 2, 3, 4, 5, 6})
    @DisplayName("AC-013.6 AC-013.16 AC-013.23 edge 57 a failure at step {n} undoes everything and names the step")
    void failureAtStepUndoesEverythingAndNamesTheStep_AC_013_6_AC_013_16_AC_013_23_edge_57(int failingStep) {
        AtomicReference<UUID> capturedId = new AtomicReference<>();
        when(signInProvisioner.provision(any(), any(), any())).thenAnswer(inv -> {
            capturedId.set(inv.getArgument(0));
            return Optional.of("org-fail");
        });
        when(firstAdminCreator.createFirstAdmin(any(), any())).thenAnswer(inv -> {
            UUID id = inv.getArgument(0);
            capturedId.set(id);
            return UUID.randomUUID();
        });

        switch (failingStep) {
            case 1 ->
                doAnswer(inv -> {
                            capturedId.set(inv.getArgument(0));
                            inv.callRealMethod();
                            throw new RuntimeException("step1-boom");
                        })
                        .when(dbProvisioner)
                        .createDatabase(any());
            case 2 ->
                doAnswer(inv -> {
                            inv.callRealMethod();
                            throw new RuntimeException("step2-boom");
                        })
                        .when(migrator)
                        .apply(any());
            case 3 ->
                doAnswer(inv -> {
                            capturedId.set(inv.getArgument(0));
                            inv.callRealMethod();
                            throw new RuntimeException("step3-boom");
                        })
                        .when(dbProvisioner)
                        .writeIdentity(any());
            case 4 ->
                doAnswer(inv -> {
                            RegistryRepository.NewWorkspace row = inv.getArgument(0);
                            capturedId.set(row.workspaceId());
                            inv.callRealMethod();
                            throw new RuntimeException("step4-boom");
                        })
                        .when(registry)
                        .insert(any());
            case 5 ->
                when(signInProvisioner.provision(any(), any(), any())).thenAnswer(inv -> {
                    capturedId.set(inv.getArgument(0));
                    throw new RuntimeException("step5-boom");
                });
            case 6 ->
                when(firstAdminCreator.createFirstAdmin(any(), any())).thenAnswer(inv -> {
                    UUID id = inv.getArgument(0);
                    capturedId.set(id);
                    // Warm the pool cache so compensation must evict it.
                    poolRegistry.poolOf(id);
                    throw new RuntimeException("step6-boom");
                });
            default -> throw new IllegalArgumentException("Unexpected step: " + failingStep);
        }

        Throwable failure = catchThrowable(
                () -> service.create("fail-step-" + failingStep, "fail@test.local", "fail.test", "Fail Co"));

        assertThat(failure).isNotNull();
        assertThat(failure.getMessage()).containsIgnoringCase("step " + failingStep);

        UUID id = capturedId.get();
        if (id != null) {
            String dbName = expectedDbName(id);
            assertThat(databaseOwner(dbName)).isEmpty();
            assertThat(roleExists(dbName)).isFalse();
            assertThat(registry.findById(id)).isEmpty();
            assertThatThrownBy(() -> poolRegistry.poolOf(id)).isInstanceOf(RuntimeException.class);
        }
        assertThat(readEmailOwner("fail@test.local")).isEmpty();

        if (failingStep >= 5) {
            verify(signInProvisioner, times(1)).remove(id);
        } else {
            verify(signInProvisioner, never()).remove(any());
        }
        verifyNoInteractions(invitationJobQueue);
        if (failingStep < 6) {
            verifyNoInteractions(firstAdminCreator);
        }
    }

    @Test
    @DisplayName("AC-013.6 an undo failure stops compensation and is thrown as it is")
    void undoFailureIsThrownAsItIs_AC_013_6() {
        doAnswer(inv -> {
                    inv.callRealMethod();
                    throw new RuntimeException("step2-boom");
                })
                .when(migrator)
                .apply(any());
        var undoFailure = new IllegalStateException("drop-failed");
        doThrow(undoFailure).when(dbProvisioner).drop(any());

        assertThatThrownBy(() -> service.create("undo-fail", "undo@test.local", "undo.test", "Undo Co"))
                .isSameAs(undoFailure);
    }

    @Test
    @DisplayName("AC-013.17 one invitation job is queued after the commit with the ids only")
    void oneInvitationJobIsQueuedAfterCommitWithIdsOnly_AC_013_17() {
        UUID adminId = UUID.randomUUID();
        when(signInProvisioner.provision(any(), any(), any())).thenReturn(Optional.of("org-inv"));
        when(firstAdminCreator.createFirstAdmin(any(), any())).thenReturn(adminId);
        doAnswer(inv -> {
                    UUID id = inv.getArgument(0);
                    UUID queuedAdminId = inv.getArgument(1);
                    assertThat(readRegistryRow(id).firstAdminAccountId()).isEqualTo(queuedAdminId);
                    return null;
                })
                .when(invitationJobQueue)
                .queueFirstAdminInvitation(any(), any());

        WorkspaceSummary summary = service.create("inv-site", "inv@test.local", "inv.test", "Inv Co");

        verify(invitationJobQueue, times(1)).queueFirstAdminInvitation(summary.id(), adminId);
        Method[] methods = InvitationJobQueue.class.getDeclaredMethods();
        assertThat(methods).hasSize(1);
        assertThat(methods[0].getParameterTypes()).containsExactly(UUID.class, UUID.class);
    }

    @Test
    @DisplayName("AC-013.18 edge 60 a queue failure keeps the Workspace and its Admin and logs no email")
    void queueFailureKeepsWorkspaceAndAdminAndLogsNoEmail_AC_013_18_edge_60(CapturedOutput output) {
        UUID adminId = UUID.randomUUID();
        when(signInProvisioner.provision(any(), any(), any())).thenReturn(Optional.of("org-qfail"));
        when(firstAdminCreator.createFirstAdmin(any(), any())).thenReturn(adminId);
        doThrow(new RuntimeException("queue down")).when(invitationJobQueue).queueFirstAdminInvitation(any(), any());

        WorkspaceSummary summary = service.create("queue-fail", "SecretAdmin@Queue.TEST", "queue.test", "Queue Ltd");

        assertThat(summary.status()).isEqualTo(WorkspaceStatus.ACTIVE);
        assertThat(databaseOwner(expectedDbName(summary.id()))).contains(PostgresTestBase.OWNER_USER);
        assertThat(readRegistryRow(summary.id()).firstAdminAccountId()).isEqualTo(adminId);
        assertThat(readEmailOwner("secretadmin@queue.test")).contains(summary.id());
        verify(signInProvisioner, never()).remove(any());

        String logs = output.getAll();
        assertThat(logs).containsAnyOf(summary.id().toString(), "queue-fail");
        assertThat(logs).doesNotContainIgnoringCase("secretadmin@queue.test");
    }

    @Test
    @DisplayName("edge 62 no password and no email in the logs or in the error")
    void noPasswordAndNoEmailInLogsOrError_edge_62(CapturedOutput output) {
        List<String> generatedPasswords = new ArrayList<>();
        doAnswer(inv -> {
                    String password = (String) inv.callRealMethod();
                    generatedPasswords.add(password);
                    return password;
                })
                .when(dbProvisioner)
                .createDatabase(any());
        when(signInProvisioner.provision(any(), any(), any()))
                .thenReturn(Optional.of("org-log-ok"), Optional.of("org-log-fail"));
        when(firstAdminCreator.createFirstAdmin(any(), eq("okadmin@log.test"))).thenReturn(UUID.randomUUID());
        when(firstAdminCreator.createFirstAdmin(any(), eq("failadmin@log.test")))
                .thenThrow(new RuntimeException("admin-fail"));

        service.create("log-ok", "OkAdmin@Log.TEST", "log-ok.test", "Log Ok");
        Throwable failure =
                catchThrowable(() -> service.create("log-fail", "FailAdmin@Log.TEST", "log-fail.test", "Log Fail"));

        assertThat(failure).hasMessageContaining("step 6");
        StringWriter trace = new StringWriter();
        failure.printStackTrace(new PrintWriter(trace));
        String combined = output.getAll() + "\n" + trace;

        assertThat(generatedPasswords).hasSize(2);
        for (String pw : generatedPasswords) {
            assertThat(combined).doesNotContain(pw);
        }
        assertThat(combined).doesNotContainIgnoringCase("okadmin@log.test");
        assertThat(combined).doesNotContainIgnoringCase("failadmin@log.test");
        assertThat(combined).doesNotContain(KEY);
        assertThat(combined).doesNotContain(PostgresTestBase.OWNER_PASSWORD);
    }

    @Test
    @DisplayName("AC-001.26 the runtime user of a Workspace connects only to its own database")
    void runtimeUserConnectsOnlyToItsOwnDatabase_AC_001_26() throws Exception {
        when(signInProvisioner.provision(any(), any(), any()))
                .thenReturn(Optional.of("org-iso-a"), Optional.of("org-iso-b"));
        when(firstAdminCreator.createFirstAdmin(any(), any())).thenReturn(UUID.randomUUID());

        WorkspaceSummary a = service.create("iso-a", "a@iso.test", "iso-a.test", "Iso A");
        WorkspaceSummary b = service.create("iso-b", "b@iso.test", "iso-b.test", "Iso B");

        RegistryRow rowA = readRegistryRow(a.id());
        RegistryRow rowB = readRegistryRow(b.id());
        String passwordA = cipher.decrypt(a.id(), rowA.dbPassword());

        try (Connection conn =
                        DriverManager.getConnection(PostgresTestBase.url(rowA.dbName()), rowA.dbUser(), passwordA);
                Statement st = conn.createStatement();
                ResultSet rs = st.executeQuery("SELECT 1")) {
            assertThat(rs.next()).isTrue();
            assertThat(rs.getInt(1)).isEqualTo(1);
        }

        SQLException refusedB = (SQLException) catchThrowable(
                () -> DriverManager.getConnection(PostgresTestBase.url(rowB.dbName()), rowA.dbUser(), passwordA));
        assertThat((Throwable) refusedB).isNotNull();
        assertThat(refusedB.getSQLState()).isEqualTo("42501");

        SQLException refusedRegistry =
                (SQLException) catchThrowable(() -> DriverManager.getConnection(registryUrl, rowA.dbUser(), passwordA));
        assertThat((Throwable) refusedRegistry).isNotNull();
        assertThat(refusedRegistry.getSQLState()).isEqualTo("42501");
    }

    @Test
    @DisplayName(
            "AC-001.28 AC-001.32 tenant_identity is read-only for the runtime user, who is no superuser and owns nothing")
    void tenantIdentityIsReadOnlyForRuntimeUserWhoIsNoSuperuserAndOwnsNothing_AC_001_28_AC_001_32() throws Exception {
        when(signInProvisioner.provision(any(), any(), any())).thenReturn(Optional.of("org-priv"));
        when(firstAdminCreator.createFirstAdmin(any(), any())).thenReturn(UUID.randomUUID());

        WorkspaceSummary a = service.create("priv-a", "priv@iso.test", "priv.test", "Priv A");
        RegistryRow rowA = readRegistryRow(a.id());
        String passwordA = cipher.decrypt(a.id(), rowA.dbPassword());

        try (Connection conn =
                DriverManager.getConnection(PostgresTestBase.url(rowA.dbName()), rowA.dbUser(), passwordA)) {
            try (Statement st = conn.createStatement();
                    ResultSet rs = st.executeQuery("SELECT tenant_id FROM tenant_identity")) {
                assertThat(rs.next()).isTrue();
                assertThat(rs.getObject(1, UUID.class)).isEqualTo(a.id());
                assertThat(rs.next()).isFalse();
            }

            for (String dml : List.of(
                    "INSERT INTO tenant_identity (tenant_id) VALUES (gen_random_uuid())",
                    "UPDATE tenant_identity SET tenant_id = gen_random_uuid()",
                    "DELETE FROM tenant_identity",
                    "TRUNCATE TABLE tenant_identity")) {
                SQLException ex = (SQLException) catchThrowable(() -> {
                    try (Statement st = conn.createStatement()) {
                        st.execute(dml);
                    }
                });
                assertThat((Throwable) ex).as(dml).isNotNull();
                assertThat(ex.getSQLState()).as(dml).isEqualTo("42501");
            }

            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT rolsuper, rolbypassrls, rolcreatedb, rolcreaterole FROM pg_roles WHERE rolname = ?")) {
                ps.setString(1, rowA.dbUser());
                try (ResultSet rs = ps.executeQuery()) {
                    assertThat(rs.next()).isTrue();
                    assertThat(rs.getBoolean("rolsuper")).isFalse();
                    assertThat(rs.getBoolean("rolbypassrls")).isFalse();
                    assertThat(rs.getBoolean("rolcreatedb")).isFalse();
                    assertThat(rs.getBoolean("rolcreaterole")).isFalse();
                }
            }

            try (Statement st = conn.createStatement();
                    ResultSet rs = st.executeQuery(
                            "SELECT count(*) FROM pg_tables WHERE schemaname = 'public' AND tableowner = current_user")) {
                assertThat(rs.next()).isTrue();
                assertThat(rs.getInt(1)).isZero();
            }

            try (Statement st = conn.createStatement();
                    ResultSet rs = st.executeQuery(
                            "SELECT c.relname FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace "
                                    + "WHERE n.nspname = 'public' AND c.relkind = 'r' "
                                    + "AND has_table_privilege(current_user, c.oid, 'TRUNCATE')")) {
                assertThat(rs.next()).isFalse();
            }

            try (Statement st = conn.createStatement();
                    ResultSet rs = st.executeQuery(
                            "SELECT c.relname FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace "
                                    + "WHERE n.nspname = 'public' AND c.relkind = 'r' AND c.relname <> 'tenant_identity' "
                                    + "AND NOT (has_table_privilege(current_user, c.oid, 'SELECT') "
                                    + "AND has_table_privilege(current_user, c.oid, 'INSERT') "
                                    + "AND has_table_privilege(current_user, c.oid, 'UPDATE') "
                                    + "AND has_table_privilege(current_user, c.oid, 'DELETE'))")) {
                assertThat(rs.next()).isFalse();
            }
        }
    }

    @Test
    @DisplayName(
            "AC-008.4 TenantMigrator.applyAll connects as the owner user after provisioning and keeps schema_version")
    void tenantMigratorApplyAllConnectsAsOwnerAfterProvisioningAndKeepsSchemaVersion_AC_008_4() {
        when(signInProvisioner.provision(any(), any(), any())).thenReturn(Optional.of("org-mig"));
        when(firstAdminCreator.createFirstAdmin(any(), any())).thenReturn(UUID.randomUUID());

        WorkspaceSummary summary = service.create("mig-site", "mig@test.local", "mig.test", "Mig Co");

        migrator.applyAll();

        assertThat(readRegistryRow(summary.id()).schemaVersion()).isEqualTo(lastNonRunAlwaysChangeSetId());
    }

    @Test
    @DisplayName("AC-013.6 edge 57 drop removes the database and the role while the runtime user is still connected")
    void dropRemovesDatabaseAndRoleWhileRuntimeUserIsConnected_AC_013_6_edge_57() throws Exception {
        UUID id = UUID.randomUUID();
        String password = dbProvisioner.createDatabase(id);
        String dbName = expectedDbName(id);

        try (Connection open = DriverManager.getConnection(PostgresTestBase.url(dbName), dbName, password)) {
            assertThat(open.isValid(5)).isTrue();

            dbProvisioner.drop(id);

            assertThat(databaseOwner(dbName)).isEmpty();
            assertThat(roleExists(dbName)).isFalse();
        }
    }

    @ParameterizedTest(name = "step {0}")
    @ValueSource(ints = {4, 6})
    @DisplayName("edge 62 a failure whose message holds the Admin email keeps it out of the logs and the printed trace")
    void failureMessageWithAdminEmailStaysOutOfLogsAndTrace_edge_62(int failingStep, CapturedOutput output) {
        String email = "leak-step" + failingStep + "@trace.test";
        var cause = new SQLException("Detail: Key (email)=(" + email + ") already exists.", "23505");
        var failureWithEmail = new DuplicateKeyException("duplicate key for " + email, cause);
        when(signInProvisioner.provision(any(), any(), any())).thenReturn(Optional.of("org-leak"));
        if (failingStep == 4) {
            doThrow(failureWithEmail).when(registry).insert(any());
        } else {
            when(firstAdminCreator.createFirstAdmin(any(), eq(email))).thenThrow(failureWithEmail);
        }

        Throwable failure = catchThrowable(() -> service.create("leak-" + failingStep, email, "leak.test", "Leak Co"));

        assertThat(failure).hasMessageContaining("step " + failingStep);
        StringWriter trace = new StringWriter();
        failure.printStackTrace(new PrintWriter(trace));
        assertThat(trace.toString()).doesNotContainIgnoringCase(email);
        assertThat(output.getAll()).doesNotContainIgnoringCase(email);
    }

    private static String expectedDbName(UUID workspaceId) {
        return DB_PREFIX + workspaceId.toString().replace("-", "");
    }

    private Optional<String> databaseOwner(String dbName) {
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

    private boolean roleExists(String roleName) {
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

    private int countTenantChangelogRows(String dbName) throws SQLException {
        try (Connection conn = PostgresTestBase.superuserConnection(dbName);
                Statement st = conn.createStatement();
                ResultSet rs = st.executeQuery("SELECT count(*) FROM databasechangelog")) {
            rs.next();
            return rs.getInt(1);
        }
    }

    private UUID readTenantIdentity(String dbName) throws SQLException {
        try (Connection conn = PostgresTestBase.superuserConnection(dbName);
                Statement st = conn.createStatement();
                ResultSet rs = st.executeQuery("SELECT tenant_id FROM tenant_identity")) {
            assertThat(rs.next()).isTrue();
            UUID id = rs.getObject(1, UUID.class);
            assertThat(rs.next()).isFalse();
            return id;
        }
    }

    private RegistryRow readRegistryRow(UUID workspaceId) {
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

    private Optional<UUID> readEmailOwner(String email) {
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

    private static List<ChangeSet> masterChangeSets() {
        try (var resources = new ClassLoaderResourceAccessor()) {
            return ChangeLogParserFactory.getInstance()
                    .getParser(TENANT_MASTER, resources)
                    .parse(TENANT_MASTER, new ChangeLogParameters(), resources)
                    .getChangeSets();
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static String lastNonRunAlwaysChangeSetId() {
        List<ChangeSet> nonRunAlways =
                masterChangeSets().stream().filter(cs -> !cs.isAlwaysRun()).toList();
        return nonRunAlways.get(nonRunAlways.size() - 1).getId();
    }

    private static void dropProvisionedDatabasesAndRoles() throws SQLException {
        try (Connection conn = PostgresTestBase.superuserConnection("postgres")) {
            List<String> dbs = new ArrayList<>();
            try (PreparedStatement ps = conn.prepareStatement("SELECT datname FROM pg_database WHERE datname LIKE ?")) {
                ps.setString(1, DB_PREFIX + "%");
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        dbs.add(rs.getString(1));
                    }
                }
            }
            for (String db : dbs) {
                try (Statement st = conn.createStatement()) {
                    st.execute("DROP DATABASE IF EXISTS \"" + db + "\" WITH (FORCE)");
                }
            }
            List<String> roles = new ArrayList<>();
            try (PreparedStatement ps = conn.prepareStatement("SELECT rolname FROM pg_roles WHERE rolname LIKE ?")) {
                ps.setString(1, DB_PREFIX + "%");
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        roles.add(rs.getString(1));
                    }
                }
            }
            for (String role : roles) {
                try (Statement st = conn.createStatement()) {
                    st.execute("DROP ROLE IF EXISTS \"" + role + "\"");
                }
            }
        }
    }

    private record RegistryRow(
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
