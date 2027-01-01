package vn.tsolve.tracker.service.impl;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.hibernate.exception.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import vn.tsolve.common.security.JiraAppPrincipal;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.platform.dto.WorkspaceSummary;
import vn.tsolve.platform.service.WorkspaceCatalog;
import vn.tsolve.project.service.ProjectService;
import vn.tsolve.tracker.client.AdfTextExtractor;
import vn.tsolve.tracker.dto.IssueCreatedPayload;
import vn.tsolve.tracker.dto.IssueTypeRef;
import vn.tsolve.tracker.dto.SuggestionJobRequest;
import vn.tsolve.tracker.entity.SuggestionResult;
import vn.tsolve.tracker.repository.SuggestionResultRepository;
import vn.tsolve.tracker.service.IssueCreatedService;
import vn.tsolve.tracker.service.IssueTypeSettings;
import vn.tsolve.tracker.service.SuggestionJobQueue;

@Service
public class IssueCreatedServiceImpl implements IssueCreatedService {

    static final String UNIQUE_ISSUE = "uq_suggestion_issue";
    /** Set by the Jira App's Ask T-Solve page on the issue it opens (jira-app prefill.js). */
    static final String ASKED_LABEL = "tsolve-asked";
    /** Set by the web app Chatbot on the issue it creates. */
    static final String CHATBOT_LABEL = "tsolve-chatbot";

    private static final Logger log = LoggerFactory.getLogger(IssueCreatedServiceImpl.class);

    private final ObjectProvider<WorkspaceCatalog> catalog;
    private final TenantContext tenants;
    private final ProjectService projectService;
    private final ObjectProvider<IssueTypeSettings> issueTypeSettings;
    private final SuggestionResultRepository suggestionResultRepository;
    private final SuggestionJobQueue suggestionJobQueue;

    public IssueCreatedServiceImpl(
            ObjectProvider<WorkspaceCatalog> catalog,
            TenantContext tenants,
            ProjectService projectService,
            ObjectProvider<IssueTypeSettings> issueTypeSettings,
            SuggestionResultRepository suggestionResultRepository,
            SuggestionJobQueue suggestionJobQueue) {
        this.catalog = catalog;
        this.tenants = tenants;
        this.projectService = projectService;
        this.issueTypeSettings = issueTypeSettings;
        this.suggestionResultRepository = suggestionResultRepository;
        this.suggestionJobQueue = suggestionJobQueue;
    }

    // Not @Transactional: the insert runs in the repository's own transaction, so a duplicate rolls back only
    // that insert and can still be answered 202 (edge cases 11, 12), and the row is committed before the job is
    // queued (AC-011.1).
    @Override
    public void receive(JiraAppPrincipal caller, IssueCreatedPayload payload) {
        Optional<UUID> workspace = workspaceOf(caller);
        if (workspace.isEmpty()) {
            log.info("Issue created from a site with no Workspace: {}", payload.issueKey());
            return;
        }
        tenants.runIn(workspace.get(), () -> record(payload));
    }

    // Only the verified FIT's cloudId chooses the Workspace, never the body. Looked up in the platform catalog:
    // jiraapp's JiraWorkspaceLookup would make a tracker <-> jiraapp cycle.
    private Optional<UUID> workspaceOf(JiraAppPrincipal caller) {
        WorkspaceCatalog activeCatalog = catalog.getIfAvailable();
        if (activeCatalog == null || caller == null || caller.cloudId() == null) {
            return Optional.empty();
        }
        return activeCatalog.findByCloudId(caller.cloudId()).map(WorkspaceSummary::id);
    }

    private void record(IssueCreatedPayload payload) {
        Optional<UUID> projectId = projectService.findActivePublicIdByJiraProjectKey(payload.projectKey());
        if (projectId.isEmpty()) {
            log.info("Issue created outside T-Solve Projects: {} {}", payload.issueKey(), payload.projectKey());
            return;
        }
        if (!supports(projectId.get(), payload)) {
            log.info(
                    "Issue created of an unsupported type: {} {}",
                    payload.issueKey(),
                    payload.issueType().map(IssueTypeRef::id).orElse(""));
            return;
        }
        // The issue text is kept in the row; the job carries only the row's id (AC-011.1).
        SuggestionResult result = new SuggestionResult(
                projectId.get(),
                payload.issueKey(),
                payload.summary(),
                AdfTextExtractor.toText(payload.description()),
                Instant.now(),
                // Its reporter already asked T-Solve on the Ask T-Solve page: suggested like any other issue, so
                // duplicate detection still runs, but never answered with a comment (AC-011.8, AC-016.2).
                payload.hasLabel(ASKED_LABEL));
        SuggestionResult saved;
        try {
            saved = suggestionResultRepository.saveAndFlush(result);
            log.info("Issue created recorded: {}", payload.issueKey());
        } catch (DataIntegrityViolationException e) {
            if (!isDuplicate(e)) {
                throw e;
            }
            log.info("Issue created already recorded: {}", payload.issueKey());
            return;
        }
        // An issue created by the web app Chatbot (tsolve-chatbot) or from Ask T-Solve is suggested too (AC-011.8).
        suggestionJobQueue.enqueue(new SuggestionJobRequest(saved.getId(), payload.issueKey()));
    }

    // TR13: an issue created from T-Solve is always handled, and so is one whose event carries no type (AC-003.11). A
    // failing port is thrown, so Forge sends the event again.
    private boolean supports(UUID projectId, IssueCreatedPayload payload) {
        if (payload.hasLabel(ASKED_LABEL) || payload.hasLabel(CHATBOT_LABEL)) {
            return true;
        }
        IssueTypeSettings settings = issueTypeSettings.getIfAvailable();
        return settings == null
                || payload.issueType()
                        .map(type -> settings.supports(projectId, type))
                        .orElse(true);
    }

    private static boolean isDuplicate(DataIntegrityViolationException e) {
        return e.getCause() instanceof ConstraintViolationException violation
                && UNIQUE_ISSUE.equalsIgnoreCase(violation.getConstraintName());
    }
}
