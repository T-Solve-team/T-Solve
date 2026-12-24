package vn.tsolve.identity.service.impl;

import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import vn.tsolve.common.exception.BusinessRuleException;
import vn.tsolve.identity.service.WorkspaceEmailRegistry;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.platform.service.WorkspaceCatalog;

/** Claims emails in the Registry; active exactly where tenant routing is, the worker included. */
@Service
@ConditionalOnExpression("!'${tsolve.registry.url:}'.isBlank()")
@Profile("!dev")
public class PlatformWorkspaceEmailRegistry implements WorkspaceEmailRegistry {

    private final TenantScope scope;
    private final WorkspaceCatalog catalog;

    public PlatformWorkspaceEmailRegistry(TenantScope scope, WorkspaceCatalog catalog) {
        this.scope = scope;
        this.catalog = catalog;
    }

    @Override
    public boolean claim(UUID workspaceId, String email) {
        if (email == null || email.isBlank()) {
            throw new IllegalArgumentException("An email to claim must not be blank");
        }
        // The catalog claims for the bound Workspace, whatever id the caller names.
        if (!scope.currentWorkspaceId().equals(workspaceId)) {
            throw new IllegalArgumentException("Emails are claimed for the bound Workspace only");
        }
        try {
            catalog.claimEmail(email.trim());
            return true;
        } catch (BusinessRuleException refused) {
            if ("MSG155".equals(refused.getCode())) {
                return false;
            }
            throw refused;
        }
    }
}
