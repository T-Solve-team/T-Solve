package vn.tsolve.tracker.service.impl;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import vn.tsolve.common.workspace.WorkingHours;
import vn.tsolve.common.workspace.WorkspaceSuspension;
import vn.tsolve.identity.service.ProjectRoles;
import vn.tsolve.tracker.dto.AutoClose;
import vn.tsolve.tracker.service.AutoCloseSettings;
import vn.tsolve.tracker.service.AutomaticCommentPoster;
import vn.tsolve.tracker.service.ProjectResolvers;
import vn.tsolve.tracker.service.ResolverJiraAccounts;

/**
 * Consumer-side lookup for optional Issue Assist ports. Holds one {@link ObjectProvider} per port and falls back to
 * inline defaults when the owner's bean is not registered yet, avoiding stand-in implementations and scan-order
 * conditions.
 */
@Component
class IssueAssistPorts {

    static final AutoClose DEFAULT_AUTO_CLOSE = new AutoClose(false, 8, 16);

    private static final Logger log = LoggerFactory.getLogger(IssueAssistPorts.class);

    private final ObjectProvider<AutoCloseSettings> autoCloseSettings;
    private final ObjectProvider<ProjectResolvers> projectResolvers;
    private final ObjectProvider<ResolverJiraAccounts> resolverJiraAccounts;
    private final ObjectProvider<AutomaticCommentPoster> automaticCommentPoster;
    private final ObjectProvider<WorkingHours> workingHours;
    private final ObjectProvider<WorkspaceSuspension> workspaceSuspension;
    private final ProjectRoles projectRoles;

    IssueAssistPorts(
            ObjectProvider<AutoCloseSettings> autoCloseSettings,
            ObjectProvider<ProjectResolvers> projectResolvers,
            ObjectProvider<ResolverJiraAccounts> resolverJiraAccounts,
            ObjectProvider<AutomaticCommentPoster> automaticCommentPoster,
            ObjectProvider<WorkingHours> workingHours,
            ObjectProvider<WorkspaceSuspension> workspaceSuspension,
            ProjectRoles projectRoles) {
        this.autoCloseSettings = autoCloseSettings;
        this.projectResolvers = projectResolvers;
        this.resolverJiraAccounts = resolverJiraAccounts;
        this.automaticCommentPoster = automaticCommentPoster;
        this.workingHours = workingHours;
        this.workspaceSuspension = workspaceSuspension;
        this.projectRoles = projectRoles;
    }

    AutoClose autoClose(UUID projectId) {
        AutoCloseSettings settings = autoCloseSettings.getIfAvailable();
        return settings != null ? settings.of(projectId) : DEFAULT_AUTO_CLOSE;
    }

    Set<UUID> resolvers(UUID projectId) {
        ProjectResolvers resolvers = projectResolvers.getIfAvailable();
        return resolvers != null ? resolvers.resolvers(projectId) : projectRoles.resolvers(projectId);
    }

    Set<UUID> projectManagers(UUID projectId) {
        ProjectResolvers resolvers = projectResolvers.getIfAvailable();
        return resolvers != null ? resolvers.projectManagers(projectId) : projectRoles.projectManagers(projectId);
    }

    Optional<UUID> defaultResolver(UUID projectId) {
        ProjectResolvers resolvers = projectResolvers.getIfAvailable();
        return resolvers != null ? resolvers.defaultResolver(projectId) : Optional.empty();
    }

    Optional<String> jiraAccountId(UUID accountId) {
        ResolverJiraAccounts accounts = resolverJiraAccounts.getIfAvailable();
        return accounts != null ? accounts.jiraAccountId(accountId) : Optional.empty();
    }

    void postAutomaticComment(UUID suggestionId, String issueKey) {
        AutomaticCommentPoster poster = automaticCommentPoster.getIfAvailable();
        if (poster != null) {
            poster.post(suggestionId);
            return;
        }
        log.info("Automatic comment not available yet for {}", issueKey != null ? issueKey : suggestionId);
    }

    Optional<WorkingHours> workingHours() {
        return Optional.ofNullable(workingHours.getIfAvailable());
    }

    boolean isWorkspaceSuspended() {
        WorkspaceSuspension suspension = workspaceSuspension.getIfAvailable();
        return suspension != null && suspension.isSuspended();
    }
}
