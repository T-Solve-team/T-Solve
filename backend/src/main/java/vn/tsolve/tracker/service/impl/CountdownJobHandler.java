package vn.tsolve.tracker.service.impl;

import java.time.Clock;
import java.util.UUID;
import org.jobrunr.jobs.annotations.Job;
import org.jobrunr.jobs.lambdas.JobRequestHandler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import vn.tsolve.tracker.dto.CountdownJobRequest;
import vn.tsolve.tracker.service.CountdownService;
import vn.tsolve.worker.service.TenantExecutionService;
import vn.tsolve.worker.service.WorkerTenantService;

/**
 * Runs one Issue Assist countdown tick inside the Workspace's tenant (STORY-018). Failures are logged with only the
 * Workspace id and exception class and left for the next 15-minute tick rather than retried immediately (AC-021.7).
 */
@Component
@ConditionalOnProperty(prefix = "tsolve.worker", name = "enabled", havingValue = "true")
public class CountdownJobHandler implements JobRequestHandler<CountdownJobRequest> {

    private static final Logger log = LoggerFactory.getLogger(CountdownJobHandler.class);

    private final WorkerTenantService tenants;
    private final TenantExecutionService execution;
    private final CountdownService countdown;
    private final Clock clock;

    @Autowired
    public CountdownJobHandler(
            WorkerTenantService tenants,
            TenantExecutionService execution,
            CountdownService countdown,
            ObjectProvider<Clock> clock) {
        this(tenants, execution, countdown, clock.getIfAvailable(Clock::systemUTC));
    }

    CountdownJobHandler(
            WorkerTenantService tenants, TenantExecutionService execution, CountdownService countdown, Clock clock) {
        this.tenants = tenants;
        this.execution = execution;
        this.countdown = countdown;
        this.clock = clock;
    }

    @Override
    @Job(name = "tracker countdown", retries = 0)
    public void run(CountdownJobRequest request) {
        UUID workspace = request.workspaceId();
        if (workspace == null || !tenants.isWorkspaceActive(workspace)) {
            log.info("Tracker countdown skipped inactive Workspace {}", workspace);
            return;
        }
        try {
            execution.runInTenant(workspace, () -> countdown.tick(clock.instant()));
        } catch (RuntimeException failure) {
            log.warn(
                    "Tracker countdown failed in Workspace {} with {}",
                    workspace,
                    failure.getClass().getName());
        }
    }
}
