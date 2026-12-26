package vn.tsolve.notification.service.impl;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import vn.tsolve.notification.dto.NotificationTarget;
import vn.tsolve.notification.dto.NotificationType;

/** One sender transaction shares an outbox outage count across Workspaces and any per-call retries (BUG-226). */
final class NotificationCommitBatch implements TransactionSynchronization {

    private static final Logger LOG = LoggerFactory.getLogger(NotificationCommitBatch.class);
    private static final ThreadLocal<NotificationCommitBatch> RUNNING = new ThreadLocal<>();

    private final Map<UUID, List<Write>> byWorkspace = new LinkedHashMap<>();
    private final BiConsumer<UUID, List<Write>> store;
    private int skipped;

    record Write(
            List<UUID> recipients, NotificationType type, NotificationTarget target, String text, String eventKey) {}

    private NotificationCommitBatch(BiConsumer<UUID, List<Write>> store) {
        this.store = store;
    }

    static void registerWrite(UUID workspaceId, Write write, BiConsumer<UUID, List<Write>> store) {
        NotificationCommitBatch batch = TransactionSynchronizationManager.getSynchronizations().stream()
                .filter(NotificationCommitBatch.class::isInstance)
                .map(NotificationCommitBatch.class::cast)
                .findFirst()
                .orElseGet(() -> {
                    var created = new NotificationCommitBatch(store);
                    TransactionSynchronizationManager.registerSynchronization(created);
                    return created;
                });
        batch.byWorkspace.computeIfAbsent(workspaceId, id -> new ArrayList<>()).add(write);
    }

    /** The batch whose write is running on this thread, or null when the event does not come from a commit. */
    static NotificationCommitBatch running() {
        return RUNNING.get();
    }

    boolean outageSeen() {
        return skipped > 0;
    }

    /** The outbox is down: {@code notQueued} emails are not attempted and are reported once at the end. */
    void outage(int notQueued) {
        skipped += notQueued;
    }

    @Override
    public void afterCompletion(int status) {
        if (status != STATUS_COMMITTED) {
            return;
        }
        NotificationCommitBatch previous = RUNNING.get();
        RUNNING.set(this);
        try {
            byWorkspace.forEach(store);
        } finally {
            if (previous == null) {
                RUNNING.remove();
            } else {
                RUNNING.set(previous);
            }
            if (skipped > 0) {
                LOG.warn("Notification emails not queued: {} (the email outbox is unavailable)", skipped);
            }
        }
    }
}
