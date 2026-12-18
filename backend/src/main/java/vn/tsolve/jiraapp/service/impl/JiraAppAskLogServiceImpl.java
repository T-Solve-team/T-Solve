package vn.tsolve.jiraapp.service.impl;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import vn.tsolve.chatbot.answer.dto.AskLogEntry;
import vn.tsolve.chatbot.answer.service.AskConversationLinks;
import vn.tsolve.common.exception.NotFoundException;
import vn.tsolve.common.security.JiraAppPrincipal;
import vn.tsolve.identity.signin.port.TenantScope;
import vn.tsolve.jiraapp.client.JiraIssueRefClient;
import vn.tsolve.jiraapp.exception.JiraIssueAccessDeniedException;
import vn.tsolve.jiraapp.exception.JiraSiteNotConnectedException;
import vn.tsolve.jiraapp.service.JiraAppAskLogService;
import vn.tsolve.jiraapp.service.JiraIssueAccess;
import vn.tsolve.jiraapp.service.JiraWorkspaceLookup;
import vn.tsolve.project.service.ProjectService;
import vn.tsolve.tracker.dto.JiraAccount;
import vn.tsolve.tracker.service.JiraServiceAccount;

@Service
public class JiraAppAskLogServiceImpl implements JiraAppAskLogService {

    private final JiraWorkspaceLookup workspaces;
    private final TenantScope tenantScope;
    private final ProjectService projects;
    private final AskConversationLinks links;
    private final JiraServiceAccount serviceAccount;
    private final JiraIssueRefClient issues;
    private final JiraIssueAccess access;

    public JiraAppAskLogServiceImpl(
            JiraWorkspaceLookup workspaces,
            TenantScope tenantScope,
            ProjectService projects,
            AskConversationLinks links,
            JiraServiceAccount serviceAccount,
            JiraIssueRefClient issues,
            JiraIssueAccess access) {
        this.workspaces = workspaces;
        this.tenantScope = tenantScope;
        this.projects = projects;
        this.links = links;
        this.serviceAccount = serviceAccount;
        this.issues = issues;
        this.access = access;
    }

    // The issue key comes from Jira, never from the client; an id that fails a check is skipped (AC-010.21).
    @Override
    public void linkIssues(JiraAppPrincipal caller, UUID conversationId, List<String> issueIds) {
        UUID workspace = workspaces.workspaceOf(caller.cloudId()).orElseThrow(JiraSiteNotConnectedException::new);
        String projectKey = caller.projectKey();
        UUID project = Optional.ofNullable(projectKey)
                .flatMap(key -> tenantScope.runIn(workspace, () -> projects.findActivePublicIdByJiraProjectKey(key)))
                .orElseThrow(JiraIssueAccessDeniedException::new);
        tenantScope.runIn(workspace, () -> {
            Optional<JiraAccount> account = serviceAccount.current();
            if (account.isEmpty() || !links.hasAnswers(conversationId, project)) {
                return null;
            }
            for (String issueId : issueIds) {
                issues.find(account.get(), issueId)
                        .filter(issue -> projectKey.equals(issue.projectKey())
                                && Objects.equals(caller.accountId(), issue.reporterAccountId()))
                        .ifPresent(issue -> links.link(conversationId, issue.key()));
            }
            return null;
        });
    }

    @Override
    public List<AskLogEntry> logOf(JiraAppPrincipal caller, String issueKey) {
        return access.inIssue(caller, issueKey, context -> {
            context.requireMember();
            List<AskLogEntry> log = links.logOf(issueKey);
            if (log.isEmpty()) {
                throw new NotFoundException("MSG04", Map.of());
            }
            return log;
        });
    }
}
