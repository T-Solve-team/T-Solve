package vn.tsolve.platform.service.impl;

import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.stereotype.Service;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.platform.service.InvitationJobQueue;
import vn.tsolve.worker.service.WebJobQueue;

/**
 * Queues the first-Admin invitation job in the Jobs database from the {@code ops} web process, which runs no JobRunr
 * (AC-013.17); the worker runs it in the new Workspace. The job holds only the Workspace id, the type and the Account
 * id, never an email. Errors reach the caller, which logs them (AC-013.18).
 */
@Service
@ConditionalOnExpression(
        "'${tsolve.worker.web-jobs-enabled:false}' == 'true' and '${tsolve.worker.enabled:false}' != 'true'")
public class JobRunrInvitationJobQueue implements InvitationJobQueue {

    private final WebJobQueue webJobQueue;
    private final TenantContext tenantContext;

    public JobRunrInvitationJobQueue(WebJobQueue webJobQueue, TenantContext tenantContext) {
        this.webJobQueue = webJobQueue;
        this.tenantContext = tenantContext;
    }

    @Override
    public void queueFirstAdminInvitation(UUID workspaceId, UUID accountId) {
        tenantContext.runIn(workspaceId, () -> webJobQueue.enqueue(FirstAdminInvitationJobHandler.TYPE, accountId));
    }
}
