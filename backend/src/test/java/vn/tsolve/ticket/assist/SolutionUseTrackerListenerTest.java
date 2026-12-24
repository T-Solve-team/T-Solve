package vn.tsolve.ticket.assist;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.transaction.event.TransactionalEventListenerFactory;
import vn.tsolve.ticket.service.impl.SolutionUseServiceImpl;
import vn.tsolve.ticket.service.impl.SolutionUseTrackerListener;
import vn.tsolve.tracker.dto.IssueOutcome;
import vn.tsolve.tracker.event.IssueClosedEvent;

class SolutionUseTrackerListenerTest {

    private static final UUID TICKET_ID = UUID.randomUUID();

    private final SolutionUseServiceImpl uses = mock(SolutionUseServiceImpl.class);
    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withBean(SolutionUseServiceImpl.class, () -> uses)
            .withBean(TransactionalEventListenerFactory.class)
            .withUserConfiguration(SolutionUseTrackerListener.class);

    @Test
    void recordsAutomaticUseForSolvedAutomaticallyWithBestTicketId_AC_014_3() {
        runner.run(context -> {
            context.publishEvent(new IssueClosedEvent("AUTO-1", IssueOutcome.SOLVED_AUTOMATICALLY, TICKET_ID));
            verify(uses).recordAutomaticUse("AUTO-1", TICKET_ID);
        });
    }

    @ParameterizedTest
    @EnumSource(value = IssueOutcome.class, names = "SOLVED_AUTOMATICALLY", mode = EnumSource.Mode.EXCLUDE)
    void ignoresNonSolvedAutomaticallyOutcomes_AC_014_3(IssueOutcome outcome) {
        runner.run(context -> {
            context.publishEvent(new IssueClosedEvent("AUTO-2", outcome, TICKET_ID));
            verifyNoInteractions(uses);
        });
    }

    @Test
    void ignoresNullBestTicketIdOrBlankIssueKey_AC_014_3() {
        new SolutionUseTrackerListener(uses).on(null);
        runner.run(context -> {
            context.publishEvent(new IssueClosedEvent("AUTO-3", IssueOutcome.SOLVED_AUTOMATICALLY, null));
            context.publishEvent(new IssueClosedEvent(null, IssueOutcome.SOLVED_AUTOMATICALLY, TICKET_ID));
            context.publishEvent(new IssueClosedEvent("   ", IssueOutcome.SOLVED_AUTOMATICALLY, TICKET_ID));
            verifyNoInteractions(uses);
        });
    }

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void warnsWithIssueKeyAndExceptionTypeOnlyWhenRecordingFails_AC_014_3(CapturedOutput output) {
        doThrow(new IllegalStateException("private SQL detail")).when(uses).recordAutomaticUse("AUTO-4", TICKET_ID);

        runner.run(context -> {
            context.publishEvent(new IssueClosedEvent("AUTO-4", IssueOutcome.SOLVED_AUTOMATICALLY, TICKET_ID));
        });

        assertThat(output.getAll())
                .contains("WARN", "Automatic solution use failed for AUTO-4: IllegalStateException")
                .doesNotContain("private SQL detail");
    }
}
