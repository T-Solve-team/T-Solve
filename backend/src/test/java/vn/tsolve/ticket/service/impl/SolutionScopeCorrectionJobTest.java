package vn.tsolve.ticket.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.jobrunr.scheduling.JobRequestScheduler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import vn.tsolve.ticket.dto.SolutionScopeCorrectionRequest;
import vn.tsolve.ticket.repository.TicketRepository;
import vn.tsolve.ticket.service.IssueSecurityLevels;
import vn.tsolve.worker.config.JobRunrRuntime;
import vn.tsolve.worker.service.TenantExecutionService;
import vn.tsolve.worker.service.WorkerTenantService;

/** When the Solution scope correction runs, where, and what it reports (D57, V4, V5). */
@ExtendWith(OutputCaptureExtension.class)
class SolutionScopeCorrectionJobTest {

    private static final UUID WORKSPACE = new UUID(537, 1);
    private static final UUID OTHER_WORKSPACE = new UUID(537, 2);

    private final WorkerTenantService tenants = mock(WorkerTenantService.class);
    private final TenantExecutionService execution = mock(TenantExecutionService.class);
    private final JobRunrRuntime runtime = mock(JobRunrRuntime.class);
    private final JobRequestScheduler scheduler = mock(JobRequestScheduler.class);
    private final SolutionScopeCorrection correction = mock(SolutionScopeCorrection.class);

    @BeforeEach
    void wire() {
        given(runtime.scheduler()).willReturn(scheduler);
        given(tenants.activeWorkspaceIds()).willReturn(Set.of(WORKSPACE, OTHER_WORKSPACE));
        given(tenants.isWorkspaceActive(WORKSPACE)).willReturn(true);
        willAnswer(call -> {
                    ((Runnable) call.getArgument(1)).run();
                    return null;
                })
                .given(execution)
                .runInTenant(eq(WORKSPACE), any());
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "false", "yes"})
    void queuesNothingUnlessItIsTurnedOn_AC_011_8(String enabled) {
        new SolutionScopeCorrectionRegistration(tenants, runtime, enabled).register();

        verifyNoInteractions(scheduler);
    }

    @ParameterizedTest
    @ValueSource(strings = {"true", " TRUE "})
    void queuesOneRunPerActiveWorkspaceWhenItIsTurnedOn_AC_011_8(String enabled) {
        new SolutionScopeCorrectionRegistration(tenants, runtime, enabled).register();

        verify(scheduler).enqueue(new SolutionScopeCorrectionRequest(WORKSPACE));
        verify(scheduler).enqueue(new SolutionScopeCorrectionRequest(OTHER_WORKSPACE));
        verifyNoMoreInteractions(scheduler);
        assertThat(new SolutionScopeCorrectionRequest(WORKSPACE).getJobRequestHandler())
                .isEqualTo(SolutionScopeCorrectionHandler.class);
    }

    @Test
    void listsTheIssuesItCouldNotRead_AC_011_9(CapturedOutput output) {
        given(correction.run()).willReturn(new SolutionScopeCorrection.Result(2, 5, List.of("ITSUP-7", "ITSUP-9")));

        new SolutionScopeCorrectionHandler(tenants, execution, correction)
                .run(new SolutionScopeCorrectionRequest(WORKSPACE));

        verify(execution).runInTenant(eq(WORKSPACE), any());
        assertThat(output.getAll())
                .contains(WORKSPACE.toString(), "corrected=2", "unchanged=5", "unreadable=2", "[ITSUP-7, ITSUP-9]");
    }

    @Test
    void skipsAWorkspaceThatIsNoLongerActive_AC_011_8() {
        new SolutionScopeCorrectionHandler(tenants, execution, correction)
                .run(new SolutionScopeCorrectionRequest(OTHER_WORKSPACE));

        verifyNoInteractions(execution, correction);
    }

    @Test
    void correctionRestrictsOnlySecuredIssuesAndReportsUnreadable_AC_011_8_AC_011_9() {
        TicketRepository tickets = mock(TicketRepository.class);
        IssueSecurityLevels levels = mock(IssueSecurityLevels.class);
        given(tickets.findUnrestrictedJiraIssueKeys()).willReturn(List.of("SEC-1", "OPEN-2", "ERR-3"));
        given(levels.hasSecurityLevel("SEC-1")).willReturn(Optional.of(true));
        given(levels.hasSecurityLevel("OPEN-2")).willReturn(Optional.of(false));
        given(levels.hasSecurityLevel("ERR-3")).willReturn(Optional.empty());

        SolutionScopeCorrection.Result result = new SolutionScopeCorrection(tickets, levels).run();

        assertThat(result).isEqualTo(new SolutionScopeCorrection.Result(1, 1, List.of("ERR-3")));
        verify(tickets).restrictToProject("SEC-1");
        verify(tickets, never()).restrictToProject("OPEN-2");
        verify(tickets, never()).restrictToProject("ERR-3");
    }
}
