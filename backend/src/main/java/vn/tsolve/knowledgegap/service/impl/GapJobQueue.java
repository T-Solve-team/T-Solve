package vn.tsolve.knowledgegap.service.impl;

import java.util.Objects;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import vn.tsolve.worker.service.TenantJobService;
import vn.tsolve.worker.service.WebJobQueue;

/**
 * Queues Knowledge gap grouping jobs through {@link TenantJobService#enqueueFromRequest} when the worker is active,
 * falling back to {@link WebJobQueue} in web-only processes (AC-001.3, Edge 38).
 */
@Component
// Public only for the knowledgegap tests.
public class GapJobQueue {

    public static final String GROUP_JOB_TYPE = "knowledge-gap.group";

    private final ObjectProvider<TenantJobService> workerJobs;
    private final ObjectProvider<WebJobQueue> webJobs;

    public GapJobQueue(ObjectProvider<TenantJobService> workerJobs, ObjectProvider<WebJobQueue> webJobs) {
        this.workerJobs = workerJobs;
        this.webJobs = webJobs;
    }

    public UUID enqueueGrouping(UUID signalId) {
        Objects.requireNonNull(signalId, "signalId");
        TenantJobService worker = workerJobs.getIfAvailable();
        WebJobQueue web = webJobs.getIfAvailable();
        if (worker != null) {
            return worker.enqueueFromRequest(GROUP_JOB_TYPE, signalId);
        }
        if (web != null) {
            return web.enqueue(GROUP_JOB_TYPE, signalId);
        }
        throw new IllegalStateException("No worker job queue configured");
    }
}
