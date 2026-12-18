package vn.tsolve.tracker.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import vn.tsolve.tracker.service.IssueAnswerService;

class AnswerFollowUpJobTest {

    @Test
    void finishesTheAnswerThenTheReopenOfItsRecord_E112_E125() {
        IssueAnswerService answers = mock(IssueAnswerService.class);
        IssueStatusChangesImpl statusChanges = mock(IssueStatusChangesImpl.class);
        UUID id = UUID.fromString("0c9f3e52-6a41-4d7b-8e2f-91b3c5d7a640");
        AnswerFollowUpJob job = new AnswerFollowUpJob(answers, statusChanges);

        job.execute(id);

        assertThat(job.handlerType()).isEqualTo(AnswerFollowUpJob.TYPE);
        InOrder order = inOrder(answers, statusChanges);
        order.verify(answers).finish(id);
        order.verify(statusChanges).finishReopen(id);
    }
}
