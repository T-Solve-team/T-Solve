package vn.tsolve.identity.service.impl;

import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import vn.tsolve.identity.exception.JiraDirectoryUnavailableException;
import vn.tsolve.identity.repository.JiraSyncRunRepository;
import vn.tsolve.identity.service.JiraUserReconciler;
import vn.tsolve.identity.service.JiraUserSnapshotReader;
import vn.tsolve.identity.signin.IdentityClock;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.worker.service.TenantJobHandler;

@Component
public class JiraSyncJobHandler implements TenantJobHandler {
    static final String TYPE = "identity-jira-user-sync";
    private static final Logger log = LoggerFactory.getLogger(JiraSyncJobHandler.class);

    private final TenantScope scope;
    private final JiraSyncRunRepository runs;
    private final JiraUserSnapshotReader snapshots;
    private final JiraUserReconciler reconciler;
    private final IdentityClock clock;
    private final TransactionTemplate transactions;

    public JiraSyncJobHandler(
            TenantScope scope,
            JiraSyncRunRepository runs,
            JiraUserSnapshotReader snapshots,
            JiraUserReconciler reconciler,
            IdentityClock clock,
            PlatformTransactionManager manager) {
        this.scope = scope;
        this.runs = runs;
        this.snapshots = snapshots;
        this.reconciler = reconciler;
        this.clock = clock;
        this.transactions = new TransactionTemplate(manager);
    }

    @Override
    public String handlerType() {
        return TYPE;
    }

    @Override
    public void execute(UUID runId) {
        scope.currentWorkspaceId();
        runs.withExecutionLock(runId, () -> run(runId));
    }

    private void run(UUID runId) {
        UUID attemptId = UUID.randomUUID();
        if (!Boolean.TRUE.equals(transactions.execute(ignored -> runs.claim(runId, attemptId, clock.now())))) {
            return;
        }
        try {
            var snapshot = snapshots.readSnapshot();
            transactions.executeWithoutResult(ignored -> {
                if (runs.lockAttempt(runId, attemptId)) {
                    var result = reconciler.reconcile(runId, snapshot);
                    runs.succeed(runId, clock.now(), result);
                }
            });
        } catch (JiraDirectoryUnavailableException failure) {
            fail(runId, attemptId, failure.jiraStatusCode());
        } catch (RuntimeException failure) {
            log.warn("Jira sync failed ({})", failure.getClass().getSimpleName());
            fail(runId, attemptId, null);
        }
    }

    private void fail(UUID runId, UUID attemptId, Integer jiraStatusCode) {
        transactions.executeWithoutResult(ignored -> runs.fail(runId, attemptId, clock.now(), jiraStatusCode));
    }
}
