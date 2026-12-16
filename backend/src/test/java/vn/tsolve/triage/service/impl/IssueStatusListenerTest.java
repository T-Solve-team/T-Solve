package vn.tsolve.triage.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.transaction.event.TransactionalEventListenerFactory;
import vn.tsolve.tracker.dto.IssueOutcome;
import vn.tsolve.tracker.event.IssueClosedEvent;
import vn.tsolve.tracker.event.IssueReopenedEvent;
import vn.tsolve.triage.repository.IssueEmbeddingRepository;

class IssueStatusListenerTest {
    private final IssueEmbeddingRepository repository = mock(IssueEmbeddingRepository.class);
    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withBean(IssueEmbeddingRepository.class, () -> repository)
            .withBean(TransactionalEventListenerFactory.class)
            .withUserConfiguration(IssueStatusListener.class);

    @Test
    void AC_007_5_E8_handlesBothEventsEvenWhenPublishedWithoutATransaction() {
        runner.run(context -> {
            context.publishEvent(new IssueClosedEvent("VPN-2", IssueOutcome.SOLVED_AUTOMATICALLY, null));
            context.publishEvent(new IssueReopenedEvent("VPN-2", false));
            var order = inOrder(repository);
            order.verify(repository).setOpen("VPN-2", false);
            order.verify(repository).setOpen("VPN-2", true);
        });
    }

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void AC_007_5_E10_storageFailureOnlyWarnsWithKeyAndType(CapturedOutput output) {
        doThrow(new IllegalStateException("private SQL")).when(repository).setOpen("VPN-2", false);
        runner.run(
                context -> context.publishEvent(new IssueClosedEvent("VPN-2", IssueOutcome.CLOSED_NO_RESPONSE, null)));
        assertThat(output.getAll())
                .contains("WARN", "Issue status update failed for VPN-2: IllegalStateException")
                .doesNotContain("private SQL");
    }
}
