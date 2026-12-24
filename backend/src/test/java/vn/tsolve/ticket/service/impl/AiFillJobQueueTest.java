package vn.tsolve.ticket.service.impl;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import vn.tsolve.worker.service.TenantJobService;
import vn.tsolve.worker.service.WebJobQueue;

class AiFillJobQueueTest {

    private static final UUID RUN_ID = UUID.fromString("00000000-0000-0000-0000-000000000099");

    private static <T> ObjectProvider<T> empty(Class<T> type) {
        return new StaticListableBeanFactory().getBeanProvider(type);
    }

    private static <T> ObjectProvider<T> present(Class<T> type, T bean) {
        return new StaticListableBeanFactory(Map.of("bean", bean)).getBeanProvider(type);
    }

    @Test
    void enqueuesThroughWorkerWhenTenantJobServiceIsConfigured() {
        TenantJobService worker = mock(TenantJobService.class);
        WebJobQueue web = mock(WebJobQueue.class);

        new AiFillJobQueue(present(TenantJobService.class, worker), present(WebJobQueue.class, web)).enqueue(RUN_ID);

        verify(worker).enqueueFromRequest(AiFillJobQueue.JOB_TYPE, RUN_ID);
        verifyNoInteractions(web);
    }

    @Test
    void fallsBackToWebJobQueueWhenNoWorkerIsConfigured() {
        WebJobQueue web = mock(WebJobQueue.class);

        new AiFillJobQueue(empty(TenantJobService.class), present(WebJobQueue.class, web)).enqueue(RUN_ID);

        verify(web).enqueue(AiFillJobQueue.JOB_TYPE, RUN_ID);
    }

    @Test
    void throwsWhenNoJobQueueIsConfigured() {
        AiFillJobQueue queue = new AiFillJobQueue(empty(TenantJobService.class), empty(WebJobQueue.class));

        assertThatThrownBy(() -> queue.enqueue(RUN_ID))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("No worker job queue configured");
    }
}
