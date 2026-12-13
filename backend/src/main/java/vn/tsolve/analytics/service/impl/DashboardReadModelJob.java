package vn.tsolve.analytics.service.impl;

import java.util.UUID;
import org.jobrunr.jobs.annotations.Job;
import org.jobrunr.jobs.lambdas.JobRequest;
import org.jobrunr.jobs.lambdas.JobRequestHandler;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import vn.tsolve.analytics.service.DashboardReadModelService;
import vn.tsolve.worker.service.TenantExecutionService;
import vn.tsolve.worker.service.WorkerTenantService;

@Component
@ConditionalOnProperty(prefix = "tsolve.worker", name = "enabled", havingValue = "true")
public class DashboardReadModelJob implements JobRequestHandler<DashboardReadModelJob.Refresh> {
    private final WorkerTenantService tenants;
    private final TenantExecutionService execution;
    private final DashboardReadModelService readModel;

    public DashboardReadModelJob(
            WorkerTenantService tenants, TenantExecutionService execution, DashboardReadModelService readModel) {
        this.tenants = tenants;
        this.execution = execution;
        this.readModel = readModel;
    }

    @Override
    @Job(name = "Refresh Knowledge Dashboard read model", retries = 2)
    public void run(Refresh request) {
        if (tenants.isWorkspaceActive(request.workspaceId())) {
            execution.runInTenant(request.workspaceId(), readModel::refresh);
        }
    }

    public record Refresh(UUID workspaceId) implements JobRequest {
        @Override
        public Class<DashboardReadModelJob> getJobRequestHandler() {
            return DashboardReadModelJob.class;
        }
    }
}
