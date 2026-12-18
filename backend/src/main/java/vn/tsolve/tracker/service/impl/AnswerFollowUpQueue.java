package vn.tsolve.tracker.service.impl;

import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import vn.tsolve.worker.service.TenantJobService;
import vn.tsolve.worker.service.WebJobQueue;

/**
 * Queues {@link AnswerFollowUpJob} when Jira was unavailable after the Reporter's answer was recorded (edge row 112):
 * the worker's JobRunr when it runs here, else the web job queue. Never throws: the answer is already recorded and
 * the Reporter is thanked either way; an unqueued follow-up is logged.
 */
@Component
class AnswerFollowUpQueue {

    private static final Logger log = LoggerFactory.getLogger(AnswerFollowUpQueue.class);

    private final ObjectProvider<TenantJobService> workerJobs;
    private final ObjectProvider<WebJobQueue> webJobs;

    AnswerFollowUpQueue(ObjectProvider<TenantJobService> workerJobs, ObjectProvider<WebJobQueue> webJobs) {
        this.workerJobs = workerJobs;
        this.webJobs = webJobs;
    }

    void enqueue(UUID suggestionId, String issueKey) {
        try {
            TenantJobService worker = workerJobs.getIfAvailable();
            if (worker != null) {
                worker.enqueueFromRequest(AnswerFollowUpJob.TYPE, suggestionId);
                return;
            }
            WebJobQueue web = webJobs.getIfAvailable();
            if (web != null) {
                web.enqueue(AnswerFollowUpJob.TYPE, suggestionId);
                return;
            }
            log.warn("Answer follow-up not queued for {}: no job queue", issueKey);
        } catch (RuntimeException e) {
            log.warn(
                    "Answer follow-up not queued for {}: {}",
                    issueKey,
                    e.getClass().getSimpleName());
        }
    }
}
