package vn.tsolve.workspace.service.impl;

import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import vn.tsolve.common.security.JiraAppPrincipal;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.jiraapp.service.JiraWorkspaceLookup;
import vn.tsolve.workspace.dto.JiraAppRemoved;
import vn.tsolve.workspace.dto.JiraAppToken;
import vn.tsolve.workspace.entity.WorkspaceInfo;
import vn.tsolve.workspace.exception.JiraAppSiteNotRegisteredException;
import vn.tsolve.workspace.repository.JiraAppTokenStore;
import vn.tsolve.workspace.repository.WorkspaceInfoRepository;
import vn.tsolve.workspace.service.JiraAppRemovalService;

@Service
public class JiraAppRemovalServiceImpl implements JiraAppRemovalService {

    private static final Logger log = LoggerFactory.getLogger(JiraAppRemovalServiceImpl.class);

    private final JiraWorkspaceLookup workspaces;
    private final TenantScope scope;
    private final JiraAppTokenStore store;
    private final WorkspaceInfoRepository repository;
    private final ApplicationEventPublisher events;

    public JiraAppRemovalServiceImpl(
            JiraWorkspaceLookup workspaces,
            TenantScope scope,
            JiraAppTokenStore store,
            WorkspaceInfoRepository repository,
            ApplicationEventPublisher events) {
        this.workspaces = workspaces;
        this.scope = scope;
        this.store = store;
        this.repository = repository;
        this.events = events;
    }

    @Override
    public void uninstalling(JiraAppPrincipal caller) {
        UUID workspaceId = workspaces.workspaceOf(caller.cloudId()).orElseThrow(JiraAppSiteNotRegisteredException::new);
        scope.runIn(workspaceId, () -> {
            remove(workspaceId, caller.installationId());
            return null;
        });
    }

    private void remove(UUID workspaceId, String installationId) {
        // AC-023.7: the app was installed again before this call arrived; its new token stays.
        boolean installedAgain = installationId != null
                && store.current(workspaceId)
                        .map(JiraAppToken::installationId)
                        .filter(held -> !held.equals(installationId))
                        .isPresent();
        if (installedAgain) {
            log.info("Jira App removal of an earlier installation ignored for Workspace {}", workspaceId);
            return;
        }
        store.drop(workspaceId);
        log.info("Jira App removed from the site of Workspace {}", workspaceId);
        try {
            events.publishEvent(new JiraAppRemoved(workspaceId, siteOf(workspaceId), installationId));
        } catch (RuntimeException failure) {
            // AC-023.9: the removal goes on whatever we answer, and the token is already gone.
            log.error(
                    "Admins of Workspace {} could not be told that the Jira App was removed: {}",
                    workspaceId,
                    failure.getClass().getSimpleName());
        }
    }

    private String siteOf(UUID workspaceId) {
        return repository
                .findById(workspaceId)
                .map(WorkspaceInfo::getJiraSiteAddress)
                .map(site -> site.replaceFirst("^https://", ""))
                .orElse("Jira Cloud");
    }
}
