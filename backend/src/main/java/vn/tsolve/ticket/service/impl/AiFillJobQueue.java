package vn.tsolve.ticket.service.impl;

import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import vn.tsolve.worker.service.TenantJobService;
import vn.tsolve.worker.service.WebJobQueue;

/** Queues the job of one AI fill run: in this process when it runs the worker, else through {@link WebJobQueue}. */
@Component
class AiFillJobQueue {

    static final String JOB_TYPE = "ticket-import.ai-fill";

    private final ObjectProvider<TenantJobService> workerJobs;
    private final ObjectProvider<WebJobQueue> webJobs;

    AiFillJobQueue(ObjectProvider<TenantJobService> workerJobs, ObjectProvider<WebJobQueue> webJobs) {
        this.workerJobs = workerJobs;
        this.webJobs = webJobs;
    }

    void enqueue(UUID runId) {
        TenantJobService worker = workerJobs.getIfAvailable();
        if (worker != null) {
            worker.enqueueFromRequest(JOB_TYPE, runId);
            return;
        }
        WebJobQueue web = webJobs.getIfAvailable();
        if (web == null) {
            throw new IllegalStateException("No worker job queue configured");
        }
        web.enqueue(JOB_TYPE, runId);
    }
}
