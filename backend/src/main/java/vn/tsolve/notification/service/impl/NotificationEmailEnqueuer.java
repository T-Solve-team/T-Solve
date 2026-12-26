package vn.tsolve.notification.service.impl;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.identity.account.service.AccountLookupService;
import vn.tsolve.notification.dto.NotificationEmailContent;
import vn.tsolve.notification.dto.NotificationStored;
import vn.tsolve.platform.dto.WorkspaceSummary;
import vn.tsolve.platform.service.WorkspaceCatalog;
import vn.tsolve.tracker.dto.JiraAccount;
import vn.tsolve.tracker.service.JiraServiceAccount;
import vn.tsolve.worker.exception.EmailOutboxUnavailableException;
import vn.tsolve.worker.service.EmailOutboxService;

/**
 * Queues one email per stored notification of an "Email: yes" type (AC-005.1) once the notification transaction has
 * committed. A failure here never touches the stored notification (AC-005.6).
 */
@Component
public class NotificationEmailEnqueuer {

    private static final Logger LOG = LoggerFactory.getLogger(NotificationEmailEnqueuer.class);

    private final ObjectProvider<EmailOutboxService> outboxes;
    private final TenantContext tenant;
    private final AccountLookupService accounts;
    private final ObjectProvider<WorkspaceCatalog> catalog;
    private final JiraServiceAccount jira;
    private final String siteOriginTemplate;
    private final TransactionTemplate reads;
    private final NotificationEmailRenderer renderer = new NotificationEmailRenderer();

    public NotificationEmailEnqueuer(
            ObjectProvider<EmailOutboxService> outboxes,
            TenantContext tenant,
            AccountLookupService accounts,
            ObjectProvider<WorkspaceCatalog> catalog,
            JiraServiceAccount jira,
            PlatformTransactionManager transactions,
            @Value("${TSOLVE_SITE_ORIGIN_TEMPLATE:}") String siteOriginTemplate) {
        this.reads = new TransactionTemplate(transactions);
        this.reads.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.reads.setReadOnly(true);
        this.outboxes = outboxes;
        this.tenant = tenant;
        this.accounts = accounts;
        this.catalog = catalog;
        this.jira = jira;
        this.siteOriginTemplate = siteOriginTemplate;
    }

    @EventListener
    public void onStored(NotificationStored stored) {
        List<NotificationStored.Entry> emailed = stored.entries().stream()
                .filter(entry -> entry.type().sendsEmail())
                .toList();
        if (emailed.isEmpty()) {
            return;
        }
        // BUG-226: an earlier event of the same committed transaction found the outbox down; do not wait again.
        NotificationCommitBatch batch = NotificationCommitBatch.running();
        if (batch != null && batch.outageSeen()) {
            batch.outage(emailed.size());
            return;
        }
        try {
            // The Workspace captured at notify time, whatever is bound on this thread now (AC-007.2). The sender's
            // own transaction can still be bound while its after-completion callbacks run, and it would route the
            // Account reads to the sender's database, so the reads get a transaction of their own.
            tenant.runIn(
                    stored.workspaceId(),
                    () -> reads.executeWithoutResult(status -> queueAll(stored.workspaceId(), emailed)));
        } catch (RuntimeException failure) {
            emailed.forEach(NotificationEmailEnqueuer::logNotQueued);
        }
    }

    private void queueAll(UUID workspaceId, List<NotificationStored.Entry> entries) {
        EmailOutboxService outbox = outboxes.getIfAvailable();
        if (outbox == null) {
            entries.forEach(NotificationEmailEnqueuer::logNotQueued);
            return;
        }
        WorkspaceSummary workspace = safely(() -> catalog.getIfAvailable() == null
                ? null
                : catalog.getIfAvailable().findById(workspaceId).orElse(null));
        String origin = workspace == null
                ? null
                : NotificationEmailRenderer.siteOrigin(siteOriginTemplate, workspace.siteName());
        String workspaceName = workspace == null ? null : workspace.companyName();
        // A failed lookup only drops the Jira button, never the email.
        String jiraSite = safely(() -> jira.current().map(JiraAccount::siteUrl).orElse(null));
        Map<UUID, Optional<TSolveUser>> recipients = new HashMap<>();
        for (int index = 0; index < entries.size(); index++) {
            NotificationStored.Entry entry = entries.get(index);
            try {
                // Re-checked now: the Account may have been deactivated since the row was written (AC-007.4).
                TSolveUser recipient = recipients
                        .computeIfAbsent(entry.recipientAccountId(), accounts::findActive)
                        .orElse(null);
                if (recipient == null || recipient.email().isBlank()) {
                    continue;
                }
                outbox.queue(renderer.render(new NotificationEmailContent(
                        entry.type(),
                        entry.target(),
                        entry.text(),
                        recipient.email(),
                        recipient.fullName(),
                        entry.createdAt(),
                        workspaceName,
                        origin,
                        jiraSite)));
            } catch (EmailOutboxUnavailableException outage) {
                // The Jobs database is down: every further queue call would wait for a connection on the sender's
                // thread (BUG-164, BUG-226), so stop and say it once.
                NotificationCommitBatch batch = NotificationCommitBatch.running();
                if (batch != null) {
                    // The later events of this transaction are counted too; the batch logs one summary.
                    batch.outage(entries.size() - index);
                } else {
                    LOG.warn(
                            "Notification emails not queued: {} of {} (the email outbox is unavailable)",
                            entries.size() - index,
                            entries.size());
                }
                return;
            } catch (RuntimeException failure) {
                // The exception text may carry the address or the mail itself.
                logNotQueued(entry);
            }
        }
    }

    private static <T> T safely(Supplier<T> lookup) {
        try {
            return lookup.get();
        } catch (RuntimeException failure) {
            return null;
        }
    }

    private static void logNotQueued(NotificationStored.Entry entry) {
        LOG.warn("Notification email not queued for type {} and notification {}", entry.type(), entry.notificationId());
    }
}
