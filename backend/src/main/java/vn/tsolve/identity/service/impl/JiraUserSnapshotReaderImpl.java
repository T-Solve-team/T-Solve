package vn.tsolve.identity.service.impl;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import vn.tsolve.identity.dto.JiraUserSnapshot;
import vn.tsolve.identity.dto.JiraUserSnapshot.SkipReason;
import vn.tsolve.identity.dto.JiraUserSnapshot.SkippedUser;
import vn.tsolve.identity.dto.JiraUserSnapshot.User;
import vn.tsolve.identity.service.ActiveJiraProjects;
import vn.tsolve.identity.service.CompanyDomainFallback;
import vn.tsolve.identity.service.JiraDirectoryReader;
import vn.tsolve.identity.service.JiraDirectoryReader.DirectoryUser;
import vn.tsolve.identity.service.JiraMappingService;
import vn.tsolve.identity.service.JiraUserSnapshotReader;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.identity.signin.port.WorkspaceLookup;
import vn.tsolve.identity.signin.port.WorkspaceRef;

@Service
public class JiraUserSnapshotReaderImpl implements JiraUserSnapshotReader {
    private final TenantScope scope;
    private final WorkspaceLookup workspaces;
    private final Optional<CompanyDomainFallback> fallback;
    private final JiraMappingService mappings;
    private final ActiveJiraProjects projects;
    private final JiraDirectoryReader directory;

    public JiraUserSnapshotReaderImpl(
            TenantScope scope,
            WorkspaceLookup workspaces,
            Optional<CompanyDomainFallback> fallback,
            JiraMappingService mappings,
            ActiveJiraProjects projects,
            JiraDirectoryReader directory) {
        this.scope = scope;
        this.workspaces = workspaces;
        this.fallback = fallback;
        this.mappings = mappings;
        this.projects = projects;
        this.directory = directory;
    }

    @Override
    public JiraUserSnapshot readSnapshot() {
        UUID workspace = scope.currentWorkspaceId();
        var read = directory.openSnapshotRead();
        String domain = companyDomain(workspace);
        var mapping = mappings.getEffectiveMapping();
        var activeProjects = List.copyOf(projects.listActiveProjects());
        var snapshot = read.read(mapping, activeProjects);
        List<User> users = new ArrayList<>();
        List<SkippedUser> skipped = new ArrayList<>();
        for (DirectoryUser user : snapshot.users()) {
            SkipReason reason = skipReason(user, domain);
            if (reason == null) {
                users.add(new User(user.accountId(), user.displayName(), user.email()));
            } else {
                skipped.add(new SkippedUser(user.displayName(), reason));
            }
        }
        return new JiraUserSnapshot(
                mapping, activeProjects, users, skipped, snapshot.groupMembers(), snapshot.projectRoleMembers());
    }

    private String companyDomain(UUID workspace) {
        return workspaces
                .findById(workspace)
                .map(WorkspaceRef::googleDomain)
                .filter(domain -> !domain.isBlank())
                .or(() -> fallback.map(CompanyDomainFallback::companyDomain).filter(domain -> !domain.isBlank()))
                .orElseThrow(() -> new IllegalStateException("Workspace company domain is unavailable"));
    }

    private static SkipReason skipReason(DirectoryUser user, String domain) {
        if (!"atlassian".equals(user.accountType())) {
            return SkipReason.NOT_A_PERSON;
        }
        if (!user.active()) {
            return SkipReason.INACTIVE;
        }
        String email = user.email();
        if (email.isBlank()) {
            return SkipReason.EMAIL_HIDDEN;
        }
        int separator = email.indexOf('@');
        if (separator <= 0 || !email.substring(separator + 1).equalsIgnoreCase(domain)) {
            return SkipReason.OUTSIDE_DOMAIN;
        }
        return null;
    }
}
