package vn.tsolve.project.service.impl;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import vn.tsolve.analytics.service.port.AssistSettingsHistory;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.project.repository.ProjectAssistHistoryRepository;

/** Serves the dashboard's {@link AssistSettingsHistory} from stored data (AC-022.8). */
@Service
public class ProjectAssistSettingsHistory implements AssistSettingsHistory {
    private final TenantScope tenantScope;
    private final ProjectAssistHistoryRepository history;

    public ProjectAssistSettingsHistory(TenantScope tenantScope, ProjectAssistHistoryRepository history) {
        this.tenantScope = tenantScope;
        this.history = history;
    }

    @Override
    public Optional<Instant> firstEnabledAt(UUID projectId) {
        tenantScope.currentWorkspaceId();
        return projectId == null ? Optional.empty() : history.findFirstEnabledAt(projectId);
    }

    @Override
    public List<ThresholdChange> thresholdChanges(UUID projectId, Instant from, Instant to) {
        tenantScope.currentWorkspaceId();
        return projectId == null ? List.of() : history.findThresholdChanges(projectId, from, to);
    }
}
