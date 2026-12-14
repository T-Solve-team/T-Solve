package vn.tsolve.tracker.service.impl;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import vn.tsolve.worker.service.TenantJobService;
import vn.tsolve.worker.service.WebJobQueue;

class AnswerFollowUpQueueTest {

    private static final UUID ID = UUID.fromString("0c9f3e52-6a41-4d7b-8e2f-91b3c5d7a640");

    @Test
    void queuesOnTheWorkerElseTheWebQueueAndNeverThrows_E112() {
        TenantJobService worker = mock(TenantJobService.class);
        WebJobQueue web = mock(WebJobQueue.class);

        queue(Map.of("worker", worker, "web", web)).enqueue(ID, "ITSUP-1");
        verify(worker).enqueueFromRequest(AnswerFollowUpJob.TYPE, ID);
        verifyNoInteractions(web);

        queue(Map.of("web", web)).enqueue(ID, "ITSUP-1");
        verify(web).enqueue(AnswerFollowUpJob.TYPE, ID);

        given(web.enqueue(AnswerFollowUpJob.TYPE, ID)).willThrow(new IllegalStateException("queue down"));
        assertThatCode(() -> queue(Map.of("web", web)).enqueue(ID, "ITSUP-1")).doesNotThrowAnyException();
        assertThatCode(() -> queue(Map.of()).enqueue(ID, "ITSUP-1")).doesNotThrowAnyException();
    }

    private static AnswerFollowUpQueue queue(Map<String, Object> beans) {
        StaticListableBeanFactory factory = new StaticListableBeanFactory(beans);
        return new AnswerFollowUpQueue(
                factory.getBeanProvider(TenantJobService.class), factory.getBeanProvider(WebJobQueue.class));
    }
}
