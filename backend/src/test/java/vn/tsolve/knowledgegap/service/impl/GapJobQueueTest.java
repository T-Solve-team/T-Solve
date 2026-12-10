package vn.tsolve.knowledgegap.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.knowledgegap.dto.GapSignalInput;
import vn.tsolve.knowledgegap.entity.GapSignalKind;
import vn.tsolve.knowledgegap.repository.GapVectors;
import vn.tsolve.knowledgegap.repository.KnowledgeGapSignalRepository;
import vn.tsolve.worker.service.TenantJobService;
import vn.tsolve.worker.service.WebJobQueue;

class GapJobQueueTest {

    @Test
    void workerPathUsesEnqueueFromRequestAndPrefersWorkerOverWeb_AC_001_3() {
        TenantJobService worker = mock(TenantJobService.class);
        WebJobQueue web = mock(WebJobQueue.class);
        UUID signalId = UUID.randomUUID();
        UUID jobId = UUID.randomUUID();
        when(worker.enqueueFromRequest(GapJobQueue.GROUP_JOB_TYPE, signalId)).thenReturn(jobId);

        GapJobQueue queue = new GapJobQueue(provider(TenantJobService.class, worker), provider(WebJobQueue.class, web));

        assertThat(queue.enqueueGrouping(signalId)).isEqualTo(jobId);
        verify(worker).enqueueFromRequest("knowledge-gap.group", signalId);
        verify(worker, never()).enqueue(any(), any());
        verifyNoInteractions(web);
    }

    @Test
    void webPathUsesWebJobQueueWhenWorkerIsAbsent_AC_001_3() {
        WebJobQueue web = mock(WebJobQueue.class);
        UUID signalId = UUID.randomUUID();
        UUID jobId = UUID.randomUUID();
        when(web.enqueue(GapJobQueue.GROUP_JOB_TYPE, signalId)).thenReturn(jobId);

        GapJobQueue queue = new GapJobQueue(provider(TenantJobService.class, null), provider(WebJobQueue.class, web));

        assertThat(queue.enqueueGrouping(signalId)).isEqualTo(jobId);
        verify(web).enqueue("knowledge-gap.group", signalId);
    }

    @Test
    void neitherQueueConfiguredThrowsAndRecordingLogsErrorWithoutThrowing_AC_001_7() {
        UUID signalId = UUID.randomUUID();
        UUID workspaceId = UUID.randomUUID();
        GapJobQueue queue = new GapJobQueue(provider(TenantJobService.class, null), provider(WebJobQueue.class, null));

        assertThatThrownBy(() -> queue.enqueueGrouping(signalId)).isInstanceOf(IllegalStateException.class);

        KnowledgeGapSignalRepository signals = mock(KnowledgeGapSignalRepository.class);
        PlatformTransactionManager transactionManager = mock(PlatformTransactionManager.class);
        TenantContext tenantContext = mock(TenantContext.class);
        when(transactionManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        when(tenantContext.currentWorkspaceId()).thenReturn(Optional.of(workspaceId));
        when(signals.insertIfAbsent(any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(Optional.of(signalId));

        GapSignalServiceImpl service = new GapSignalServiceImpl(
                signals,
                queue,
                transactionManager,
                provider(TenantContext.class, tenantContext),
                provider(Clock.class, null));

        Logger logger = (Logger) LoggerFactory.getLogger(GapSignalServiceImpl.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            float[] vector = new float[GapVectors.DIMENSIONS];
            vector[0] = 1f;
            service.record(new GapSignalInput(
                    GapSignalKind.ISSUE, "SUP-404", List.of(), null, "Private issue text", vector, Instant.now()));
            assertThat(appender.list).singleElement().satisfies(event -> {
                assertThat(event.getLevel()).isEqualTo(Level.ERROR);
                assertThat(event.getFormattedMessage())
                        .contains("ISSUE")
                        .contains(workspaceId.toString())
                        .doesNotContain("IllegalStateException")
                        .doesNotContain("No worker job queue configured")
                        .doesNotContain("Private issue text");
                assertThat(event.getThrowableProxy()).isNull();
            });
        } finally {
            logger.detachAppender(appender);
            appender.stop();
        }
    }

    private static <T> ObjectProvider<T> provider(Class<T> type, T bean) {
        StaticListableBeanFactory factory = new StaticListableBeanFactory();
        if (bean != null) {
            factory.addBean("bean", bean);
        }
        return factory.getBeanProvider(type);
    }
}
