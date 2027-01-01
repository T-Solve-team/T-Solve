package vn.tsolve.project.service.impl;

import java.util.UUID;
import org.springframework.stereotype.Service;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.project.repository.ProjectIssueTypeRepository;
import vn.tsolve.tracker.dto.IssueTypeRef;
import vn.tsolve.tracker.service.IssueTypeSettings;

/** Read-only port for the tracker: the issue types Issue Assist handles in a Project (AC-022.5, AC-022.10, P19). */
@Service
public class ProjectIssueTypeSettings implements IssueTypeSettings {
    private final TenantScope tenantScope;
    private final ProjectIssueTypeRepository issueTypes;

    public ProjectIssueTypeSettings(TenantScope tenantScope, ProjectIssueTypeRepository issueTypes) {
        this.tenantScope = tenantScope;
        this.issueTypes = issueTypes;
    }

    @Override
    public boolean supports(UUID projectId, IssueTypeRef type) {
        tenantScope.currentWorkspaceId();
        if (projectId == null) {
            return type.standard();
        }
        return issueTypes.find(projectId).map(ids -> ids.contains(type.id())).orElseGet(type::standard);
    }
}
