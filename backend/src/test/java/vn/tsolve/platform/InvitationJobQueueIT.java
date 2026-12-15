package vn.tsolve.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.jobrunr.jobs.mappers.JobMapper;
import org.jobrunr.utils.mapper.jackson.JacksonJsonMapper;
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
import vn.tsolve.platform.dto.WorkspaceStatus;
import vn.tsolve.platform.dto.WorkspaceSummary;
import vn.tsolve.platform.service.InvitationJobQueue;
import vn.tsolve.platform.service.WorkspaceCatalog;
import vn.tsolve.platform.service.impl.FirstAdminInvitationJobHandler;
import vn.tsolve.platform.service.impl.JobRunrInvitationJobQueue;
import vn.tsolve.platform.service.impl.WorkspaceProvisioningService;
import vn.tsolve.worker.WorkerJobsDatabase;
import vn.tsolve.worker.config.WebJobsConfiguration;
import vn.tsolve.worker.config.WorkerConfiguration;
import vn.tsolve.worker.dto.TenantJobRequest;
import vn.tsolve.worker.service.impl.CatalogWorkerTenantService;
import vn.tsolve.worker.support.FixedWorkspaceCatalog;

@ExtendWith(OutputCaptureExtension.class)
class InvitationJobQueueIT extends AbstractWorkspaceProvisioningIT {

    private static final PostgreSQLContainer<?> JOBS_DB = WorkerJobsDatabase.instance();

    @Test
    @DisplayName(
            "AC-013.17 edge 62 edge 71 create stores exactly one job after the commit with only the two ids, and the "
                    + "worker runs it once inside the new Workspace")
    void createStoresOneJobAfterCommitAndWorkerRunsItOnce_AC_013_17_edge_62_edge_71(CapturedOutput output) {
        UUID accountId = UUID.randomUUID();
        when(firstAdminCreator.createFirstAdmin(any(), any())).thenReturn(accountId);
        AtomicReference<UUID> seenFirstAdminAtQueueTime = new AtomicReference<>();
        AtomicReference<UUID> createdWorkspaceId = new AtomicReference<>();

        new ApplicationContextRunner()
                .withUserConfiguration(WebJobsConfiguration.class, JobRunrInvitationJobQueue.class)
                .withBean(TenantContext.class, () -> tenantContext)
                .withPropertyValues(jobsDatabase())
                .withPropertyValues("tsolve.worker.web-jobs-enabled=true")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    InvitationJobQueue delegate = context.getBean(InvitationJobQueue.class);
                    InvitationJobQueue wrapper = (workspaceId, id) -> {
                        seenFirstAdminAtQueueTime.set(
                                readRegistryRow(workspaceId).firstAdminAccountId());
                        delegate.queueFirstAdminInvitation(workspaceId, id);
                    };
                    WorkspaceProvisioningService provisioning = new WorkspaceProvisioningService(
                            dbProvisioner,
                            migrator,
                            registry,
                            cipher,
                            poolRegistry,
                            signInProvisioner,
                            firstAdminCreator,
                            wrapper,
                            tenantContext,
                            new DataSourceTransactionManager(registryDataSource));

                    WorkspaceSummary summary =
                            provisioning.create("inv-a", "First.Admin@Acme.test", "acme.test", "Acme");
                    createdWorkspaceId.set(summary.id());
                });

        UUID workspaceId = createdWorkspaceId.get();
        assertThat(seenFirstAdminAtQueueTime.get()).isEqualTo(accountId);
        assertThat(tenantContext.currentWorkspaceId()).isEmpty();

        List<Map<String, Object>> enqueuedRows = jobsJdbc()
                .queryForList(
                        "select state, jobasjson from jobrunr_jobs where jobasjson like ?", "%" + workspaceId + "%");
        assertThat(enqueuedRows).hasSize(1);
        assertThat(enqueuedRows.getFirst().get("state")).isEqualTo("ENQUEUED");
        String json = (String) enqueuedRows.getFirst().get("jobasjson");
        assertThat(new JobMapper(new JacksonJsonMapper())
                        .deserializeJob(json)
                        .getJobDetails()
                        .getJobParameterValues())
                .containsExactly(new TenantJobRequest(workspaceId, "platform.first-admin-invitation", accountId));
        assertThat(json)
                .doesNotContain("First.Admin@Acme.test")
                .doesNotContain("first.admin@acme.test")
                .doesNotContain("acme.test");

        new ApplicationContextRunner()
                .withInitializer(new ConfigDataApplicationContextInitializer())
                .withUserConfiguration(
                        WorkerConfiguration.class,
                        CatalogWorkerTenantService.class,
                        AcceptingKnownWorkspaces.class,
                        FirstAdminInvitationJobHandler.class)
                .withBean(
                        WorkspaceCatalog.class,
                        () -> new FixedWorkspaceCatalog(Map.of(workspaceId, WorkspaceStatus.ACTIVE)))
                .withPropertyValues(jobsDatabase())
                .withPropertyValues("spring.profiles.active=worker")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    await().atMost(Duration.ofSeconds(75)).untilAsserted(() -> {
                        List<String> handlerLines = output.getOut()
                                .lines()
                                .filter(line -> line.contains("INFO")
                                        && line.contains("FirstAdminInvitationJobHandler")
                                        && line.contains(workspaceId.toString())
                                        && line.contains(accountId.toString()))
                                .toList();
                        assertThat(handlerLines).hasSize(1);
                        String state = jobsJdbc()
                                .queryForObject(
                                        "select state from jobrunr_jobs where jobasjson like ?",
                                        String.class,
                                        "%" + workspaceId + "%");
                        assertThat(state).isEqualTo("SUCCEEDED");
                    });
                });

        assertThat(output.getAll()).doesNotContain("First.Admin@Acme.test").doesNotContain("first.admin@acme.test");
    }

    @Test
    @DisplayName(
            "AC-013.18 edge 70 with the Jobs database unreachable create keeps the Workspace and its Admin and logs "
                    + "no email")
    void createKeepsWorkspaceAndAdminWhenJobsDbUnreachable_AC_013_18_edge_70(CapturedOutput output) {
        UUID accountId = UUID.randomUUID();
        when(firstAdminCreator.createFirstAdmin(any(), any())).thenReturn(accountId);

        new ApplicationContextRunner()
                .withUserConfiguration(WebJobsConfiguration.class, JobRunrInvitationJobQueue.class)
                .withBean(TenantContext.class, () -> tenantContext)
                .withPropertyValues(
                        "tsolve.worker.web-jobs-enabled=true",
                        "tsolve.worker.jdbc-url=jdbc:postgresql://127.0.0.1:1/jobs",
                        "tsolve.worker.username=jobs",
                        "tsolve.worker.password=jobs",
                        "tsolve.worker.connection-timeout=3s")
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
                            new DataSourceTransactionManager(registryDataSource));

                    WorkspaceSummary summary = assertTimeoutPreemptively(
                            Duration.ofSeconds(30),
                            () -> provisioning.create("inv-b", "First.Admin@Acme.test", "acme.test", "Acme"));

                    UUID workspaceId = summary.id();
                    RegistryRow row = readRegistryRow(workspaceId);
                    assertThat(row.status()).isEqualTo("ACTIVE");
                    assertThat(row.firstAdminAccountId()).isEqualTo(accountId);
                    assertThat(provisionedDatabases()).contains(expectedDbName(workspaceId));
                    verify(signInProvisioner, never()).remove(any());
                });

        assertThat(output.getOut().lines()).anySatisfy(line -> assertThat(line)
                .contains("Failed to queue first-Admin invitation")
                .contains("inv-b"));
        assertThat(output.getAll()).doesNotContain("First.Admin@Acme.test").doesNotContain("first.admin@acme.test");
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
}
