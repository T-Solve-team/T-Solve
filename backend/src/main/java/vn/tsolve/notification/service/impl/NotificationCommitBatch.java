package vn.tsolve.notification.service.impl;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * The notifications written after one sender transaction commits (BUG-226). A batch Reject or Request Changes calls
 * {@code notify} once per ticket, so each call raises its own {@code NotificationStored} event; without a shared scope
 * every event would make its own outbox attempt, and with the Jobs database down each attempt blocks the request
 * thread for about 30 seconds. The writes of one transaction therefore share one batch: once the outbox reports an
 * outage, the email enqueuer makes no further attempt for the rest of that transaction, and the skipped emails are
 * counted in a single WARN when the last write is done. The batch ends with the transaction, so a later, unrelated
 * request tries the outbox again. The stored notification rows are never touched (AC-005.6).
 */
final class NotificationCommitBatch {

    private static final Logger LOG = LoggerFactory.getLogger(NotificationCommitBatch.class);
    private static final ThreadLocal<NotificationCommitBatch> RUNNING = new ThreadLocal<>();

    private int registered;
    private int finished;
    private int skipped;
    private boolean outage;

    /** Registers a post-commit write in the batch of the transaction bound now, creating that batch if needed. */
    static void registerWrite(Runnable write) {
        NotificationCommitBatch batch = TransactionSynchronizationManager.getSynchronizations().stream()
                .filter(Write.class::isInstance)
                .map(sync -> ((Write) sync).batch)
                .findFirst()
                .orElseGet(NotificationCommitBatch::new);
        batch.registered++;
        TransactionSynchronizationManager.registerSynchronization(batch.new Write(write));
    }

    /** The batch whose write is running on this thread, or null when the event does not come from a commit. */
    static NotificationCommitBatch running() {
        return RUNNING.get();
    }

    boolean outageSeen() {
        return outage;
    }

    /** The outbox is down: {@code notQueued} emails are not attempted and are reported once at the end. */
    void outage(int notQueued) {
        outage = true;
        skipped += notQueued;
    }

    private final class Write implements TransactionSynchronization {

        private final NotificationCommitBatch batch = NotificationCommitBatch.this;
        private final Runnable write;

        private Write(Runnable write) {
            this.write = write;
        }

        @Override
        public void afterCompletion(int status) {
            NotificationCommitBatch previous = RUNNING.get();
            RUNNING.set(batch);
            try {
                if (status == STATUS_COMMITTED) {
                    write.run();
                }
            } finally {
                if (previous == null) {
                    RUNNING.remove();
                } else {
                    RUNNING.set(previous);
                }
                finished++;
                if (finished == registered && skipped > 0) {
                    LOG.warn("Notification emails not queued: {} (the email outbox is unavailable)", skipped);
                }
            }
        }
    }
}
