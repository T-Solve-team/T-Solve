package vn.tsolve.platform.service.impl;

import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.worker.service.TenantJobHandler;

/**
 * Runs the first-Admin invitation job for the worker (AC-013.17): the worker calls it inside the new Workspace with the
 * Admin's Account id. Task 8a only records the run; the email is sent by Task 8b. Repeated delivery is safe because it
 * only logs.
 */
@Component
public class FirstAdminInvitationJobHandler implements TenantJobHandler {

    public static final String TYPE = "platform.first-admin-invitation";

    private static final Logger log = LoggerFactory.getLogger(FirstAdminInvitationJobHandler.class);

    private final TenantContext tenantContext;

    public FirstAdminInvitationJobHandler(TenantContext tenantContext) {
        this.tenantContext = tenantContext;
    }

    @Override
    public String handlerType() {
        return TYPE;
    }

    @Override
    public void execute(UUID recordId) {
        log.info(
                "First-Admin invitation job ran for Workspace {} and Account {}",
                tenantContext.requireWorkspaceId(),
                recordId);
    }
}
