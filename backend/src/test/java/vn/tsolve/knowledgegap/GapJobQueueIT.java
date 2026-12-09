package vn.tsolve.knowledgegap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.jobrunr.jobs.mappers.JobMapper;
import org.jobrunr.utils.mapper.jackson.JacksonJsonMapper;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import vn.tsolve.common.tenant.AcceptingKnownWorkspaces;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.knowledgegap.dto.GapSignalInput;
import vn.tsolve.knowledgegap.entity.GapSignalKind;
import vn.tsolve.knowledgegap.repository.GapVectors;
import vn.tsolve.knowledgegap.repository.KnowledgeGapSignalRepository;
import vn.tsolve.knowledgegap.service.GapSignalService;
import vn.tsolve.knowledgegap.service.impl.GapJobQueue;
import vn.tsolve.knowledgegap.service.impl.GapSignalServiceImpl;
import vn.tsolve.platform.dto.WorkspaceStatus;
import vn.tsolve.platform.service.WorkspaceCatalog;
import vn.tsolve.worker.WorkerJobsDatabase;
import vn.tsolve.worker.config.WorkerConfiguration;
import vn.tsolve.worker.dto.TenantJobRequest;
import vn.tsolve.worker.service.TenantJobHandler;
import vn.tsolve.worker.service.impl.CatalogWorkerTenantService;
import vn.tsolve.worker.support.FixedWorkspaceCatalog;

/**
 * Verifies {@link GapJobQueue} against the real {@link vn.tsolve.worker.service.TenantJobService} and
 * {@link WorkerJobsDatabase} when an after-commit listener runs on an unbound thread (Edge 38).
 */
class GapJobQueueIT {

    private static final PostgreSQLContainer<?> DB = WorkerJobsDatabase.instance();

    @Test
    void queuesJobForRequestWorkspaceWhenAfterCommitRunsOnUnboundThread_Edge38_AC_001_3() {
        UUID workspaceA = UUID.randomUUID();
        UUID signalId = UUID.randomUUID();
        AtomicReference<UUID> enqueuedJobId = new AtomicReference<>();

        new ApplicationContextRunner()
                .withUserConfiguration(
                        WorkerConfiguration.class,
                        CatalogWorkerTenantService.class,
                        AcceptingKnownWorkspaces.class,
                        GapJobQueue.class,
                        GroupingHandlerStub.class,
                        AfterCommitQueueConfig.class)
                .withBean(
                        WorkspaceCatalog.class,
                        () -> new FixedWorkspaceCatalog(Map.of(workspaceA, WorkspaceStatus.ACTIVE)))
                .withPropertyValues(workerProperties())
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    TenantContext tenantContext = context.getBean(TenantContext.class);
                    assertThat(tenantContext.currentWorkspaceId()).isEmpty();

                    AfterCommitQueueListener listener = context.getBean(AfterCommitQueueListener.class);
                    ApplicationEventPublisher events = context;
                    TransactionTemplate tx = new TransactionTemplate(context.getBean(PlatformTransactionManager.class));

                    tx.executeWithoutResult(status -> events.publishEvent(new SignalCommittedEvent(signalId)));

                    assertThat(listener.ran()).isTrue();
                    assertThat(listener.unboundWhenEntered()).isTrue();
                    assertThat(tenantContext.currentWorkspaceId()).isEmpty();
                    enqueuedJobId.set(listener.jobId());
                });

        assertThat(enqueuedJobId.get()).isNotNull();
        String json = jobsJdbc()
                .queryForObject(
                        "select jobasjson from jobrunr_jobs where id::text = ?",
                        String.class,
                        enqueuedJobId.get().toString());
        assertThat(new JobMapper(new JacksonJsonMapper())
                        .deserializeJob(json)
                        .getJobDetails()
                        .getJobParameterValues())
                .containsExactly(new TenantJobRequest(workspaceA, GapJobQueue.GROUP_JOB_TYPE, signalId));
    }

    @Test
    void logsErrorAndQueuesNoJobWhenAfterCommitRunsUnboundWithoutSingleWorkspace_Edge38_AC_001_7() {
        UUID workspaceA = UUID.randomUUID();
        UUID workspaceB = UUID.randomUUID();
        UUID signalId = UUID.randomUUID();
        String secretQuestion = "Secret question never logged on unbound thread";

        KnowledgeGapSignalRepository signals = mock(KnowledgeGapSignalRepository.class);
        when(signals.insertIfAbsent(any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(Optional.of(signalId));

        Logger logger = (Logger) LoggerFactory.getLogger(GapSignalServiceImpl.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            new ApplicationContextRunner()
                    .withUserConfiguration(
                            WorkerConfiguration.class,
                            CatalogWorkerTenantService.class,
                            AcceptingKnownWorkspaces.class,
                            GapJobQueue.class,
                            GapSignalServiceImpl.class,
                            GroupingHandlerStub.class,
                            AfterCommitRecordConfig.class)
                    .withBean(KnowledgeGapSignalRepository.class, () -> signals)
                    .withBean(
                            WorkspaceCatalog.class,
                            () -> new FixedWorkspaceCatalog(
                                    Map.of(workspaceA, WorkspaceStatus.ACTIVE, workspaceB, WorkspaceStatus.ACTIVE)))
                    .withPropertyValues(workerProperties())
                    .run(context -> {
                        assertThat(context).hasNotFailed();
                        TenantContext tenantContext = context.getBean(TenantContext.class);
                        assertThat(tenantContext.currentWorkspaceId()).isEmpty();

                        AfterCommitRecordListener listener = context.getBean(AfterCommitRecordListener.class);
                        TransactionTemplate tx =
                                new TransactionTemplate(context.getBean(PlatformTransactionManager.class));
                        float[] vector = new float[GapVectors.DIMENSIONS];
                        vector[0] = 1f;
                        GapSignalInput input = new GapSignalInput(
                                GapSignalKind.CHATBOT_WEB,
                                "ans-unbound-" + signalId,
                                List.of(),
                                null,
                                secretQuestion,
                                vector,
                                Instant.now());

                        tx.executeWithoutResult(status -> context.publishEvent(new RecordSignalEvent(input)));

                        assertThat(listener.ran()).isTrue();
                        assertThat(listener.unboundWhenEntered()).isTrue();
                        assertThat(tenantContext.currentWorkspaceId()).isEmpty();
                    });

            assertThat(appender.list).singleElement().satisfies(event -> {
                assertThat(event.getLevel()).isEqualTo(Level.ERROR);
                assertThat(event.getFormattedMessage())
                        .contains("CHATBOT_WEB")
                        .contains("workspace=unbound")
                        .contains("IllegalStateException")
                        .doesNotContain(secretQuestion);
                assertThat(event.getThrowableProxy()).isNull();
            });
        } finally {
            logger.detachAppender(appender);
            appender.stop();
        }

        Integer matchingJobs = jobsJdbc()
                .queryForObject(
                        "select count(*) from jobrunr_jobs where jobasjson like ?",
                        Integer.class,
                        "%" + signalId + "%");
        assertThat(matchingJobs).isZero();
    }

    private static String[] workerProperties() {
        return new String[] {
            "tsolve.worker.enabled=true",
            "jobrunr.background-job-server.enabled=false",
            "tsolve.worker.jdbc-url=" + DB.getJdbcUrl(),
            "tsolve.worker.username=" + DB.getUsername(),
            "tsolve.worker.password=" + DB.getPassword()
        };
    }

    private static JdbcTemplate jobsJdbc() {
        return new JdbcTemplate(new DriverManagerDataSource(DB.getJdbcUrl(), DB.getUsername(), DB.getPassword()));
    }

    record SignalCommittedEvent(UUID signalId) {}

    record RecordSignalEvent(GapSignalInput input) {}

    @TestConfiguration(proxyBeanMethods = false)
    static class GroupingHandlerStub {

        @Bean
        TenantJobHandler knowledgeGapGroupStub() {
            return new TenantJobHandler() {
                @Override
                public String handlerType() {
                    return GapJobQueue.GROUP_JOB_TYPE;
                }

                @Override
                public void execute(UUID recordId) {}
            };
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    @EnableTransactionManagement
    static class AfterCommitQueueConfig {

        @Bean
        PlatformTransactionManager transactionManager() {
            return new InMemoryTransactionManager();
        }

        @Bean
        AfterCommitQueueListener afterCommitQueueListener(GapJobQueue jobQueue, TenantContext tenantContext) {
            return new AfterCommitQueueListener(jobQueue, tenantContext);
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    @EnableTransactionManagement
    static class AfterCommitRecordConfig {

        @Bean
        PlatformTransactionManager transactionManager() {
            return new InMemoryTransactionManager();
        }

        @Bean
        AfterCommitRecordListener afterCommitRecordListener(
                GapSignalService signalService, TenantContext tenantContext) {
            return new AfterCommitRecordListener(signalService, tenantContext);
        }
    }

    static class AfterCommitQueueListener {

        private final GapJobQueue jobQueue;
        private final TenantContext tenantContext;
        private final AtomicBoolean ran = new AtomicBoolean();
        private final AtomicBoolean unboundWhenEntered = new AtomicBoolean();
        private final AtomicReference<UUID> jobId = new AtomicReference<>();

        AfterCommitQueueListener(GapJobQueue jobQueue, TenantContext tenantContext) {
            this.jobQueue = jobQueue;
            this.tenantContext = tenantContext;
        }

        @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
        public void onCommitted(SignalCommittedEvent event) {
            unboundWhenEntered.set(tenantContext.currentWorkspaceId().isEmpty());
            jobId.set(jobQueue.enqueueGrouping(event.signalId()));
            ran.set(true);
        }

        boolean ran() {
            return ran.get();
        }

        boolean unboundWhenEntered() {
            return unboundWhenEntered.get();
        }

        UUID jobId() {
            return jobId.get();
        }
    }

    static class AfterCommitRecordListener {

        private final GapSignalService signalService;
        private final TenantContext tenantContext;
        private final AtomicBoolean ran = new AtomicBoolean();
        private final AtomicBoolean unboundWhenEntered = new AtomicBoolean();

        AfterCommitRecordListener(GapSignalService signalService, TenantContext tenantContext) {
            this.signalService = signalService;
            this.tenantContext = tenantContext;
        }

        @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
        public void onCommitted(RecordSignalEvent event) {
            unboundWhenEntered.set(tenantContext.currentWorkspaceId().isEmpty());
            signalService.record(event.input());
            ran.set(true);
        }

        boolean ran() {
            return ran.get();
        }

        boolean unboundWhenEntered() {
            return unboundWhenEntered.get();
        }
    }

    static class InMemoryTransactionManager extends AbstractPlatformTransactionManager {

        @Override
        protected Object doGetTransaction() {
            return new Object();
        }

        @Override
        protected void doBegin(Object transaction, TransactionDefinition definition) {}

        @Override
        protected void doCommit(DefaultTransactionStatus status) {}

        @Override
        protected void doRollback(DefaultTransactionStatus status) {}
    }
}
