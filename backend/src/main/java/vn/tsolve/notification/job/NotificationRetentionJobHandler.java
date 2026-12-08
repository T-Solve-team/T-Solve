package vn.tsolve.notification.job;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.jobrunr.jobs.annotations.Job;
import org.jobrunr.jobs.lambdas.JobRequestHandler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import vn.tsolve.notification.config.NotificationRetentionProperties;
import vn.tsolve.notification.service.NotificationRetentionService;
import vn.tsolve.notification.service.NotificationSignalService;
import vn.tsolve.worker.service.TenantExecutionService;
import vn.tsolve.worker.service.WorkerTenantService;

/**
 * Deletes the old notifications of every Active Workspace (notification AC-006.1). One cutoff for the whole run; a
 * failure in one Workspace is logged and the others still run (AC-006.3).
 */
@Component
@ConditionalOnProperty(prefix = "tsolve.worker", name = "enabled", havingValue = "true")
public class NotificationRetentionJobHandler implements JobRequestHandler<NotificationRetentionRequest> {

    private static final Logger LOG = LoggerFactory.getLogger(NotificationRetentionJobHandler.class);

    private final WorkerTenantService tenants;
    private final TenantExecutionService execution;
    private final NotificationRetentionService retention;
    private final NotificationSignalService signals;
    private final NotificationRetentionProperties properties;
    private final Clock clock;

    public NotificationRetentionJobHandler(
            WorkerTenantService tenants,
            TenantExecutionService execution,
            NotificationRetentionService retention,
            NotificationSignalService signals,
            NotificationRetentionProperties properties,
            Clock clock) {
        this.tenants = tenants;
        this.execution = execution;
        this.retention = retention;
        this.signals = signals;
        this.properties = properties;
        this.clock = clock;
    }

    @Override
    @Job(name = "Notification retention", retries = 0)
    public void run(NotificationRetentionRequest request) {
        Instant cutoff = cutoff();
        for (UUID workspaceId : tenants.activeWorkspaceIds()) {
            try {
                var unreadOwners = new AtomicReference<Set<UUID>>(Set.of());
                execution.runInTenant(workspaceId, () -> unreadOwners.set(retention.deleteCreatedBefore(cutoff)));
                // The delete has committed; the signal never fails the run (it logs its own failure).
                signals.signal(workspaceId, unreadOwners.get());
            } catch (RuntimeException failure) {
                // The message may carry database values; the class says enough.
                LOG.warn(
                        "Notification retention failed in Workspace {} ({})",
                        workspaceId,
                        failure.getClass().getSimpleName());
            }
        }
    }

    /** Nothing was created before 1970, so a retention of millions of years deletes nothing instead of overflowing. */
    private Instant cutoff() {
        Instant cutoff = clock.instant().minus(Duration.ofDays(Math.min(properties.days(), 365_000)));
        return cutoff.isBefore(Instant.EPOCH) ? Instant.EPOCH : cutoff;
    }
}
