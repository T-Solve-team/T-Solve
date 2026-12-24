package vn.tsolve.ticket.service.impl;

import java.util.UUID;
import org.jobrunr.jobs.lambdas.JobRequestHandler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import vn.tsolve.ticket.dto.SolutionScopeCorrectionRequest;
import vn.tsolve.worker.service.TenantExecutionService;
import vn.tsolve.worker.service.WorkerTenantService;

/** Runs the Solution scope correction in one Workspace and logs its result for the operator (AC-011.8, AC-011.9). */
@Component
@ConditionalOnProperty(prefix = "tsolve.worker", name = "enabled", havingValue = "true")
public class SolutionScopeCorrectionHandler implements JobRequestHandler<SolutionScopeCorrectionRequest> {
    private static final Logger log = LoggerFactory.getLogger(SolutionScopeCorrectionHandler.class);

    private final WorkerTenantService tenants;
    private final TenantExecutionService execution;
    private final SolutionScopeCorrection correction;

    public SolutionScopeCorrectionHandler(
            WorkerTenantService tenants, TenantExecutionService execution, SolutionScopeCorrection correction) {
        this.tenants = tenants;
        this.execution = execution;
        this.correction = correction;
    }

    @Override
    public void run(SolutionScopeCorrectionRequest request) {
        UUID workspace = request.workspaceId();
        if (!tenants.isWorkspaceActive(workspace)) {
            log.info("Solution scope correction skipped inactive Workspace {}", workspace);
            return;
        }
        execution.runInTenant(workspace, () -> {
            SolutionScopeCorrection.Result result = correction.run();
            log.info(
                    "Solution scope correction of Workspace {}: corrected={} unchanged={} unreadable={} {}",
                    workspace,
                    result.corrected(),
                    result.unchanged(),
                    result.unreadable().size(),
                    result.unreadable());
        });
    }
}
