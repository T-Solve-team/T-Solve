package vn.tsolve.notification.service.impl;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.identity.account.service.AccountLookupService;
import vn.tsolve.notification.dto.NotificationStored;
import vn.tsolve.notification.dto.NotificationTarget;
import vn.tsolve.notification.dto.NotificationType;
import vn.tsolve.notification.repository.NotificationRepository;
import vn.tsolve.notification.service.NotificationService;

@Service
public class NotificationServiceImpl implements NotificationService {

    private static final Logger LOG = LoggerFactory.getLogger(NotificationServiceImpl.class);
    private static final int MAX_TITLE_LENGTH = 255;
    private static final int MAX_TEXT_LENGTH = 1000;

    private final TenantContext tenant;
    private final AccountLookupService accounts;
    private final NotificationRepository repository;
    private final TransactionTemplate writeTransaction;
    private final ApplicationEventPublisher events;

    public NotificationServiceImpl(
            TenantContext tenant,
            AccountLookupService accounts,
            NotificationRepository repository,
            PlatformTransactionManager transactions,
            ApplicationEventPublisher events) {
        this.tenant = tenant;
        this.accounts = accounts;
        this.repository = repository;
        this.writeTransaction = new TransactionTemplate(transactions);
        this.writeTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.events = events;
    }

    @Override
    public void notify(
            Set<UUID> recipientAccountIds,
            NotificationType type,
            NotificationTarget target,
            String text,
            String eventKey) {
        if (recipientAccountIds.isEmpty()) {
            return;
        }

        UUID workspaceId = tenant.currentWorkspaceId()
                .orElseThrow(() -> new IllegalArgumentException("A Workspace must be bound to notify Accounts"));
        validate(type, target, text);
        NotificationTarget snapshot = withTruncatedTitle(target);
        // A consistent insert order avoids deadlocks when concurrent calls have overlapping recipients.
        List<UUID> recipients = recipientAccountIds.stream().sorted().toList();
        Runnable write = () -> store(workspaceId, recipients, type, snapshot, text, eventKey);

        if (TransactionSynchronizationManager.isActualTransactionActive()
                && TransactionSynchronizationManager.isSynchronizationActive()) {
            // Completion also covers calls made from the sender's own after-commit callbacks.
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    if (status == STATUS_COMMITTED) {
                        write.run();
                    }
                }
            });
        } else {
            write.run();
        }
    }

    private void store(
            UUID workspaceId,
            List<UUID> recipients,
            NotificationType type,
            NotificationTarget target,
            String text,
            String eventKey) {
        try {
            tenant.runIn(workspaceId, () -> {
                var stored = writeTransaction.execute(status -> recipients.stream()
                        .filter(recipient -> accounts.findActive(recipient).isPresent())
                        .flatMap(recipient -> repository
                                .insert(recipient, type, target, text, eventKey)
                                .map(row -> new NotificationStored.Entry(
                                        row.getId(),
                                        row.getRecipientAccountId(),
                                        row.getType(),
                                        row.getTarget(),
                                        row.getText(),
                                        row.getCreatedAt()))
                                .stream())
                        .toList());
                if (!stored.isEmpty()) {
                    events.publishEvent(new NotificationStored(workspaceId, stored));
                }
            });
        } catch (RuntimeException failure) {
            LOG.warn(
                    "Notification processing failed for type {}, target {}, recipient count {}",
                    type,
                    target.targetId(),
                    recipients.size());
        }
    }

    private static void validate(NotificationType type, NotificationTarget target, String text) {
        if (type == null) {
            throw new IllegalArgumentException("A notification type is required");
        }
        if (target == null
                || target.targetType() == null
                || target.targetId() == null
                || target.targetId().isBlank()
                || target.title() == null
                || target.title().isBlank()) {
            throw new IllegalArgumentException("A notification target requires a type, id and title");
        }
        if (text != null && text.codePointCount(0, text.length()) > MAX_TEXT_LENGTH) {
            throw new IllegalArgumentException("Notification text exceeds 1,000 characters");
        }
    }

    private static NotificationTarget withTruncatedTitle(NotificationTarget target) {
        String title = target.title();
        if (title.codePointCount(0, title.length()) <= MAX_TITLE_LENGTH) {
            return target;
        }
        String truncated = title.substring(0, title.offsetByCodePoints(0, MAX_TITLE_LENGTH - 1)) + "…";
        return new NotificationTarget(
                target.targetType(),
                target.targetId(),
                truncated,
                target.key(),
                target.jiraIssueKey(),
                target.projectName());
    }
}
