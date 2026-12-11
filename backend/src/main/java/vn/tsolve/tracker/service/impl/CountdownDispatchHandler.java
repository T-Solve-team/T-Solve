package vn.tsolve.tracker.service.impl;

import org.jobrunr.jobs.lambdas.JobRequestHandler;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import vn.tsolve.tracker.dto.CountdownDispatchRequest;
import vn.tsolve.tracker.dto.CountdownJobRequest;
import vn.tsolve.worker.config.JobRunrRuntime;
import vn.tsolve.worker.service.WorkerTenantService;

/**
 * Enqueues one {@link CountdownJobRequest} per Active Workspace on each countdown tick (STORY-018). Keeps JobRunr's
 * default retries: a duplicate tick is harmless because due rows are claimed conditionally.
 */
@Component
@ConditionalOnProperty(prefix = "tsolve.worker", name = "enabled", havingValue = "true")
public class CountdownDispatchHandler implements JobRequestHandler<CountdownDispatchRequest> {

    private final WorkerTenantService tenants;
    private final JobRunrRuntime runtime;

    public CountdownDispatchHandler(WorkerTenantService tenants, JobRunrRuntime runtime) {
        this.tenants = tenants;
        this.runtime = runtime;
    }

    @Override
    public void run(CountdownDispatchRequest request) {
        tenants.activeWorkspaceIds().forEach(id -> runtime.scheduler().enqueue(new CountdownJobRequest(id)));
    }
}
