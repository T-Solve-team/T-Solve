package vn.tsolve.platform.seed;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zaxxer.hikari.HikariDataSource;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.boot.test.context.assertj.AssertableApplicationContext;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.event.EventListener;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.mock.env.MockEnvironment;
import org.testcontainers.images.builder.Transferable;
import org.testcontainers.utility.MountableFile;
import vn.tsolve.common.audit.impl.TenantAuditLogImpl;
import vn.tsolve.common.tenant.RoutingRunner;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.identity.signin.port.WorkspaceSignInProvisioner;
import vn.tsolve.platform.config.OpsProvisioningConfig;
import vn.tsolve.platform.config.ProvisioningPortsCheck;
import vn.tsolve.platform.dto.WorkspaceReactivated;
import vn.tsolve.platform.dto.WorkspaceStatus;
import vn.tsolve.platform.dto.WorkspaceSuspended;
import vn.tsolve.platform.registry.PasswordCipher;
import vn.tsolve.platform.registry.RegistryRepository;
import vn.tsolve.platform.registry.RegistryRepository.NewWorkspace;
import vn.tsolve.platform.registry.TenantPoolRegistry;
import vn.tsolve.platform.service.FirstAdminCreator;
import vn.tsolve.platform.service.OperatorAuditTrail;
import vn.tsolve.platform.service.WorkspaceProvisioning;
import vn.tsolve.platform.service.impl.JobRunrInvitationJobQueue;
import vn.tsolve.platform.service.impl.WorkspaceProvisioningService;
import vn.tsolve.platform.tenantdb.TenantMigrator;
import vn.tsolve.platform.tenantdb.TenantMigratorConfig;
import vn.tsolve.support.PostgresTestBase;
import vn.tsolve.worker.config.WebJobsConfiguration;

/**
 * The {@code ops} runner (Task 9a, STORY-013): the real {@code ops} wiring over a Registry database of its own, the
 * Workspace server of {@link PostgresTestBase} and a Jobs database, with a test double for {@link FirstAdminCreator} (the
 * real one is {@code identity}'s). One context serves the whole class; the runner is built per test with an exit seam,
 * so no test calls {@code System.exit}.
 *
 * <p>The runner is {@code new OpsRunner(WorkspaceProvisioning, OperatorAuditTrail, Environment, IntConsumer)}: the
 * arguments are the {@code SOURCE} arguments ({@code --site acme} is two tokens), and the site address comes from
 * {@code TSOLVE_SITE_ORIGIN_TEMPLATE} in the environment.
 */
@ExtendWith(OutputCaptureExtension.class)
class OpsRunnerIT {

    private static final String KEY = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=";
    private static final String PREFIX = "tsolve_test_ws_";
    private static final String ADMIN_EMAIL = "Admin@Acme.test";

    private static final FirstAdminDouble ADMIN = new FirstAdminDouble();
    private static final EventRecorder EVENTS = new EventRecorder();

    private static String registryUrl;
    private static AssertableApplicationContext context;
    private static CountDownLatch release;
    private static Thread contextThread;

    private static final PasswordCipher CIPHER =
            new PasswordCipher(new MockEnvironment().withProperty("tsolve.registry.secret-key", KEY));

    @BeforeAll
    static void startContext() throws Exception {
        registryUrl = PostgresTestBase.emptyDatabase("ops");
        var server = PostgresTestBase.instance();
        Map<String, String> variables = new HashMap<>();
        variables.put("REGISTRY_DB_URL", registryUrl);
        variables.put("REGISTRY_DB_USER", PostgresTestBase.REGISTRY_USER);
        variables.put("REGISTRY_DB_PASSWORD", PostgresTestBase.REGISTRY_PASSWORD);
        variables.put("CATALOG_SECRET_KEY", KEY);
        variables.put("TENANT_DB_HOST", server.getHost());
        variables.put("TENANT_DB_PORT", String.valueOf(server.getMappedPort(5432)));
        variables.put("TENANT_DB_NAME_PREFIX", PREFIX);
        variables.put("TENANT_DB_TEMPLATE", PostgresTestBase.TEMPLATE_DB);
        variables.put("DB_MIGRATION_USER", PostgresTestBase.OWNER_USER);
        variables.put("DB_MIGRATION_PASSWORD", PostgresTestBase.OWNER_PASSWORD);
        variables.put("DB_HOST", server.getHost());
        variables.put("DB_PORT", String.valueOf(server.getMappedPort(5432)));
        variables.put("DB_NAME", registryUrl.substring(registryUrl.lastIndexOf('/') + 1));
        variables.put("DB_USER", PostgresTestBase.REGISTRY_USER);
        variables.put("DB_PASSWORD", PostgresTestBase.REGISTRY_PASSWORD);
        variables.put("JOBS_DB_URL", PostgresTestBase.url(PostgresTestBase.JOBS_DB));
        variables.put("JOBS_DB_USER", PostgresTestBase.JOBS_USER);
        variables.put("JOBS_DB_PASSWORD", PostgresTestBase.JOBS_PASSWORD);
        variables.put("TSOLVE_WORKER_WEB_JOBS_ENABLED", "true");
        variables.put("TSOLVE_SITE_ORIGIN_TEMPLATE", "https://{slug}.localhost");
        variables.put("TSOLVE_OPS_ACTOR", "it-tester");

        ApplicationContextRunner runner = RoutingRunner.routing(variables)
                .withPropertyValues("tsolve.registry.liquibase.enabled=true")
                .withInitializer(applicationContext ->
                        applicationContext.getEnvironment().setActiveProfiles("ops"))
                .withUserConfiguration(
                        TenantMigratorConfig.class,
                        WebJobsConfiguration.class,
                        JobRunrInvitationJobQueue.class,
                        ProvisioningPortsCheck.class,
                        OpsProvisioningConfig.class,
                        TenantAuditLogImpl.class,
                        RestoreOpsCommands.class,
                        OpsRunner.class)
                .withBean(ObjectMapper.class, ObjectMapper::new)
                .withBean(FirstAdminCreator.class, () -> ADMIN)
                .withBean(OperatorAuditTrail.class, () -> mock(OperatorAuditTrail.class))
                .withBean(WorkspaceSignInProvisioner.class, () -> mock(WorkspaceSignInProvisioner.class))
                .withBean(EventRecorder.class, () -> EVENTS);

        // ApplicationContextRunner closes the context when its consumer returns, so the consumer waits for the class
        // end.
        CompletableFuture<AssertableApplicationContext> started = new CompletableFuture<>();
        release = new CountDownLatch(1);
        contextThread = new Thread(
                () -> runner.run(startedContext -> {
                    started.complete(startedContext);
                    try {
                        release.await();
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                    }
                }),
                "ops-runner-it-context");
        contextThread.start();
        context = started.get(3, TimeUnit.MINUTES);
        assertThat(context).hasNotFailed();
    }

    @AfterAll
    static void stopContext() throws InterruptedException {
        release.countDown();
        contextThread.join(TimeUnit.MINUTES.toMillis(1));
    }

    @BeforeEach
    void resetState() throws Exception {
        ADMIN.reset();
        EVENTS.events.clear();
        try (Connection connection = registryDataSource().getConnection();
                Statement statement = connection.createStatement()) {
            statement.execute("TRUNCATE TABLE workspace_email, tenant_workspace CASCADE");
        }
        seed("taken", WorkspaceStatus.ACTIVE, "owner@taken.test", "taken.test");
    }

    @AfterEach
    void dropWorkspaceDatabases() throws SQLException {
        try (Connection connection = PostgresTestBase.superuserConnection("postgres")) {
            for (String database : names("SELECT datname FROM pg_database WHERE datname LIKE ?")) {
                try (Statement statement = connection.createStatement()) {
                    statement.execute("DROP DATABASE IF EXISTS \"" + database + "\" WITH (FORCE)");
                }
            }
            for (String role : names("SELECT rolname FROM pg_roles WHERE rolname LIKE ?")) {
                try (Statement statement = connection.createStatement()) {
                    statement.execute("DROP ROLE IF EXISTS \"" + role + "\"");
                }
            }
        }
    }

    // --- create ---------------------------------------------------------------------------------------------------

    @Test
    @DisplayName("AC-013.1 AC-013.17 create prints the site address, exits 0 and queues one invitation job")
    void createPrintsTheAddressExitsZeroAndQueuesOneInvitation_AC_013_1_AC_013_17(CapturedOutput output)
            throws Exception {
        long jobsBefore = jobsCount();
        int printedBefore = output.getAll().length();

        int exit = ops(
                "create",
                "--site",
                "acme",
                "--admin-email",
                ADMIN_EMAIL,
                "--google-domain",
                "acme.test",
                "--company-name",
                "Acme Ltd");

        assertThat(exit).isZero();
        assertThat(output.getAll().substring(printedBefore)).contains("https://acme.localhost");
        Map<String, Object> row = registryRowOf("acme");
        assertThat(row.get("status")).isEqualTo("ACTIVE");
        assertThat(row.get("company_name")).isEqualTo("Acme Ltd");
        assertThat(row.get("google_domain")).isEqualTo("acme.test");
        String dbName = (String) row.get("db_name");
        assertThat(dbName).startsWith(PREFIX);
        assertThat(databaseNames()).contains(dbName);
        assertThat(ADMIN.emails).containsExactly("admin@acme.test");
        UUID workspaceId = (UUID) row.get("workspace_id");
        List<Map<String, Object>> jobs = jobsJdbc()
                .queryForList("select state from jobrunr_jobs where jobasjson like ?", "%" + workspaceId + "%");
        assertThat(jobs).hasSize(1);
        assertThat(jobs.getFirst().get("state")).isEqualTo("ENQUEUED");
        assertThat(jobsCount()).isEqualTo(jobsBefore + 1);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("refusals")
    @DisplayName("AC-013.2 AC-013.3 AC-013.4 AC-013.5 AC-013.21 AC-013.25 AC-013.26 each refusal exits non-zero naming "
            + "the rule and creates nothing")
    void eachRefusalExitsNonZeroNamingTheRule_AC_013_2_AC_013_3_AC_013_4_AC_013_5_AC_013_21_AC_013_25_AC_013_26(
            String label, String[] args, String ruleFragment, String refusedEmail, CapturedOutput output)
            throws Exception {
        Set<String> databasesBefore = Set.copyOf(databaseNames());
        long jobsBefore = jobsCount();
        // Only what this run printed: start-up lines and earlier rows must not satisfy the check.
        int printedBefore = output.getAll().length();

        int exit = ops(args);

        String printed = output.getAll().substring(printedBefore);
        assertThat(exit).isEqualTo(1);
        assertThat(printed).containsIgnoringCase(ruleFragment);
        if (refusedEmail != null) {
            // The rule never holds the refused value, and no output holds an email (Q2).
            assertThat(printed).doesNotContainIgnoringCase(refusedEmail);
        }
        assertNothingCreated(databasesBefore, jobsBefore);
    }

    static Stream<Arguments> refusals() {
        return Stream.of(
                Arguments.of(
                        "AC-013.2 site missing",
                        create(null, "new@newco.test", "newco.test", "New Co"),
                        "RFC 1123",
                        "new@newco.test"),
                Arguments.of(
                        "AC-013.2 site Bad_Name",
                        create("Bad_Name", "new@newco.test", "newco.test", "New Co"),
                        "RFC 1123",
                        "new@newco.test"),
                Arguments.of(
                        "AC-013.2 site -acme",
                        create("-acme", "new@newco.test", "newco.test", "New Co"),
                        "RFC 1123",
                        "new@newco.test"),
                Arguments.of(
                        "AC-013.3 site admin is reserved",
                        create("admin", "new@newco.test", "newco.test", "New Co"),
                        "site name is reserved",
                        "new@newco.test"),
                Arguments.of(
                        "AC-013.3 site staging is reserved",
                        create("staging", "new@newco.test", "newco.test", "New Co"),
                        "site name is reserved",
                        "new@newco.test"),
                Arguments.of(
                        "AC-013.3 site of another Workspace",
                        create("taken", "new@newco.test", "newco.test", "New Co"),
                        "taken by another Workspace",
                        "new@newco.test"),
                Arguments.of(
                        "AC-013.4 email missing",
                        create("newco", null, "newco.test", "New Co"),
                        "missing or not a valid email",
                        null),
                Arguments.of(
                        "AC-013.4 email not an email",
                        create("newco", "not-an-email", "newco.test", "New Co"),
                        "missing or not a valid email",
                        "not-an-email"),
                Arguments.of(
                        "AC-013.5 email of another Workspace",
                        create("newco", "owner@taken.test", "newco.test", "New Co"),
                        "email belongs to another Workspace (GBR-16)",
                        "owner@taken.test"),
                Arguments.of(
                        "AC-013.21 Google domain not a domain",
                        create("newco", "new@newco.test", "no_dots", "New Co"),
                        "Google domain is missing or not a valid domain",
                        "new@newco.test"),
                Arguments.of(
                        "AC-013.25 Google domain of another Workspace",
                        create("newco", "new@newco.test", "taken.test", "New Co"),
                        "Google domain belongs to another Workspace",
                        "new@newco.test"),
                Arguments.of(
                        "AC-013.26 company name blank",
                        create("newco", "new@newco.test", "newco.test", "   "),
                        "company name must have 1 to 200 characters",
                        "new@newco.test"),
                Arguments.of(
                        "AC-013.26 company name of 201 characters",
                        create("newco", "new@newco.test", "newco.test", "x".repeat(201)),
                        "company name must have 1 to 200 characters",
                        "new@newco.test"));
    }

    @Test
    @DisplayName("AC-013.6 a failed step exits non-zero, names the step and leaves nothing")
    void aFailedStepExitsNonZeroNamesTheStepAndLeavesNothing_AC_013_6(CapturedOutput output) throws Exception {
        ADMIN.failure = new IllegalStateException("first Admin could not be created (test)");
        Set<String> databasesBefore = Set.copyOf(databaseNames());
        long jobsBefore = jobsCount();
        int printedBefore = output.getAll().length();

        int exit = ops(create("acme", ADMIN_EMAIL, "acme.test", "Acme Ltd"));

        assertThat(exit).isEqualTo(1);
        assertThat(output.getAll().substring(printedBefore)).containsIgnoringCase("step 6");
        assertThat(count("select count(*) from tenant_workspace where site_name = 'acme'"))
                .isZero();
        assertThat(count("select count(*) from workspace_email where email = 'admin@acme.test'"))
                .isZero();
        assertThat(Set.copyOf(databaseNames())).isEqualTo(databasesBefore);
        assertThat(roleNames()).isEmpty();
        assertThat(jobsCount()).isEqualTo(jobsBefore);
    }

    // --- suspend and reactivate -----------------------------------------------------------------------------------

    @Test
    @DisplayName("AC-013.7 AC-013.8 suspend then reactivate exit 0, flip the status and publish one event each")
    void suspendThenReactivateExitZeroFlipTheStatusAndPublishOnce_AC_013_7_AC_013_8() throws Exception {
        UUID id = seed("acme", WorkspaceStatus.ACTIVE, "admin@acme.test", "acme.test");

        assertThat(ops("suspend", "--site", "acme")).isZero();
        assertThat(registryRowOf("acme").get("status")).isEqualTo("SUSPENDED");
        assertThat(EVENTS.events).containsExactly(new WorkspaceSuspended(id));

        assertThat(ops("reactivate", "--site", "acme")).isZero();
        assertThat(registryRowOf("acme").get("status")).isEqualTo("ACTIVE");
        // The listener only sees events published through the context's own publisher, so this also proves the ops
        // wiring hands that publisher to the service.
        assertThat(EVENTS.events).containsExactly(new WorkspaceSuspended(id), new WorkspaceReactivated(id));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("noOps")
    @DisplayName("AC-013.9 edge 63 a no-op or an unknown site exits non-zero, says so and changes nothing")
    void aNoOpOrUnknownSiteChangesNothingAndSaysSo_AC_013_9_edge_63(
            String label,
            WorkspaceStatus seeded,
            String[] firstRun,
            String[] command,
            String messageFragment,
            CapturedOutput output)
            throws Exception {
        if (seeded != null) {
            seed("acme", seeded, "admin@acme.test", "acme.test");
        }
        if (firstRun != null) {
            assertThat(ops(firstRun)).isZero();
        }
        String statusBefore =
                seeded == null ? null : (String) registryRowOf("acme").get("status");
        int printedBefore = output.getAll().length();
        EVENTS.events.clear();

        int exit = ops(command);

        assertThat(exit).isEqualTo(1);
        // Only what this run printed: the message of the first run must not satisfy the check.
        assertThat(output.getAll().substring(printedBefore)).containsIgnoringCase(messageFragment);
        if (seeded != null) {
            assertThat(registryRowOf("acme").get("status")).isEqualTo(statusBefore);
        }
        assertThat(EVENTS.events).isEmpty();
    }

    static Stream<Arguments> noOps() {
        return Stream.of(
                Arguments.of(
                        "suspend twice",
                        WorkspaceStatus.ACTIVE,
                        new String[] {"suspend", "--site", "acme"},
                        new String[] {"suspend", "--site", "acme"},
                        "already Suspended"),
                Arguments.of(
                        "reactivate an Active Workspace",
                        WorkspaceStatus.ACTIVE,
                        null,
                        new String[] {"reactivate", "--site", "acme"},
                        "already Active"),
                Arguments.of(
                        "suspend an unknown site",
                        null,
                        null,
                        new String[] {"suspend", "--site", "nobody"},
                        "no Workspace"),
                Arguments.of(
                        "reactivate an unknown site",
                        null,
                        null,
                        new String[] {"reactivate", "--site", "nobody"},
                        "no Workspace"));
    }

    // --- resend the first-Admin invitation ------------------------------------------------------------------------

    @Test
    @DisplayName("AC-013.27 AC-013.13 edge 62 edge 96 resend-invitation exits 0 and queues one job per run")
    void resendInvitationExitsZeroAndQueuesOneJobPerRun_AC_013_27_AC_013_13_edge_62_edge_96(CapturedOutput output)
            throws Exception {
        UUID workspaceId = seed("acme", WorkspaceStatus.ACTIVE, "admin@acme.test", "acme.test");
        UUID accountId = UUID.randomUUID();
        context.getBean(RegistryRepository.class).updateFirstAdminAccountId(workspaceId, accountId);
        Map<String, Object> rowBefore = fullRegistryRowOf("acme");
        long jobsBefore = jobsCount();

        for (int run = 1; run <= 2; run++) {
            int printedBefore = output.getAll().length();

            assertThat(ops("resend-invitation", "--site", "acme")).isZero();

            assertThat(output.getAll().substring(printedBefore))
                    .containsIgnoringCase("invitation queued")
                    .doesNotContainIgnoringCase("admin@acme.test");
            assertThat(jobsCount()).isEqualTo(jobsBefore + run);
        }

        List<Map<String, Object>> jobs = jobsJdbc()
                .queryForList(
                        "select state, jobasjson from jobrunr_jobs where jobasjson like ?", "%" + workspaceId + "%");
        assertThat(jobs).hasSize(2).allSatisfy(job -> {
            assertThat(job.get("state")).isEqualTo("ENQUEUED");
            assertThat((String) job.get("jobasjson"))
                    .contains(accountId.toString())
                    .doesNotContainIgnoringCase("admin@acme.test");
        });
        assertThat(fullRegistryRowOf("acme")).isEqualTo(rowBefore);
        assertThat(ADMIN.asked).containsOnly(new SignInQuestion(workspaceId, accountId));
        assertThat(ADMIN.emails).isEmpty();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("resendRefusals")
    @DisplayName("AC-013.28 each resend refusal exits non-zero, says why and queues nothing")
    void resendRefusalsExitNonZeroAndQueueNothing_AC_013_28(
            String label,
            boolean recordedAdmin,
            boolean signedIn,
            String site,
            String messageFragment,
            CapturedOutput output)
            throws Exception {
        UUID workspaceId = seed("acme", WorkspaceStatus.ACTIVE, "admin@acme.test", "acme.test");
        if (recordedAdmin) {
            context.getBean(RegistryRepository.class).updateFirstAdminAccountId(workspaceId, UUID.randomUUID());
        }
        ADMIN.signedIn = signedIn;
        long jobsBefore = jobsCount();
        int printedBefore = output.getAll().length();

        int exit = ops("resend-invitation", "--site", site);

        assertThat(exit).isEqualTo(1);
        assertThat(output.getAll().substring(printedBefore))
                .containsIgnoringCase(messageFragment)
                .doesNotContainIgnoringCase("admin@acme.test");
        assertThat(jobsCount()).isEqualTo(jobsBefore);
    }

    @Test
    @DisplayName("BUG-508 AC-013.28 a resend that fails with IllegalStateException is not reported as a create step")
    void aFailedResendDoesNotSayProvisioningFailed_BUG_508(CapturedOutput output) throws Exception {
        UUID workspaceId = seed("acme", WorkspaceStatus.ACTIVE, "admin@acme.test", "acme.test");
        context.getBean(RegistryRepository.class).updateFirstAdminAccountId(workspaceId, UUID.randomUUID());
        ADMIN.signInFailure = new IllegalStateException("no such Account in the Workspace (test)");
        long jobsBefore = jobsCount();
        int printedBefore = output.getAll().length();

        int exit = ops("resend-invitation", "--site", "acme");

        assertThat(exit).isEqualTo(1);
        assertThat(output.getAll().substring(printedBefore))
                .contains("The command failed: IllegalStateException")
                .doesNotContain("Provisioning failed")
                .doesNotContain("Everything was undone")
                .doesNotContain("no such Account");
        assertThat(jobsCount()).isEqualTo(jobsBefore);
    }

    static Stream<Arguments> resendRefusals() {
        return Stream.of(
                Arguments.of("the first Admin has signed in", true, true, "acme", "already signed in"),
                Arguments.of("unknown site", true, false, "nobody", "no Workspace"),
                Arguments.of("no recorded first Admin", false, false, "acme", "no first Admin recorded"));
    }

    // --- restore one Workspace (STORY-017) ------------------------------------------------------------------------

    private static final String SNAPSHOT_TIME = "2026-12-20T02:03:04.123456789+07:00";

    @Test
    @DisplayName("AC-017.1 AC-017.4 edge 116 edge 117 a dump goes back as the script restores it, migrated, recorded, "
            + "still Suspended")
    void restoresTheDumpAndRecordsIt_AC_017_1_AC_017_4_edge_116_edge_117(CapturedOutput output) throws Exception {
        assertThat(ops(create("acme", ADMIN_EMAIL, "acme.test", "Acme Ltd"))).isZero();
        assertThat(ops(create("beta", "admin@beta.test", "beta.test", "Beta Ltd")))
                .isZero();
        String other = (String) registryRowOf("beta").get("db_name");
        inDatabase(other, "CREATE TABLE untouched (id int)");
        Map<String, Object> otherRow = fullRegistryRowOf("beta");
        Map<String, Object> row = registryRowOf("acme");
        UUID id = (UUID) row.get("workspace_id");
        String database = (String) row.get("db_name");
        inDatabase(database, "CREATE TABLE before_backup (id int)");
        inDatabase(database, "ALTER TABLE before_backup OWNER TO " + PostgresTestBase.OWNER_USER);
        // The runAlways changeset gets a new time when the changelog runs on the restored database.
        inDatabase(database, "UPDATE databasechangelog SET dateexecuted = '2000-01-01'");
        container("pg_dump -Fc -U \"$PGUSER\" -d " + database + " >/tmp/acme.dump");
        inDatabase(database, "CREATE TABLE after_backup (id int)");
        assertThat(ops("suspend", "--site", "acme")).isZero();
        Map<String, Object> before = fullRegistryRowOf("acme");
        int printedBefore = output.getAll().length();

        assertThat(ops("restore-preflight", "--site", "acme")).isZero();
        assertThat(output.getAll().substring(printedBefore))
                .contains("RESTORE_TARGET " + id + " " + database + " " + database);
        context.getBean("tenantDataSources", TenantPoolRegistry.class).evict(id); // the script is another process
        restoreDatabase(database, id);
        clearInvocations(context.getBean(OperatorAuditTrail.class)); // the mock is shared by the whole class
        int exit = ops(
                "restore-finish", "--site", "acme", "--snapshot-time", SNAPSHOT_TIME, "--consent-ref", "CONSENT-42");

        assertThat(exit).as(output.getAll().substring(printedBefore)).isZero();
        assertThat(fullRegistryRowOf("acme")).isEqualTo(before);
        assertThatThrownBy(() -> PostgresTestBase.superuserConnection(database + "_old"))
                .hasMessageContaining("not currently accepting connections");
        assertThat(fullRegistryRowOf("beta")).isEqualTo(otherRow);
        assertThat(tenantJdbc(other)
                        .queryForObject("select to_regclass('public.untouched') is not null", Boolean.class))
                .isTrue();
        JdbcTemplate restored = tenantJdbc(database);
        assertThat(restored.queryForObject("select to_regclass('public.before_backup') is not null", Boolean.class))
                .isTrue();
        assertThat(restored.queryForObject("select to_regclass('public.after_backup') is null", Boolean.class))
                .isTrue();
        assertThat(restored.queryForObject(
                        "select max(dateexecuted) > '2000-01-02' from databasechangelog", Boolean.class))
                .isTrue();
        assertThat(restored.queryForObject(
                        "select has_table_privilege(?, 'tenant_identity', 'SELECT') "
                                + "and not has_table_privilege(?, 'tenant_identity', 'INSERT') "
                                + "and has_table_privilege(?, 'audit_log_entry', 'INSERT')",
                        Boolean.class,
                        database,
                        database,
                        database))
                .isTrue();
        Map<String, Object> entry = restored.queryForMap(
                "select actor_email, target_id, details ->> 'snapshotTime' as at, details ->> 'consentRef' as consent "
                        + "from audit_log_entry where action = 'WORKSPACE_RESTORED'");
        assertThat(entry)
                .containsEntry("actor_email", "ops-script:it-tester")
                .containsEntry("target_id", id)
                .containsEntry("at", "2026-12-19T19:03:04.123456789Z")
                .containsEntry("consent", "CONSENT-42");
        verify(context.getBean(OperatorAuditTrail.class))
                .record("ops-script:it-tester", "restore-finish", "acme", "DONE");
        assertThat(output.getAll().substring(printedBefore))
                .doesNotContain(CIPHER.decrypt(id, (String) row.get("db_password")))
                .doesNotContain(PostgresTestBase.OWNER_PASSWORD)
                .doesNotContain("CONSENT-42")
                .doesNotContainIgnoringCase(ADMIN_EMAIL);
    }

    @Test
    @DisplayName("AC-017.1 a dump of another Workspace is refused before the live database is touched")
    void refusesTheDumpOfAnotherWorkspace_AC_017_1() throws Exception {
        assertThat(ops(create("acme", ADMIN_EMAIL, "acme.test", "Acme Ltd"))).isZero();
        String database = (String) registryRowOf("acme").get("db_name");
        container("pg_dump -Fc -U \"$PGUSER\" -d " + database + " >/tmp/acme.dump");
        inDatabase(database, "CREATE TABLE live (id int)");

        assertThatThrownBy(() -> restoreDatabase(database, UUID.randomUUID())).hasMessageContaining("tenant_identity");

        assertThat(tenantJdbc(database).queryForObject("select to_regclass('public.live') is not null", Boolean.class))
                .isTrue();
        assertThat(databaseNames()).containsExactly(database);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("restoreRefusals")
    @DisplayName("AC-017.2 AC-017.3 edge 115 each restore refusal exits non-zero, says why and changes nothing")
    void restoreRefusalsChangeNothing_AC_017_2_AC_017_3_edge_115(
            String label, WorkspaceStatus status, String[] args, String reason, CapturedOutput output)
            throws Exception {
        seed("acme", status, "admin@acme.test", "acme.test");
        Map<String, Object> before = fullRegistryRowOf("acme");
        int printedBefore = output.getAll().length();

        assertThat(ops(args)).isEqualTo(1);

        assertThat(output.getAll().substring(printedBefore)).contains(reason).doesNotContain("RESTORE_TARGET");
        assertThat(fullRegistryRowOf("acme")).isEqualTo(before);
    }

    static Stream<Arguments> restoreRefusals() {
        return Stream.of(
                Arguments.of(
                        "preflight of an Active Workspace",
                        WorkspaceStatus.ACTIVE,
                        new String[] {"restore-preflight", "--site", "acme"},
                        "suspend it first"),
                Arguments.of(
                        "preflight of an unknown site",
                        WorkspaceStatus.SUSPENDED,
                        new String[] {"restore-preflight", "--site", "nobody"},
                        "no Workspace"),
                Arguments.of(
                        "finish after a reactivation",
                        WorkspaceStatus.ACTIVE,
                        finish(SNAPSHOT_TIME, "CONSENT-42"),
                        "suspend it first"),
                Arguments.of(
                        "finish with a blank consent",
                        WorkspaceStatus.SUSPENDED,
                        finish(SNAPSHOT_TIME, " "),
                        "consent reference is required"),
                Arguments.of(
                        "finish with a bad time",
                        WorkspaceStatus.SUSPENDED,
                        finish("yesterday", "CONSENT-42"),
                        "snapshot time"));
    }

    @Test
    @DisplayName("AC-017.5 AC-017.6 a failed Audit Log write says restored but not recorded; a failed step is named")
    void aFailedFinishSaysWhatFailedAndStaysSuspended_AC_017_5_AC_017_6(CapturedOutput output) throws Exception {
        assertThat(ops(create("acme", ADMIN_EMAIL, "acme.test", "Acme Ltd"))).isZero();
        assertThat(ops("suspend", "--site", "acme")).isZero();
        String database = (String) registryRowOf("acme").get("db_name");
        var unrecorded = new RestoreOpsCommands(
                context.getBean(RegistryRepository.class),
                context.getBean(TenantMigrator.class),
                context.getBean(TenantContext.class),
                context.getBean(JdbcTemplate.class),
                (action, actor, detail) -> {
                    throw new IllegalStateException("secret-connection");
                });
        int printedBefore = output.getAll().length();

        assertThat(ops(unrecorded, finish(SNAPSHOT_TIME, "CONSENT-42"))).isEqualTo(1);

        assertThat(output.getAll().substring(printedBefore))
                .contains("done but not recorded")
                .doesNotContain("secret-connection");
        inDatabase(database, "UPDATE tenant_identity SET tenant_id = gen_random_uuid()");
        assertThat(ops(finish(SNAPSHOT_TIME, "CONSENT-42"))).isEqualTo(1);
        assertThat(output.getAll().substring(printedBefore)).contains("failed at step: tenant_identity check");
        assertThat(registryRowOf("acme").get("status")).isEqualTo("SUSPENDED");
    }

    private static String[] finish(String time, String consent) {
        return new String[] {"restore-finish", "--site", "acme", "--snapshot-time", time, "--consent-ref", consent};
    }

    @Test
    @DisplayName("AC-017.3 edge 115 an Active Workspace keeps its database at the swap")
    void anActiveWorkspaceKeepsItsDatabase_AC_017_3_edge_115() throws Exception {
        String database = dumpedAcme();
        UUID id = (UUID) registryRowOf("acme").get("workspace_id");

        assertThatThrownBy(() -> restoreDatabase(database, id)).hasMessageContaining("is ACTIVE, not Suspended");

        assertLiveAndAlone(database);
    }

    @Test
    @DisplayName("AC-017.3 edge 115 a Workspace reactivated before the swap keeps its database")
    void aReactivationBeforeTheSwapKeepsTheDatabase_AC_017_3_edge_115() throws Exception {
        String database = dumpedAcme();
        UUID id = (UUID) registryRowOf("acme").get("workspace_id");
        assertThat(ops("suspend", "--site", "acme")).isZero();

        // The reactivation holds the row lock and is not committed yet when the script first reads the status.
        CompletableFuture<Void> restore = swapWhileRowIsLocked(
                "UPDATE tenant_workspace SET status = 'ACTIVE' WHERE site_name = 'acme'", database, id, () -> {});

        assertThatThrownBy(restore::join).hasMessageContaining("is ACTIVE, not Suspended");
        assertLiveAndAlone(database);
    }

    @Test
    @DisplayName("AC-017.6 a failing second rename leaves the database under its name and open for connections")
    void aFailingSecondRenameLeavesTheDatabase_AC_017_6() throws Exception {
        String database = dumpedAcme();
        UUID id = (UUID) registryRowOf("acme").get("workspace_id");
        assertThat(ops("suspend", "--site", "acme")).isZero();
        List<Connection> held = new ArrayList<>();
        try {
            // A connection to the new copy makes its rename, the second one, fail.
            CompletableFuture<Void> restore = swapWhileRowIsLocked(
                    "UPDATE tenant_workspace SET status = status WHERE site_name = 'acme'",
                    database,
                    id,
                    () -> held.add(PostgresTestBase.superuserConnection(database + "_new")));

            assertThatThrownBy(restore::join)
                    .hasMessageContaining(database + "_new\" is being accessed by other users");
        } finally {
            for (Connection connection : held) {
                connection.close();
            }
        }
        assertLiveAndAlone(database);
    }

    @Test
    @DisplayName("AC-017.6 a script killed during the swap leaves the live database under its name and open")
    void aKilledSwapLeavesTheDatabaseOpen_AC_017_6() throws Exception {
        String database = dumpedAcme();
        UUID id = (UUID) registryRowOf("acme").get("workspace_id");
        assertThat(ops("suspend", "--site", "acme")).isZero();
        List<Connection> held = new ArrayList<>();
        try {
            // The last rename waits about five seconds for this connection: the script is in the middle of the swap.
            CompletableFuture<Void> restore = swapWhileRowIsLocked(
                    "UPDATE tenant_workspace SET status = status WHERE site_name = 'acme'",
                    database,
                    id,
                    () -> held.add(PostgresTestBase.superuserConnection(database + "_new")));
            String renaming = "select count(*) from pg_stat_activity where state = 'active' "
                    + "and pid <> pg_backend_pid() and query like 'ALTER DATABASE \"" + database + "_new\" RENAME%'";
            awaitCount(renaming, 1);
            // The script and its psql, stopped first so that none can react. The brackets keep this shell out.
            container("pids=$(grep -laE '^bash.*restore-[d]atabase|old=" + database
                    + "_[o]ld' /proc/[0-9]*/cmdline 2>/dev/null | grep -o '[0-9]\\+'); "
                    + "kill -STOP $pids && kill -9 $pids");
            assertThatThrownBy(restore::join).isNotNull();
            awaitCount(renaming, 0);
        } finally {
            for (Connection connection : held) {
                connection.close();
            }
        }
        assertThat(tenantJdbc(database).queryForObject("select to_regclass('public.live') is not null", Boolean.class))
                .isTrue();
        assertThat(databaseNames()).doesNotContain(database + "_old");
    }

    @Test
    @DisplayName("AC-017.6 a held Registry row ends the restore with a lock timeout and changes nothing")
    void aHeldRowLockEndsTheRestore_AC_017_6() throws Exception {
        String database = dumpedAcme();
        UUID id = (UUID) registryRowOf("acme").get("workspace_id");
        assertThat(ops("suspend", "--site", "acme")).isZero();
        try (Connection holder = registryDataSource().getConnection();
                Statement statement = holder.createStatement()) {
            holder.setAutoCommit(false);
            statement.execute("UPDATE tenant_workspace SET status = status WHERE site_name = 'acme'");

            CompletableFuture<Void> restore = restoreInBackground(database, id);

            assertThatThrownBy(() -> restore.get(1, TimeUnit.MINUTES)).hasStackTraceContaining("lock timeout");
            holder.rollback();
        }
        assertLiveAndAlone(database);
    }

    @Test
    @DisplayName("AC-017.6 the README's orphan commands neither list nor drop a restore's databases")
    void theReadmeOrphanCommandsLeaveARestoreAlone_AC_017_6() throws Exception {
        String orphan = PREFIX + "orphan";
        String old = PREFIX + "kept_old";
        String copy = PREFIX + "running_new";
        for (String database : List.of(orphan, old, copy)) {
            container("psql -U postgres -d postgres -c 'CREATE DATABASE " + database + "'");
        }
        String section = Files.readString(Path.of("../infra/README.md"))
                .replace("\r\n", "\n")
                .split("### Orphan databases", 2)[1];
        String[] scripts = section.split("<<'EOF'\n");
        String environment = "PREFIX=" + PREFIX + " REGISTRY_DB_NAME=" + registryDatabase();

        copyText(scripts[1].substring(0, scripts[1].indexOf("\nEOF\n")), "/tmp/orphans-list.sh");
        assertThat(container(environment + " sh /tmp/orphans-list.sh"))
                .contains(orphan)
                .doesNotContain(old, copy);

        copyText(scripts[2].substring(0, scripts[2].indexOf("\nEOF\n")), "/tmp/orphans-drop.sh");
        for (String kept : List.of(old, copy)) {
            assertThatThrownBy(() -> container(environment + " name=" + kept + " sh /tmp/orphans-drop.sh"))
                    .hasMessageContaining("refused");
        }
        container(environment + " name=" + orphan + " sh /tmp/orphans-drop.sh");
        assertThat(databaseNames()).containsExactlyInAnyOrder(old, copy);
    }

    @Test
    @DisplayName("AC-017.6 an old database that exists is never dropped: the restore refuses and changes nothing")
    void anExistingOldDatabaseIsKept_AC_017_6() throws Exception {
        String database = dumpedAcme();
        UUID id = (UUID) registryRowOf("acme").get("workspace_id");
        assertThat(ops("suspend", "--site", "acme")).isZero();
        container("psql -U postgres -d postgres -c 'CREATE DATABASE " + database + "_old'");

        assertThatThrownBy(() -> restoreDatabase(database, id)).hasMessageContaining(database + "_old exists");
        assertThatThrownBy(() -> restoreScript("--check " + database)).hasMessageContaining(database + "_old exists");

        assertThat(tenantJdbc(database).queryForObject("select to_regclass('public.live') is not null", Boolean.class))
                .isTrue();
        assertThat(databaseNames()).containsExactly(database, database + "_old");
    }

    @Test
    @DisplayName("AC-017.1 a database name too long for the suffixes is refused")
    void aTooLongDatabaseNameIsRefused_AC_017_1() {
        assertThatThrownBy(() -> restoreScript("--check " + "a".repeat(60))).hasMessageContaining("63");
    }

    @Test
    @DisplayName("AC-017.6 AC-017.7 the runbook's commands go back to the old database, or delete it")
    void theRunbookCommandsGoBackOrDelete_AC_017_6_AC_017_7() throws Exception {
        String database = dumpedAcme();
        UUID id = (UUID) registryRowOf("acme").get("workspace_id");
        inDatabase(database, "CREATE TABLE after_backup (id int)");
        assertThat(ops("suspend", "--site", "acme")).isZero();

        restoreDatabase(database, id);
        runbook("way-back", database);
        assertThat(databaseNames()).containsExactly(database);
        // Pasted a second time it stops and changes nothing: the database stays, and stays open.
        assertThatThrownBy(() -> runbook("way-back", database)).hasMessageContaining("does not exist");
        assertThat(tenantJdbc(database)
                        .queryForObject("select to_regclass('public.after_backup') is not null", Boolean.class))
                .isTrue();
        assertThat(databaseNames()).containsExactly(database);

        context.getBean("tenantDataSources", TenantPoolRegistry.class).evict(id); // the script is another process
        restoreDatabase(database, id);
        // No restore-finish ran, so the Audit Log has no entry: the old database is the only copy and stays.
        assertThatThrownBy(() -> runbook("delete-old", database)).hasMessageContaining("division by zero");
        assertThat(databaseNames()).containsExactly(database, database + "_old");

        assertThat(ops(finish(SNAPSHOT_TIME, "CONSENT-42"))).isZero();
        runbook("delete-old", database);
        assertThat(databaseNames()).containsExactly(database);
    }

    /** A new Workspace "acme" whose dump is in the container, with a table "live" that the dump does not have. */
    private static String dumpedAcme() throws Exception {
        assertThat(ops(create("acme", ADMIN_EMAIL, "acme.test", "Acme Ltd"))).isZero();
        String database = (String) registryRowOf("acme").get("db_name");
        container("pg_dump -Fc -U \"$PGUSER\" -d " + database + " >/tmp/acme.dump");
        inDatabase(database, "CREATE TABLE live (id int)");
        return database;
    }

    private static void assertLiveAndAlone(String database) {
        assertThat(tenantJdbc(database).queryForObject("select to_regclass('public.live') is not null", Boolean.class))
                .isTrue();
        assertThat(databaseNames()).containsExactly(database);
    }

    /** Starts the script while another transaction holds the Workspace's row, and commits once the script waits. */
    private static CompletableFuture<Void> swapWhileRowIsLocked(
            String lockingSql, String database, UUID id, SqlAction whileWaiting) throws Exception {
        try (Connection holder = registryDataSource().getConnection();
                Statement statement = holder.createStatement()) {
            holder.setAutoCommit(false);
            statement.execute(lockingSql);
            CompletableFuture<Void> restore = restoreInBackground(database, id);
            JdbcTemplate server = server();
            long deadline = System.nanoTime() + TimeUnit.MINUTES.toNanos(1);
            while (server.queryForObject(
                            "select count(*) from pg_stat_activity where wait_event_type = 'Lock' and datname = ?",
                            Long.class,
                            registryDatabase())
                    == 0) {
                assertThat(restore)
                        .as("the script did not wait for the Workspace's row")
                        .isNotDone();
                assertThat(System.nanoTime()).isLessThan(deadline);
                Thread.sleep(100);
            }
            whileWaiting.run();
            holder.commit();
            return restore;
        }
    }

    private interface SqlAction {
        void run() throws SQLException;
    }

    private static CompletableFuture<Void> restoreInBackground(String database, UUID id) {
        return CompletableFuture.runAsync(() -> {
            try {
                restoreDatabase(database, id);
            } catch (Exception failure) {
                throw new IllegalStateException(failure.getMessage(), failure);
            }
        });
    }

    private static JdbcTemplate server() {
        return new JdbcTemplate(new DriverManagerDataSource(
                PostgresTestBase.url("postgres"), PostgresTestBase.SUPERUSER, PostgresTestBase.SUPERUSER_PASSWORD));
    }

    private static void awaitCount(String query, long expected) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.MINUTES.toNanos(1);
        while (server().queryForObject(query, Long.class) != expected) {
            assertThat(System.nanoTime()).as(query).isLessThan(deadline);
            Thread.sleep(100);
        }
    }

    private static String registryDatabase() {
        return registryUrl.substring(registryUrl.lastIndexOf('/') + 1);
    }

    /** infra/ops/restore-database.sh, run in the database container as restore-workspace.sh runs it. */
    private static void restoreDatabase(String database, UUID id) throws Exception {
        restoreScript(database + " " + PostgresTestBase.OWNER_USER + " " + database + " " + id + " </tmp/acme.dump");
    }

    private static void restoreScript(String arguments) throws Exception {
        PostgresTestBase.instance()
                .copyFileToContainer(
                        MountableFile.forHostPath("../infra/ops/restore-database.sh"), "/tmp/restore-database.sh");
        container("REGISTRY_DB_NAME=" + registryDatabase() + " " + REAPER + " bash /tmp/restore-database.sh "
                + arguments);
    }

    /**
     * PostgreSQL is PID 1 in this container and takes a killed process it adopted for a crashed backend. This parent
     * adopts them instead (syscall 157 is prctl on x86_64, 36 is PR_SET_CHILD_SUBREAPER).
     */
    private static final String REAPER =
            "perl -e 'syscall(157, 36, 1) == 0 or die; system(@ARGV); $s = $?; " + "1 while wait() > 0; exit !!$s'";

    /** The SQL of one `psql_db ... <<'SQL' ... # name` block of the runbook, run with the variables it passes. */
    private static void runbook(String name, String database) throws Exception {
        String text = Files.readString(Path.of("../docs/runbooks/restore-workspace.md"))
                .replace("\r\n", "\n");
        var marker = Pattern.compile("(?m)^psql_db .*<<'SQL'.*# " + name + "\n").matcher(text);
        assertThat(marker.find()).as(name).isTrue();
        copyText(text.substring(marker.end(), text.indexOf("\nSQL\n", marker.end())), "/tmp/runbook.sql");
        container("psql -X -v ON_ERROR_STOP=1 -U postgres -d postgres -v db=" + database + " -v old=" + database
                + "_old -v bad=" + database + "_bad -v ref=CONSENT-42 -f /tmp/runbook.sql");
    }

    private static void copyText(String text, String path) {
        PostgresTestBase.instance().copyFileToContainer(Transferable.of(text), path);
    }

    private static String container(String command) throws Exception {
        var result = PostgresTestBase.instance().execInContainer("bash", "-c", command);
        if (result.getExitCode() != 0) {
            throw new IllegalStateException(result.getStderr());
        }
        return result.getStdout();
    }

    private static void inDatabase(String database, String sql) throws SQLException {
        try (Connection connection = PostgresTestBase.superuserConnection(database);
                Statement statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }

    private static JdbcTemplate tenantJdbc(String database) {
        return new JdbcTemplate(new DriverManagerDataSource(
                PostgresTestBase.url(database), PostgresTestBase.OWNER_USER, PostgresTestBase.OWNER_PASSWORD));
    }

    // --- what the runner does not offer ---------------------------------------------------------------------------

    @ParameterizedTest(name = "{0}")
    @MethodSource("notOffered")
    @DisplayName("AC-013.10 AC-013.1 AC-013.27 no command deletes, renames or reads, and only the four options exist: "
            + "the usage lists create, suspend, reactivate and resend-invitation")
    void offersNoCommandThatDeletesRenamesOrReadsTenantData_AC_013_10_AC_013_1(
            String label, String[] args, CapturedOutput output) throws Exception {
        Set<String> databasesBefore = Set.copyOf(databaseNames());
        long jobsBefore = jobsCount();
        // Only what this run printed: context start-up (Liquibase lines) must not be checked.
        int printedBefore = output.getAll().length();

        int exit = ops(args);

        String printed = output.getAll().substring(printedBefore);
        assertThat(exit).isEqualTo(2);
        assertThat(printed)
                .containsIgnoringCase("usage")
                .contains("create")
                .contains("suspend")
                .contains("reactivate")
                .contains("resend-invitation");
        if (args.length == 0) {
            // With no command the usage is all that is printed: it offers nothing beyond the four commands.
            assertThat(printed).doesNotContainPattern(Pattern.compile("\\b(delete|rename|drop|sql|read)\\b"));
        }
        assertNothingCreated(databasesBefore, jobsBefore);
        assertThat(WorkspaceProvisioning.class.getMethods())
                .extracting(method -> method.getName())
                .noneMatch(name -> name.matches("(delete|remove|rename|drop|read).*"));
    }

    static Stream<Arguments> notOffered() {
        return Stream.of(
                Arguments.of("delete", new String[] {"delete", "--site", "taken"}),
                Arguments.of("rename", new String[] {"rename", "--site", "taken"}),
                Arguments.of("read", new String[] {"read", "--site", "taken"}),
                Arguments.of("sql", new String[] {"sql", "--site", "taken"}),
                Arguments.of("no command", new String[] {}),
                Arguments.of("resend-invitation with no --site", new String[] {"resend-invitation"}),
                Arguments.of(
                        "resend-invitation with --admin-email",
                        new String[] {"resend-invitation", "--site", "taken", "--admin-email", "x@y.test"}),
                Arguments.of(
                        "resend-invitation with --site twice",
                        new String[] {"resend-invitation", "--site", "a", "--site", "b"}),
                Arguments.of(
                        "create with an unknown option --domain",
                        withExtra(create("newco", "new@newco.test", "newco.test", "New Co"), "--domain", "x.test")),
                Arguments.of(
                        "create with --site twice",
                        withExtra(create("newco", "new@newco.test", "newco.test", "New Co"), "--site", "other")));
    }

    // --- passwords -------------------------------------------------------------------------------------------------

    @Test
    @DisplayName("AC-013.12 edge 62 the output and the logs hold no password, no key and no email")
    void printsNoPassword_AC_013_12_edge_62(CapturedOutput output) throws Exception {
        assertThat(ops(create("acme", ADMIN_EMAIL, "acme.test", "Acme Ltd"))).isZero();
        Map<String, Object> row = registryRowOf("acme");
        String runtimePassword = CIPHER.decrypt((UUID) row.get("workspace_id"), (String) row.get("db_password"));
        ADMIN.failure = new IllegalStateException("first Admin could not be created (test)");
        assertThat(ops(create("globex", "Admin@Globex.test", "globex.test", "Globex")))
                .isEqualTo(1);

        assertThat(output.getAll())
                .doesNotContain(runtimePassword)
                .doesNotContain(PostgresTestBase.OWNER_PASSWORD)
                .doesNotContain(PostgresTestBase.REGISTRY_PASSWORD)
                .doesNotContain(PostgresTestBase.JOBS_PASSWORD)
                .doesNotContain(KEY)
                .doesNotContainIgnoringCase("admin@acme.test")
                .doesNotContainIgnoringCase("admin@globex.test");
    }

    // --- wiring ----------------------------------------------------------------------------------------------------

    @Test
    @DisplayName("AC-013.13 the ops profile starts with no web server and wires one WorkspaceProvisioning, one runner "
            + "and one Registry pool")
    void opsProfileWiresOneWorkspaceProvisioningAndNoWebServer_AC_013_13() throws Exception {
        assertThat(context).hasNotFailed();
        assertThat(context.getBeansOfType(WorkspaceProvisioning.class))
                .hasSize(1)
                .allSatisfy((name, bean) -> assertThat(bean).isInstanceOf(WorkspaceProvisioningService.class));
        assertThat(context.getBeansOfType(OpsRunner.class)).hasSize(1);
        assertThat(context.getBeansOfType(HikariDataSource.class).values())
                .filteredOn(pool -> "registry".equals(pool.getPoolName()))
                .hasSize(1);

        // application-ops.yml as Spring Boot loads it for the profile `ops`.
        List<PropertySource<?>> sources =
                new YamlPropertySourceLoader().load("ops", new ClassPathResource("application-ops.yml"));
        assertThat(sources).isNotEmpty();
        assertThat(property(sources, "spring.main.web-application-type")).isEqualTo("none");
        assertThat(property(sources, "tsolve.worker.web-jobs-enabled")).isEqualTo("true");
        assertThat(property(sources, "tsolve.worker.enabled")).isEqualTo("false");
    }

    // --- helpers ---------------------------------------------------------------------------------------------------

    private static String property(List<PropertySource<?>> sources, String name) {
        return sources.stream()
                .map(source -> source.getProperty(name))
                .filter(Objects::nonNull)
                .map(Object::toString)
                .findFirst()
                .orElse(null);
    }

    /** Runs the runner once over the given source arguments and returns the one exit code it asked for. */
    private static int ops(String... args) {
        return ops(context.getBean(RestoreOpsCommands.class), args);
    }

    private static int ops(RestoreOpsCommands restore, String... args) {
        List<Integer> exits = new ArrayList<>();
        new OpsRunner(
                        context.getBean(WorkspaceProvisioning.class),
                        restore,
                        context.getBean(OperatorAuditTrail.class),
                        context.getEnvironment(),
                        exits::add)
                .run(new DefaultApplicationArguments(args));
        assertThat(exits).as("the runner exits exactly once").hasSize(1);
        return exits.getFirst();
    }

    private static String[] create(String site, String email, String domain, String company) {
        List<String> args = new ArrayList<>(List.of("create"));
        if (site != null) {
            args.addAll(List.of("--site", site));
        }
        if (email != null) {
            args.addAll(List.of("--admin-email", email));
        }
        if (domain != null) {
            args.addAll(List.of("--google-domain", domain));
        }
        if (company != null) {
            args.addAll(List.of("--company-name", company));
        }
        return args.toArray(String[]::new);
    }

    private static String[] withExtra(String[] args, String... extra) {
        List<String> all = new ArrayList<>(List.of(args));
        all.addAll(List.of(extra));
        return all.toArray(String[]::new);
    }

    private static UUID seed(String site, WorkspaceStatus status, String email, String domain) {
        UUID id = UUID.randomUUID();
        String name = "seeded_" + id.toString().replace("-", "");
        context.getBean(RegistryRepository.class)
                .insert(new NewWorkspace(
                        id,
                        site,
                        "Company " + site,
                        status,
                        name,
                        name,
                        CIPHER.encrypt(id, "unused-runtime-password"),
                        "1",
                        domain,
                        email));
        return id;
    }

    private void assertNothingCreated(Set<String> databasesBefore, long jobsBefore) throws Exception {
        assertThat(Set.copyOf(databaseNames())).isEqualTo(databasesBefore);
        assertThat(count("select count(*) from tenant_workspace")).isEqualTo(1);
        assertThat(count("select count(*) from workspace_email")).isEqualTo(1);
        assertThat(ADMIN.emails).isEmpty();
        assertThat(jobsCount()).isEqualTo(jobsBefore);
        assertThat(EVENTS.events).isEmpty();
    }

    private static DriverManagerDataSource registryDataSource() {
        return new DriverManagerDataSource(
                registryUrl, PostgresTestBase.REGISTRY_USER, PostgresTestBase.REGISTRY_PASSWORD);
    }

    private static JdbcTemplate jobsJdbc() {
        return new JdbcTemplate(new DriverManagerDataSource(
                PostgresTestBase.url(PostgresTestBase.JOBS_DB),
                PostgresTestBase.JOBS_USER,
                PostgresTestBase.JOBS_PASSWORD));
    }

    private static long jobsCount() {
        JdbcTemplate jobs = jobsJdbc();
        Boolean exists = jobs.queryForObject("select to_regclass('public.jobrunr_jobs') is not null", Boolean.class);
        return Boolean.TRUE.equals(exists) ? jobs.queryForObject("select count(*) from jobrunr_jobs", Long.class) : 0L;
    }

    private static long count(String sql) {
        return new JdbcTemplate(registryDataSource()).queryForObject(sql, Long.class);
    }

    private static Map<String, Object> registryRowOf(String site) {
        return new JdbcTemplate(registryDataSource())
                .queryForMap(
                        "select workspace_id, status, company_name, google_domain, db_name, db_password "
                                + "from tenant_workspace where site_name = ?",
                        site);
    }

    private static Map<String, Object> fullRegistryRowOf(String site) {
        return new JdbcTemplate(registryDataSource())
                .queryForMap("select * from tenant_workspace where site_name = ?", site);
    }

    private static List<String> databaseNames() {
        return names("SELECT datname FROM pg_database WHERE datname LIKE ? ORDER BY datname");
    }

    private static List<String> roleNames() {
        return names("SELECT rolname FROM pg_roles WHERE rolname LIKE ? ORDER BY rolname");
    }

    private static List<String> names(String query) {
        try (Connection connection = PostgresTestBase.superuserConnection("postgres");
                PreparedStatement statement = connection.prepareStatement(query)) {
            statement.setString(1, PREFIX + "%");
            try (ResultSet rows = statement.executeQuery()) {
                List<String> names = new ArrayList<>();
                while (rows.next()) {
                    names.add(rows.getString(1));
                }
                return names;
            }
        } catch (SQLException failure) {
            throw new IllegalStateException(failure);
        }
    }

    /** The test double for {@link FirstAdminCreator}: it records the emails and either returns an id or throws. */
    static final class FirstAdminDouble implements FirstAdminCreator {

        final List<String> emails = new CopyOnWriteArrayList<>();
        volatile RuntimeException failure;
        final List<SignInQuestion> asked = new CopyOnWriteArrayList<>();
        volatile boolean signedIn;
        volatile RuntimeException signInFailure;

        void reset() {
            emails.clear();
            failure = null;
            asked.clear();
            signedIn = false;
            signInFailure = null;
        }

        @Override
        public UUID createFirstAdmin(UUID workspaceId, String email) {
            emails.add(email);
            if (failure != null) {
                throw failure;
            }
            return UUID.randomUUID();
        }

        @Override
        public boolean hasSignedIn(UUID workspaceId, UUID accountId) {
            asked.add(new SignInQuestion(workspaceId, accountId));
            if (signInFailure != null) {
                throw signInFailure;
            }
            return signedIn;
        }
    }

    record SignInQuestion(UUID workspaceId, UUID accountId) {}

    /** Records the two events the ops process publishes in its own context. */
    static final class EventRecorder {

        final List<Object> events = new CopyOnWriteArrayList<>();

        @EventListener
        void suspended(WorkspaceSuspended event) {
            events.add(event);
        }

        @EventListener
        void reactivated(WorkspaceReactivated event) {
            events.add(event);
        }
    }
}
