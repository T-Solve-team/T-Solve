package vn.tsolve.notification.service.impl;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.notification.service.NotificationSignalService;

@Service
public class NotificationSignalServiceImpl implements NotificationSignalService {

    static final String CHANNEL = "notification_changed";
    /** Ids are 36 characters plus a comma; PostgreSQL refuses a payload of 8000 bytes or more. */
    private static final int IDS_PER_PAYLOAD = 100;

    private static final Logger LOG = LoggerFactory.getLogger(NotificationSignalServiceImpl.class);

    private final TenantContext tenant;
    private final JdbcClient jdbc;
    private final TransactionTemplate independent;

    public NotificationSignalServiceImpl(
            TenantContext tenant, JdbcClient jdbc, PlatformTransactionManager transactions) {
        this.tenant = tenant;
        this.jdbc = jdbc;
        this.independent = new TransactionTemplate(transactions);
        this.independent.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Override
    public void signal(UUID workspaceId, Collection<UUID> recipientAccountIds) {
        List<String> payloads = payloads(recipientAccountIds);
        if (payloads.isEmpty()) {
            return;
        }
        try {
            tenant.runIn(
                    workspaceId,
                    () -> independent.executeWithoutResult(status -> {
                        for (String payload : payloads) {
                            jdbc.sql("SELECT pg_notify(:channel, :payload)")
                                    .param("channel", CHANNEL)
                                    .param("payload", payload)
                                    .query(row -> {});
                        }
                    }));
        } catch (RuntimeException failure) {
            // the stream's periodic recount corrects a lost signal (D4); log no id and no message
            LOG.warn(
                    "Notification change signal failed ({}), recipient count {}",
                    failure.getClass().getSimpleName(),
                    recipientAccountIds.size());
        }
    }

    /** Comma-separated recipient ids, in batches that stay below the NOTIFY payload limit. */
    static List<String> payloads(Collection<UUID> recipientAccountIds) {
        List<UUID> ids = recipientAccountIds.stream().distinct().toList();
        List<String> payloads = new ArrayList<>();
        for (int from = 0; from < ids.size(); from += IDS_PER_PAYLOAD) {
            payloads.add(ids.subList(from, Math.min(ids.size(), from + IDS_PER_PAYLOAD)).stream()
                    .map(UUID::toString)
                    .reduce((a, b) -> a + "," + b)
                    .orElseThrow());
        }
        return payloads;
    }
}
