package vn.tsolve.identity.service.impl;

import com.fasterxml.jackson.annotation.JsonIgnore;
import org.jobrunr.jobs.lambdas.JobRequest;
import org.jobrunr.jobs.lambdas.JobRequestHandler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import vn.tsolve.identity.config.JiraSyncProperties;
import vn.tsolve.identity.service.JiraSyncService;
import vn.tsolve.worker.config.JobRunrRuntime;
import vn.tsolve.worker.service.WorkerTenantService;

@Component
@ConditionalOnProperty(prefix = "tsolve.worker", name = "enabled", havingValue = "true")
public class JiraSyncRegistration implements JobRequestHandler<JiraSyncRegistration.Dispatch> {
    public static final String ID = "identity-jira-user-sync";
    private static final Logger log = LoggerFactory.getLogger(JiraSyncRegistration.class);

    private final JobRunrRuntime runtime;
    private final WorkerTenantService tenants;
    private final JiraSyncService service;
    private final JiraSyncProperties properties;

    public JiraSyncRegistration(
            JobRunrRuntime runtime,
            WorkerTenantService tenants,
            JiraSyncService service,
            JiraSyncProperties properties) {
        this.runtime = runtime;
        this.tenants = tenants;
        this.service = service;
        this.properties = properties;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void register() {
        if (runtime.isAutoStartup()) {
            runtime.scheduler().scheduleRecurrently(ID, properties.interval(), new Dispatch());
        }
    }

    @Override
    public void run(Dispatch request) {
        for (var workspaceId : tenants.activeWorkspaceIds()) {
            try {
                if (tenants.isWorkspaceActive(workspaceId)) {
                    tenants.runIn(workspaceId, service::queueRecurringRun);
                }
            } catch (RuntimeException failure) {
                log.warn(
                        "Could not reserve recurring Jira sync ({})",
                        failure.getClass().getSimpleName());
            }
        }
    }

    public record Dispatch() implements JobRequest {
        @Override
        @JsonIgnore
        public Class<JiraSyncRegistration> getJobRequestHandler() {
            return JiraSyncRegistration.class;
        }
    }
}
