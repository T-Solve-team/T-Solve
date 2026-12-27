package vn.tsolve.wiki.service.impl;

import java.time.Instant;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import vn.tsolve.common.audit.AuditAction;
import vn.tsolve.common.audit.AuditService;
import vn.tsolve.common.exception.BusinessRuleException;
import vn.tsolve.common.exception.InvalidFieldsException;
import vn.tsolve.common.exception.NotFoundException;
import vn.tsolve.common.exception.ProblemDetails;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.tracker.service.JiraServiceAccount;
import vn.tsolve.wiki.config.WikiConfluenceSyncProperties;
import vn.tsolve.wiki.dto.ChooseWikiConfluencePagesRequest;
import vn.tsolve.wiki.dto.LinkWikiConfluenceRequest;
import vn.tsolve.wiki.dto.ReplaceWikiConfluenceCredentialRequest;
import vn.tsolve.wiki.dto.WikiConfluenceLink;
import vn.tsolve.wiki.dto.WikiConfluencePageMark;
import vn.tsolve.wiki.dto.WikiConfluencePages;
import vn.tsolve.wiki.entity.SpaceConfluenceLink;
import vn.tsolve.wiki.exception.ConfluenceException;
import vn.tsolve.wiki.repository.AccessRepository;
import vn.tsolve.wiki.repository.SpaceConfluenceLinkRepository;
import vn.tsolve.wiki.repository.WikiPermissionRepository;
import vn.tsolve.wiki.service.ConfluenceClient;
import vn.tsolve.wiki.service.WikiConfluenceService;
import vn.tsolve.worker.service.TenantJobService;
import vn.tsolve.worker.service.WebJobQueue;
import vn.tsolve.workspace.crypto.TokenCipher;

/**
 * Links, re-credentials and unlinks a Space (AC-009.2 to AC-009.4, AC-009.15 to AC-009.17, AC-009.22). Confluence is
 * called before any transaction opens; the checks are repeated under the Space's row lock before writing.
 */
@Service
@EnableConfigurationProperties(WikiConfluenceSyncProperties.class)
public class WikiConfluenceServiceImpl implements WikiConfluenceService {
    private static final Logger log = LoggerFactory.getLogger(WikiConfluenceServiceImpl.class);
    private static final int MAX_CONTENT_ID = 64;
    private final AccessRepository access;
    private final SpaceConfluenceLinkRepository links;
    private final WikiPermissionRepository views;
    private final ConfluenceClient confluence;
    private final JiraServiceAccount jiraAccount;
    private final TokenCipher cipher;
    private final ObjectProvider<TenantContext> tenantContext;
    private final AuditService audit;
    private final TransactionTemplate transaction;
    private final ObjectProvider<TenantJobService> jobs;
    private final ObjectProvider<WebJobQueue> webJobs;
    private final WikiConfluenceSyncProperties properties;

    public WikiConfluenceServiceImpl(
            AccessRepository access,
            SpaceConfluenceLinkRepository links,
            WikiPermissionRepository views,
            ConfluenceClient confluence,
            JiraServiceAccount jiraAccount,
            TokenCipher cipher,
            ObjectProvider<TenantContext> tenantContext,
            AuditService audit,
            PlatformTransactionManager transactions,
            ObjectProvider<TenantJobService> jobs,
            ObjectProvider<WebJobQueue> webJobs,
            WikiConfluenceSyncProperties properties) {
        this.access = access;
        this.links = links;
        this.views = views;
        this.confluence = confluence;
        this.jiraAccount = jiraAccount;
        this.cipher = cipher;
        this.tenantContext = tenantContext;
        this.audit = audit;
        this.transaction = new TransactionTemplate(transactions);
        this.jobs = jobs;
        this.webJobs = webJobs;
        this.properties = properties;
    }

    @Override
    public WikiConfluenceLink link(UUID userId, UUID spaceId, LinkWikiConfluenceRequest request) {
        long space = requireManager(userId, spaceId);
        String key = request.spaceKey().strip();
        requireLinkable(space, key);
        readSpace(space, key, request.email(), request.apiToken());
        try {
            transaction.executeWithoutResult(status -> {
                access.lockActiveSpace(spaceId).orElseThrow(WikiConfluenceServiceImpl::spaceNotFound);
                requireLinkable(space, key);
                links.saveAndFlush(new SpaceConfluenceLink(
                        space, key, request.email().strip(), encrypt(request.apiToken()), userId, Instant.now()));
                record(spaceId, "LINK", key);
            });
        } catch (DataIntegrityViolationException concurrentLink) {
            throw conflict();
        }
        return view(space);
    }

    @Override
    public WikiConfluencePages listPages(UUID userId, UUID spaceId) {
        long space = requireManager(userId, spaceId);
        var link = links.findBySpaceId(space).orElseThrow(WikiConfluenceServiceImpl::spaceNotFound);
        String token = cipher.decrypt(tenantContext.getObject().requireWorkspaceId(), link.getApiTokenEncrypted());
        var items = callConfluence(
                space,
                link.getSpaceKey(),
                () -> confluence.tree(account(link.getAccountEmail(), token), link.getSpaceKey()));
        return new WikiConfluencePages(
                !Boolean.FALSE.equals(link.getDefaultSelected()),
                link.getPageMarks().entrySet().stream()
                        .map(mark -> new WikiConfluencePageMark(mark.getKey(), mark.getValue()))
                        .toList(),
                items.stream()
                        .map(item -> new WikiConfluencePages.Item(
                                item.content().id(),
                                item.parentId(),
                                item.content().type(),
                                item.content().title()))
                        .toList());
    }

    @Override
    public void choosePages(UUID userId, UUID spaceId, ChooseWikiConfluencePagesRequest request) {
        long space = requireManager(userId, spaceId);
        Map<String, Boolean> marks = marks(request);
        transaction.executeWithoutResult(status -> {
            var link = links.lockBySpaceId(space).orElseThrow(WikiConfluenceServiceImpl::spaceNotFound);
            link.choosePages(request.defaultSelected(), marks, Instant.now());
            record(spaceId, "SELECTION", link.getSpaceKey());
        });
        try {
            queue(space, true);
        } catch (RuntimeException failure) {
            // The selection is stored; the next recurring run synchronises it (AC-009.5).
            log.warn(
                    "Could not queue the Confluence sync of a new selection space={} cause={}",
                    space,
                    failure.getClass().getSimpleName());
        }
    }

    private static Map<String, Boolean> marks(ChooseWikiConfluencePagesRequest request) {
        var marks = new HashMap<String, Boolean>();
        for (WikiConfluencePageMark mark : request.marks()) {
            if (mark == null || mark.contentId() == null || mark.contentId().isBlank() || mark.selected() == null)
                throw invalidMarks("MSG01", Map.of("field_name", "marks"));
            if (mark.contentId().length() > MAX_CONTENT_ID)
                throw invalidMarks("MSG02", Map.of("field_name", "marks", "max_length", MAX_CONTENT_ID));
            if (marks.put(mark.contentId(), mark.selected()) != null)
                throw invalidMarks("MSG02", Map.of("field_name", "marks", "max_length", 1));
        }
        if (!request.defaultSelected() && !marks.containsValue(true))
            throw invalidMarks("MSG01", Map.of("field_name", "marks"));
        return marks;
    }

    private static InvalidFieldsException invalidMarks(String code, Map<String, Object> params) {
        return new InvalidFieldsException(List.of(new ProblemDetails.FieldError("marks", code, params)));
    }

    @Override
    public WikiConfluenceLink replaceCredential(
            UUID userId, UUID spaceId, ReplaceWikiConfluenceCredentialRequest request) {
        long space = requireManager(userId, spaceId);
        String key = links.findBySpaceId(space)
                .orElseThrow(WikiConfluenceServiceImpl::spaceNotFound)
                .getSpaceKey();
        readSpace(space, key, request.email(), request.apiToken());
        transaction.executeWithoutResult(status -> {
            var link = links.lockBySpaceId(space).orElseThrow(WikiConfluenceServiceImpl::spaceNotFound);
            link.replaceCredential(request.email().strip(), encrypt(request.apiToken()), Instant.now());
            record(spaceId, "CREDENTIAL", link.getSpaceKey());
        });
        return view(space);
    }

    @Override
    public void unlink(UUID userId, UUID spaceId) {
        long space = requireManager(userId, spaceId);
        transaction.executeWithoutResult(status -> {
            // BUG-531: the link row before the Space row, the order of a sync's write phase (its inserts take the
            // Space row by foreign key), so an unlink waits for that phase instead of deadlocking with it.
            var link = links.lockBySpaceId(space).orElseThrow(WikiConfluenceServiceImpl::spaceNotFound);
            access.lockActiveSpace(spaceId).orElseThrow(WikiConfluenceServiceImpl::spaceNotFound);
            links.deleteDocumentsOfSpace(space);
            links.deleteFoldersOfSpace(space);
            links.delete(link);
            record(spaceId, "UNLINK", link.getSpaceKey());
        });
    }

    @Override
    public void requestSync(UUID userId, UUID spaceId) {
        long space = requireManager(userId, spaceId);
        var link = links.findBySpaceId(space).orElseThrow(WikiConfluenceServiceImpl::spaceNotFound);
        if (!link.hasPageSelection()) throw conflict();
        queue(space, true);
    }

    @Override
    public void queueRecurringSyncs() {
        var spaces = transaction.execute(status -> links.findSyncableSpaces());
        for (long space : spaces) {
            try {
                queue(space, false);
            } catch (RuntimeException failure) {
                log.warn(
                        "Could not queue a Confluence sync space={} cause={}",
                        space,
                        failure.getClass().getSimpleName());
            }
        }
    }

    /** Reserves the Space's one synchronisation and queues its job; a Space already queued or running is skipped. */
    private void queue(long space, boolean fromRequest) {
        Instant now = Instant.now();
        Instant stale = now.minus(properties.interval().multipliedBy(2));
        UUID linkId = transaction.execute(status -> links.reserve(space, now, stale) == 1
                ? links.findBySpaceId(space).map(SpaceConfluenceLink::getId).orElse(null)
                : null);
        if (linkId == null) return;
        try {
            TenantJobService worker = jobs.getIfAvailable();
            WebJobQueue web = webJobs.getIfAvailable();
            if (worker != null && fromRequest) worker.enqueueFromRequest(WikiConfluenceSyncJobHandler.TYPE, linkId);
            else if (worker != null) worker.enqueue(WikiConfluenceSyncJobHandler.TYPE, linkId);
            else if (web != null) web.enqueue(WikiConfluenceSyncJobHandler.TYPE, linkId);
            else throw new IllegalStateException("No worker configured");
        } catch (RuntimeException failure) {
            transaction.execute(status -> links.release(linkId));
            throw failure;
        }
    }

    private long requireManager(UUID userId, UUID spaceId) {
        long space = access.findActiveSpace(spaceId).orElseThrow(WikiConfluenceServiceImpl::spaceNotFound);
        if (!access.managesSpace(userId, space)) throw new AccessDeniedException("MSG08");
        return space;
    }

    private void requireLinkable(long space, String key) {
        if (links.findBySpaceId(space).isPresent() || links.existsBySpaceKey(key) || links.spaceHoldsContent(space)) {
            throw conflict();
        }
    }

    private void readSpace(long space, String key, String email, String apiToken) {
        callConfluence(space, key, () -> {
            confluence.readSpace(account(email, apiToken), key);
            return null;
        });
    }

    private static <T> T callConfluence(long space, String key, Supplier<T> call) {
        try {
            return call.get();
        } catch (ConfluenceException failure) {
            // AC-009.3: no email and no token; the key is typed by the user, so control characters are taken out.
            log.warn(
                    "Confluence refused the account space={} spaceKey={} status={} error={}",
                    space,
                    key.replaceAll("\\p{Cntrl}", "_"),
                    failure.getHttpStatus(),
                    failure.getErrorCode());
            throw failure;
        }
    }

    private ConfluenceClient.Account account(String email, String apiToken) {
        var site = jiraAccount.current().orElseThrow(() -> new ConfluenceException("NO_SITE", 0));
        return new ConfluenceClient.Account(site.siteUrl(), email.strip(), apiToken.strip());
    }

    private String encrypt(String apiToken) {
        return cipher.encrypt(tenantContext.getObject().requireWorkspaceId(), apiToken.strip());
    }

    private WikiConfluenceLink view(long space) {
        return views.findConfluenceLink(space).orElseThrow(WikiConfluenceServiceImpl::spaceNotFound);
    }

    private void record(UUID spaceId, String operation, String key) {
        var details = new LinkedHashMap<String, Object>();
        details.put("operation", operation);
        details.put("source", "CONFLUENCE");
        details.put("spaceKey", key);
        audit.record(AuditAction.KNOWLEDGE_SOURCE_CHANGE, "WIKI_SPACE", spaceId, details);
    }

    private static BusinessRuleException conflict() {
        return new BusinessRuleException("MSG06", Map.of());
    }

    private static NotFoundException spaceNotFound() {
        return new NotFoundException("MSG04", Map.of());
    }
}
