package vn.tsolve.review.service.impl;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.jobrunr.jobs.annotations.Job;
import org.jobrunr.jobs.lambdas.JobRequestHandler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import vn.tsolve.common.workspace.WorkingHours;
import vn.tsolve.review.dto.ReviewExpiryJobRequest;
import vn.tsolve.review.service.ReviewDeadlineNotifier;
import vn.tsolve.review.service.ReviewDeadlineService;
import vn.tsolve.review.service.ReviewExpiryService;
import vn.tsolve.worker.config.JobRunrRuntime;
import vn.tsolve.worker.service.TenantExecutionService;
import vn.tsolve.worker.service.WorkerTenantService;

@Component
@ConditionalOnProperty(prefix = "tsolve.worker", name = "enabled", havingValue = "true")
public class ReviewExpiryJobHandler implements JobRequestHandler<ReviewExpiryJobRequest> {
    public static final int MAX_ATTEMPTS = 3;
    public static final Duration RETRY_DELAY = Duration.ofMinutes(15);
    private static final Logger log = LoggerFactory.getLogger(ReviewExpiryJobHandler.class);
    private final WorkerTenantService tenants;
    private final TenantExecutionService execution;
    private final ReviewExpiryService expiry;
    private final ReviewDeadlineService deadlines;
    private final ReviewDeadlineNotifier notifier;
    private final JobRunrRuntime runtime;
    private final Clock clock;
    private final WorkingHours hours;

    public ReviewExpiryJobHandler(
            WorkerTenantService tenants,
            TenantExecutionService execution,
            ReviewExpiryService expiry,
            ReviewDeadlineService deadlines,
            ReviewDeadlineNotifier notifier,
            JobRunrRuntime runtime,
            Clock clock,
            WorkingHours hours) {
        this.tenants = tenants;
        this.execution = execution;
        this.expiry = expiry;
        this.deadlines = deadlines;
        this.notifier = notifier;
        this.runtime = runtime;
        this.clock = clock;
        this.hours = hours;
    }

    @Override
    @Job(name = "JOB-02 expire overdue tickets", retries = 0)
    public void run(ReviewExpiryJobRequest request) {
        UUID workspace = request.workspaceId();
        if (!tenants.isWorkspaceActive(workspace)) {
            log.info("JOB-02 skipped inactive Workspace {}", workspace);
            return;
        }
        try {
            Instant now = clock.instant();
            execution.runInTenant(workspace, () -> expiry.expireOverdue(today(now)));
            // The expiry transaction has committed; nothing below can undo it or make the job retry it (AC-020.5).
            notifyDeadlineNear(workspace, now);
        } catch (RuntimeException failure) {
            log.warn(
                    "JOB-02 attempt {} failed in Workspace {} with {}",
                    request.attempt(),
                    workspace,
                    failure.getClass().getName());
            if (request.attempt() < MAX_ATTEMPTS) {
                runtime.scheduler()
                        .schedule(
                                clock.instant().plus(RETRY_DELAY),
                                new ReviewExpiryJobRequest(workspace, request.attempt() + 1));
            } else {
                log.warn(
                        "JOB-02 no further attempt scheduled for Workspace {} after attempt {}",
                        workspace,
                        request.attempt());
            }
        }
    }

    /** The calendar date in the bound Workspace's time zone (D-R8). */
    private LocalDate today(Instant now) {
        return LocalDate.ofInstant(now, hours.current().timeZone());
    }

    private void notifyDeadlineNear(UUID workspace, Instant now) {
        try {
            execution.runInTenant(
                    workspace, () -> deadlines.deadlineNear(today(now)).forEach(ticket -> {
                        try {
                            notifier.deadlineNear(ticket);
                        } catch (RuntimeException failure) {
                            // The Ticket UUID and the exception class only: no reason, title or address (AC-020.5).
                            log.warn(
                                    "JOB-02 deadline notification failed for ticket {} ({})",
                                    ticket.ticketId(),
                                    failure.getClass().getSimpleName());
                        }
                    }));
        } catch (RuntimeException failure) {
            log.warn(
                    "JOB-02 deadline notices failed in Workspace {} ({})",
                    workspace,
                    failure.getClass().getSimpleName());
        }
    }
}
