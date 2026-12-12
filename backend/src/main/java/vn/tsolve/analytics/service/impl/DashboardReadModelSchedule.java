package vn.tsolve.analytics.service.impl;

import org.jobrunr.jobs.lambdas.JobRequest;
import org.jobrunr.jobs.lambdas.JobRequestHandler;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import vn.tsolve.worker.config.JobRunrRuntime;
import vn.tsolve.worker.service.WorkerTenantService;

@Component
@ConditionalOnProperty(prefix = "tsolve.worker", name = "enabled", havingValue = "true")
public class DashboardReadModelSchedule implements JobRequestHandler<DashboardReadModelSchedule.Dispatch> {
    static final String ID = "analytics-dashboard-read-model";
    static final String CRON = "0 23 * * *";
    private final JobRunrRuntime runtime;
    private final WorkerTenantService tenants;

    public DashboardReadModelSchedule(JobRunrRuntime runtime, WorkerTenantService tenants) {
        this.runtime = runtime;
        this.tenants = tenants;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void register() {
        runtime.scheduler().scheduleRecurrently(ID, CRON, DashboardPorts.DEFAULT_ZONE, new Dispatch());
    }

    @Override
    public void run(Dispatch request) {
        tenants.activeWorkspaceIds()
                .forEach(workspaceId -> runtime.scheduler().enqueue(new DashboardReadModelJob.Refresh(workspaceId)));
    }

    public record Dispatch() implements JobRequest {
        @Override
        public Class<DashboardReadModelSchedule> getJobRequestHandler() {
            return DashboardReadModelSchedule.class;
        }
    }
}
