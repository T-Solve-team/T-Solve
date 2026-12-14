package vn.tsolve.project.service.impl;

import java.util.UUID;
import org.springframework.stereotype.Service;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.project.dto.ProjectSyncOutcomes;
import vn.tsolve.project.repository.ProjectSyncOutcomeRepository;
import vn.tsolve.project.service.ProjectSyncOutcomeReader;

@Service
public class ProjectSyncOutcomeReaderImpl implements ProjectSyncOutcomeReader {
    private final TenantContext tenantContext;
    private final ProjectSyncOutcomeRepository outcomes;

    public ProjectSyncOutcomeReaderImpl(TenantContext tenantContext, ProjectSyncOutcomeRepository outcomes) {
        this.tenantContext = tenantContext;
        this.outcomes = outcomes;
    }

    @Override
    public ProjectSyncOutcomes latestOutcomes(UUID workspaceId) {
        return tenantContext.runIn(workspaceId, outcomes::find);
    }
}
