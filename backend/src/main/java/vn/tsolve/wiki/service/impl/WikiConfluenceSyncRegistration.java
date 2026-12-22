package vn.tsolve.wiki.service.impl;

import com.fasterxml.jackson.annotation.JsonIgnore;
import org.jobrunr.jobs.lambdas.JobRequest;
import org.jobrunr.jobs.lambdas.JobRequestHandler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import vn.tsolve.wiki.config.WikiConfluenceSyncProperties;
import vn.tsolve.wiki.service.WikiConfluenceService;
import vn.tsolve.worker.config.JobRunrRuntime;
import vn.tsolve.worker.service.WorkerTenantService;

/** AC-009.5: every WIKI_CONFLUENCE_SYNC_INTERVAL minutes, queue a synchronisation of each linked Space. */
@Component
@ConditionalOnProperty(prefix = "tsolve.worker", name = "enabled", havingValue = "true")
public class WikiConfluenceSyncRegistration implements JobRequestHandler<WikiConfluenceSyncRegistration.Dispatch> {
    public static final String ID = "wiki-confluence-sync";
    private static final Logger log = LoggerFactory.getLogger(WikiConfluenceSyncRegistration.class);

    private final JobRunrRuntime runtime;
    private final WorkerTenantService tenants;
    private final WikiConfluenceService service;
    private final WikiConfluenceSyncProperties properties;

    public WikiConfluenceSyncRegistration(
            JobRunrRuntime runtime,
            WorkerTenantService tenants,
            WikiConfluenceService service,
            WikiConfluenceSyncProperties properties) {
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
                    tenants.runIn(workspaceId, service::queueRecurringSyncs);
                }
            } catch (RuntimeException failure) {
                log.warn(
                        "Could not queue recurring Confluence syncs ({})",
                        failure.getClass().getSimpleName());
            }
        }
    }

    public record Dispatch() implements JobRequest {
        @Override
        @JsonIgnore
        public Class<WikiConfluenceSyncRegistration> getJobRequestHandler() {
            return WikiConfluenceSyncRegistration.class;
        }
    }
}
