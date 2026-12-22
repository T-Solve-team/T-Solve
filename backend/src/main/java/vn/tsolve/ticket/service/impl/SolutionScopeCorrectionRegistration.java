package vn.tsolve.ticket.service.impl;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import vn.tsolve.ticket.dto.SolutionScopeCorrectionRequest;
import vn.tsolve.worker.config.JobRunrRuntime;
import vn.tsolve.worker.service.WorkerTenantService;

/**
 * Queues the Solution scope correction of every active Workspace when the worker starts with it turned on (D57). Off by
 * default, because a run calls Jira once per issue: an operator turns it on for one start.
 */
@Component
@ConditionalOnProperty(prefix = "tsolve.worker", name = "enabled", havingValue = "true")
public class SolutionScopeCorrectionRegistration {
    public static final String VARIABLE = "TICKET_SCOPE_CORRECTION_ENABLED";

    private final WorkerTenantService tenants;
    private final JobRunrRuntime runtime;
    private final boolean enabled;

    public SolutionScopeCorrectionRegistration(
            WorkerTenantService tenants, JobRunrRuntime runtime, @Value("${" + VARIABLE + ":}") String enabled) {
        this.tenants = tenants;
        this.runtime = runtime;
        // A blank value (`TICKET_SCOPE_CORRECTION_ENABLED=` in .env) means off.
        this.enabled = enabled != null && enabled.strip().equalsIgnoreCase("true");
    }

    @EventListener(ApplicationReadyEvent.class)
    public void register() {
        if (enabled) {
            tenants.activeWorkspaceIds()
                    .forEach(workspace -> runtime.scheduler().enqueue(new SolutionScopeCorrectionRequest(workspace)));
        }
    }
}
