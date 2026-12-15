package vn.tsolve.identity.service.impl;

import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import vn.tsolve.common.event.JiraSyncFinished;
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
    private final ApplicationEventPublisher events;

    public JiraSyncJobHandler(
            TenantScope scope,
            JiraSyncRunRepository runs,
            JiraUserSnapshotReader snapshots,
            JiraUserReconciler reconciler,
            IdentityClock clock,
            PlatformTransactionManager manager,
            ApplicationEventPublisher events) {
        this.scope = scope;
        this.runs = runs;
        this.snapshots = snapshots;
        this.reconciler = reconciler;
        this.clock = clock;
        this.transactions = new TransactionTemplate(manager);
        this.events = events;
    }

    @Override
    public String handlerType() {
        return TYPE;
    }

    @Override
    public void execute(UUID runId) {
        UUID workspaceId = scope.currentWorkspaceId();
        runs.withExecutionLock(runId, () -> run(workspaceId, runId));
    }

    private void run(UUID workspaceId, UUID runId) {
        UUID attemptId = UUID.randomUUID();
        if (!Boolean.TRUE.equals(transactions.execute(ignored -> runs.claim(runId, attemptId, clock.now())))) {
            return;
        }
        boolean succeeded = false;
        try {
            var snapshot = snapshots.readSnapshot();
            succeeded = Boolean.TRUE.equals(transactions.execute(ignored -> {
                if (runs.lockAttempt(runId, attemptId)) {
                    var result = reconciler.reconcile(runId, snapshot);
                    runs.succeed(runId, clock.now(), result);
                    return true;
                }
                return false;
            }));
        } catch (JiraDirectoryUnavailableException failure) {
            fail(runId, attemptId, failure.jiraStatusCode());
        } catch (RuntimeException failure) {
            log.warn("Jira sync failed ({})", failure.getClass().getSimpleName());
            fail(runId, attemptId, null);
        }
        if (succeeded) {
            publishFinished(workspaceId, runId);
        }
    }

    private void publishFinished(UUID workspaceId, UUID runId) {
        try {
            events.publishEvent(new JiraSyncFinished(workspaceId, runId));
        } catch (RuntimeException failure) {
            log.warn("Jira sync finished event failed ({})", failure.getClass().getSimpleName());
        }
    }

    private void fail(UUID runId, UUID attemptId, Integer jiraStatusCode) {
        transactions.executeWithoutResult(ignored -> runs.fail(runId, attemptId, clock.now(), jiraStatusCode));
    }
}
