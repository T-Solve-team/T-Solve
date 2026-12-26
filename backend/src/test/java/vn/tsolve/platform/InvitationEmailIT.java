package vn.tsolve.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;
import liquibase.integration.spring.SpringLiquibase;
import org.jobrunr.jobs.Job;
import org.jobrunr.jobs.mappers.JobMapper;
import org.jobrunr.jobs.states.FailedState;
import org.jobrunr.utils.mapper.jackson.JacksonJsonMapper;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.PostgreSQLContainer;
import vn.tsolve.common.tenant.AcceptingKnownWorkspaces;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.common.tenant.ThreadLocalTenantContext;
import vn.tsolve.platform.dto.WorkspaceStatus;
import vn.tsolve.platform.dto.WorkspaceSummary;
import vn.tsolve.platform.service.AccountEmailLookup;
import vn.tsolve.platform.service.InvitationJobQueue;
import vn.tsolve.platform.service.WorkspaceCatalog;
import vn.tsolve.platform.service.impl.FirstAdminInvitationJobHandler;
import vn.tsolve.platform.service.impl.JobRunrInvitationJobQueue;
import vn.tsolve.platform.service.impl.WorkspaceProvisioningService;
import vn.tsolve.worker.WorkerJobsDatabase;
import vn.tsolve.worker.config.EmailOutboxConfiguration;
import vn.tsolve.worker.config.WebJobsConfiguration;
import vn.tsolve.worker.config.WorkerConfiguration;
import vn.tsolve.worker.service.impl.CatalogWorkerTenantService;
import vn.tsolve.worker.support.FixedWorkspaceCatalog;

/**
 * Task 8b: the worker runs the queued first-Admin invitation job and the email lands in {@code email_outbox}. The test
 * asserts the stored row, not the SMTP delivery (the worker's {@code EmailOutboxIT} covers sending).
 */
@ExtendWith(OutputCaptureExtension.class)
class InvitationEmailIT extends AbstractWorkspaceProvisioningIT {

    private static final PostgreSQLContainer<?> JOBS_DB = WorkerJobsDatabase.instance();

    private static final String ADMIN_EMAIL = "admin@bluefin-demo.io.vn";
    private static final String SITE_NAME = "bluefin-demo";
    private static final String COMPANY_NAME = "Bluefin demo";

    @BeforeAll
    static void migrateJobsDatabase() throws Exception {
        var migration = new SpringLiquibase();
        migration.setDataSource(jobsJdbc().getDataSource());
        migration.setChangeLog("classpath:db/jobs-changelog/db.changelog-master.yaml");
        migration.afterPropertiesSet();
    }

    @Test
    @DisplayName("AC-013.17 edge 62 the worker runs the queued job once inside the new Workspace and stores one outbox "
            + "email for the first Admin")
    void workerRunsTheJobOnceAndStoresOneOutboxEmail_AC_013_17_edge_62(CapturedOutput output) {
        UUID accountId = UUID.randomUUID();
        List<Optional<UUID>> boundAtLookup = new CopyOnWriteArrayList<>();
        // The binding is static, so this instance sees the Workspace the worker bound on the job thread.
        TenantContext binding = new ThreadLocalTenantContext(id -> true);
        AccountEmailLookup lookup = (workspaceId, id) -> {
            boundAtLookup.add(binding.currentWorkspaceId());
            return ADMIN_EMAIL;
        };
        UUID workspaceId = createWorkspaceAndQueueInvitation(accountId);

        try {
            runWorker(workspaceId, lookup, () -> {
                await().atMost(Duration.ofSeconds(75)).untilAsserted(() -> {
                    List<String> handlerLines = output.getOut()
                            .lines()
                            .filter(line -> line.contains("INFO")
                                    && line.contains("FirstAdminInvitationJobHandler")
                                    && line.contains(workspaceId.toString())
                                    && line.contains(accountId.toString()))
                            .toList();
                    assertThat(handlerLines).hasSize(1);
                    assertThat(jobState(workspaceId)).isEqualTo("SUCCEEDED");
                });
            });

            assertThat(boundAtLookup).containsExactly(Optional.of(workspaceId));
            List<Map<String, Object>> rows = outboxRows(workspaceId);
            assertThat(rows).hasSize(1);
            Map<String, Object> row = rows.getFirst();
            assertThat(row.get("workspace_id")).isEqualTo(workspaceId);
            assertThat(row.get("recipient")).isEqualTo(ADMIN_EMAIL);
            assertThat(row.get("subject")).isEqualTo("Your T-Solve Workspace Bluefin demo is ready");
            assertThat(((String) row.get("body_text")).lines().toList())
                    .containsExactly(
                            "Hello,",
                            "",
                            "The T-Solve Workspace \"Bluefin demo\" has been created for you, and you are its first"
                                    + " Admin.",
                            "Open the Workspace site: https://bluefin-demo.tsolve.test",
                            "Sign in with Google, using this email address.");
            assertThat(jobJson(workspaceId)).doesNotContain(ADMIN_EMAIL);
            assertThat(output.getAll()).doesNotContain(ADMIN_EMAIL);
        } finally {
            jobsJdbc().update("delete from email_outbox where workspace_id = ?", workspaceId);
        }
    }

    @Test
    @DisplayName("AC-013.18 edge 71c when the email cannot be read the job fails and JobRunr retries it")
    void failedEmailLookupFailsTheJobAndJobRunrRetriesIt_AC_013_18_edge_71c(CapturedOutput output) {
        UUID accountId = UUID.randomUUID();
        List<Integer> calls = new CopyOnWriteArrayList<>();
        AccountEmailLookup lookup = (workspaceId, id) -> {
            calls.add(calls.size() + 1);
            if (calls.size() == 1) {
                throw new IllegalStateException("no such Account in the Workspace");
            }
            return ADMIN_EMAIL;
        };
        UUID workspaceId = createWorkspaceAndQueueInvitation(accountId);

        try {
            runWorker(workspaceId, lookup, () -> {
                await().atMost(Duration.ofSeconds(75)).untilAsserted(() -> {
                    assertThat(jobState(workspaceId)).isEqualTo("SUCCEEDED");
                });
            });

            assertThat(calls).hasSize(2);
            Job job = new JobMapper(new JacksonJsonMapper()).deserializeJob(jobJson(workspaceId));
            assertThat(job.getJobStates()).anyMatch(FailedState.class::isInstance);
            assertThat(outboxRows(workspaceId)).hasSize(1);
            assertThat(jobJson(workspaceId)).doesNotContain(ADMIN_EMAIL);
            assertThat(output.getAll()).doesNotContain(ADMIN_EMAIL);
        } finally {
            jobsJdbc().update("delete from email_outbox where workspace_id = ?", workspaceId);
        }
    }

    /** The web side: {@code create} stores one job in the Jobs database after the commit, with the two ids only. */
    private UUID createWorkspaceAndQueueInvitation(UUID accountId) {
        when(firstAdminCreator.createFirstAdmin(any(), any())).thenReturn(accountId);
        AtomicReference<UUID> createdWorkspaceId = new AtomicReference<>();

        new ApplicationContextRunner()
                .withUserConfiguration(WebJobsConfiguration.class, JobRunrInvitationJobQueue.class)
                .withBean(TenantContext.class, () -> tenantContext)
                .withPropertyValues(jobsDatabase())
                .withPropertyValues("tsolve.worker.web-jobs-enabled=true")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    WorkspaceProvisioningService provisioning = new WorkspaceProvisioningService(
                            dbProvisioner,
                            migrator,
                            registry,
                            cipher,
                            poolRegistry,
                            signInProvisioner,
                            firstAdminCreator,
                            context.getBean(InvitationJobQueue.class),
                            tenantContext,
                            new DataSourceTransactionManager(registryDataSource),
                            publishedEvents::add);

                    WorkspaceSummary summary =
                            provisioning.create(SITE_NAME, ADMIN_EMAIL, "bluefin-demo.io.vn", COMPANY_NAME);
                    createdWorkspaceId.set(summary.id());
                });

        UUID workspaceId = createdWorkspaceId.get();
        assertThat(jobsJdbc()
                        .queryForObject(
                                "select count(*) from jobrunr_jobs where jobasjson like ?",
                                Integer.class,
                                "%" + workspaceId + "%"))
                .isEqualTo(1);
        return workspaceId;
    }

    /** The worker side: the real handler over the real outbox, a named catalog and the given email lookup. */
    private void runWorker(UUID workspaceId, AccountEmailLookup lookup, Runnable whileRunning) {
        new ApplicationContextRunner()
                .withInitializer(new ConfigDataApplicationContextInitializer())
                .withUserConfiguration(
                        WorkerConfiguration.class,
                        EmailOutboxConfiguration.class,
                        CatalogWorkerTenantService.class,
                        AcceptingKnownWorkspaces.class,
                        FirstAdminInvitationJobHandler.class)
                .withBean(WorkspaceCatalog.class, () -> new NamedCatalog(workspaceId))
                .withBean(AccountEmailLookup.class, () -> lookup)
                .withPropertyValues(jobsDatabase())
                .withPropertyValues(
                        "spring.profiles.active=worker", "TSOLVE_SITE_ORIGIN_TEMPLATE=https://{slug}.tsolve.test")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    whileRunning.run();
                });
    }

    private static List<Map<String, Object>> outboxRows(UUID workspaceId) {
        return new ArrayList<>(
                jobsJdbc().queryForList("select * from email_outbox where workspace_id = ?", workspaceId));
    }

    private static String jobState(UUID workspaceId) {
        return jobsJdbc()
                .queryForObject(
                        "select state from jobrunr_jobs where jobasjson like ?", String.class, "%" + workspaceId + "%");
    }

    private static String jobJson(UUID workspaceId) {
        return jobsJdbc()
                .queryForObject(
                        "select jobasjson from jobrunr_jobs where jobasjson like ?",
                        String.class,
                        "%" + workspaceId + "%");
    }

    private static String[] jobsDatabase() {
        return new String[] {
            "tsolve.worker.jdbc-url=" + JOBS_DB.getJdbcUrl(),
            "tsolve.worker.username=" + JOBS_DB.getUsername(),
            "tsolve.worker.password=" + JOBS_DB.getPassword()
        };
    }

    private static JdbcTemplate jobsJdbc() {
        return new JdbcTemplate(
                new DriverManagerDataSource(JOBS_DB.getJdbcUrl(), JOBS_DB.getUsername(), JOBS_DB.getPassword()));
    }

    /** Test-only catalog: the one new Workspace is Active, site {@code bluefin-demo}, company {@code Bluefin demo}. */
    private static final class NamedCatalog extends FixedWorkspaceCatalog {
        NamedCatalog(UUID workspaceId) {
            super(Map.of(workspaceId, WorkspaceStatus.ACTIVE));
        }

        @Override
        public Optional<WorkspaceSummary> findById(UUID workspaceId) {
            return super.findById(workspaceId)
                    .map(base -> new WorkspaceSummary(
                            base.id(),
                            SITE_NAME,
                            COMPANY_NAME,
                            base.status(),
                            base.googleDomain(),
                            Optional.empty(),
                            Optional.empty(),
                            Optional.empty()));
        }
    }
}
