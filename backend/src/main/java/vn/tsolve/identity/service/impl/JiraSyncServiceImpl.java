package vn.tsolve.identity.service.impl;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import vn.tsolve.identity.config.JiraSyncProperties;
import vn.tsolve.identity.dto.JiraSyncRunResponse;
import vn.tsolve.identity.repository.JiraSyncRunRepository;
import vn.tsolve.identity.service.JiraSync;
import vn.tsolve.identity.service.JiraSyncService;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.worker.service.TenantJobService;
import vn.tsolve.worker.service.WebJobQueue;

@Service
@EnableConfigurationProperties(JiraSyncProperties.class)
public class JiraSyncServiceImpl implements JiraSyncService, JiraSync {
    private static final Logger log = LoggerFactory.getLogger(JiraSyncServiceImpl.class);
    private static final JiraSyncRunResponse EMPTY =
            new JiraSyncRunResponse(null, null, null, 0, 0, 0, 0, List.of(), List.of());

    private final TenantScope scope;
    private final JiraSyncRunRepository runs;
    private final Optional<TenantJobService> workerQueue;
    private final Optional<WebJobQueue> webQueue;
    private final TransactionTemplate transactions;

    public JiraSyncServiceImpl(
            TenantScope scope,
            JiraSyncRunRepository runs,
            Optional<TenantJobService> workerQueue,
            Optional<WebJobQueue> webQueue,
            PlatformTransactionManager manager) {
        this.scope = scope;
        this.runs = runs;
        this.workerQueue = workerQueue;
        this.webQueue = webQueue;
        this.transactions = new TransactionTemplate(manager);
    }

    @Override
    public UUID requestRun() {
        return reserveAndOffer(false);
    }

    @Override
    public void queueRun() {
        requestRun();
    }

    @Override
    public void queueRecurringRun() {
        reserveAndOffer(true);
    }

    private UUID reserveAndOffer(boolean recoverRunning) {
        scope.currentWorkspaceId();
        // Commit the reservation before touching JobRunr's separate database.
        UUID runId = Objects.requireNonNull(transactions.execute(ignored -> runs.reserve()));
        if (workerQueue.isEmpty() && webQueue.isEmpty()) {
            return runId;
        }
        try {
            transactions.executeWithoutResult(
                    ignored -> runs.lockForDelivery(recoverRunning).ifPresent(delivery -> {
                        if (!delivery.running() || runs.withExecutionLock(delivery.runId(), () -> {})) {
                            enqueue(delivery.runId());
                            runs.markEnqueued(delivery.runId());
                        }
                    }));
        } catch (RuntimeException failure) {
            log.warn(
                    "Jira sync reservation will be offered again ({})",
                    failure.getClass().getSimpleName());
        }
        return runId;
    }

    private void enqueue(UUID runId) {
        if (workerQueue.isPresent()) {
            workerQueue.get().enqueue(JiraSyncJobHandler.TYPE, runId);
        } else {
            webQueue.orElseThrow().enqueue(JiraSyncJobHandler.TYPE, runId);
        }
    }

    @Override
    public JiraSyncRunResponse getLatestRun() {
        scope.currentWorkspaceId();
        return runs.findLatestStarted().orElse(EMPTY);
    }
}
