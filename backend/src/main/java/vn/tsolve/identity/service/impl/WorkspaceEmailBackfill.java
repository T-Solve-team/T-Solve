package vn.tsolve.identity.service.impl;

import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import vn.tsolve.identity.account.AccountRepository;
import vn.tsolve.identity.service.WorkspaceEmailRegistry;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.platform.service.WorkspaceCatalog;

/**
 * Claims the email of every existing Account at each start of the web process, before it takes requests (AC-005.18 to
 * AC-005.20). It also repairs Accounts written without a claim: {@code seed-first-admin.sh}, or an old worker during a
 * deploy.
 */
// shortcut: two small Registry queries per Account, no batching; batch the claims if starts become slow.
@Component
@ConditionalOnExpression("!'${tsolve.registry.url:}'.isBlank()")
@Profile("!dev & !worker & !ops & !seed & !console")
public class WorkspaceEmailBackfill implements SmartInitializingSingleton {

    private static final Logger log = LoggerFactory.getLogger(WorkspaceEmailBackfill.class);

    private final WorkspaceCatalog catalog;
    private final TenantScope scope;
    private final AccountRepository accounts;
    private final WorkspaceEmailRegistry registry;

    public WorkspaceEmailBackfill(
            WorkspaceCatalog catalog, TenantScope scope, AccountRepository accounts, WorkspaceEmailRegistry registry) {
        this.catalog = catalog;
        this.scope = scope;
        this.accounts = accounts;
        this.registry = registry;
    }

    @Override
    public void afterSingletonsInstantiated() {
        // A Registry that cannot list the Workspaces stops the start; one bad Workspace does not.
        for (UUID workspace : catalog.findAllIdsOldestFirst()) {
            try {
                scope.runIn(workspace, () -> {
                    claimAll(workspace);
                    return null;
                });
            } catch (RuntimeException failure) {
                // The class only: a database message can hold an email.
                log.error(
                        "Emails of workspace {} not all claimed; the next start tries again: {}",
                        workspace,
                        failure.getClass().getName());
            }
        }
    }

    private void claimAll(UUID workspace) {
        for (AccountRepository.AccountEmail account : accounts.findAllEmails()) {
            if (account.getEmail().isBlank()) {
                // Must not stop the claims of the Accounts after it.
                log.error("Account {} in workspace {} has a blank email", account.getId(), workspace);
            } else if (!registry.claim(workspace, account.getEmail())) {
                log.warn(
                        "The email of account {} in workspace {} belongs to another workspace",
                        account.getId(),
                        workspace);
            }
        }
    }
}
