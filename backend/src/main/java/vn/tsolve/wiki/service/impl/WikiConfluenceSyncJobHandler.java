package vn.tsolve.wiki.service.impl;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import vn.tsolve.common.audit.AuditAction;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.tracker.service.JiraServiceAccount;
import vn.tsolve.wiki.entity.SpaceConfluenceLink;
import vn.tsolve.wiki.entity.SpaceConfluenceLink.SyncResult;
import vn.tsolve.wiki.entity.WikiDocument;
import vn.tsolve.wiki.entity.WikiDocumentSource;
import vn.tsolve.wiki.exception.ConfluenceException;
import vn.tsolve.wiki.repository.SpaceConfluenceLinkRepository;
import vn.tsolve.wiki.repository.WikiChunkRepository;
import vn.tsolve.wiki.repository.WikiDocumentRepository;
import vn.tsolve.wiki.repository.WikiSystemAuditRepository;
import vn.tsolve.wiki.service.ConfluenceClient;
import vn.tsolve.wiki.service.ConfluenceClient.Content;
import vn.tsolve.wiki.service.ConfluenceClient.Page;
import vn.tsolve.wiki.service.ConfluenceStorageText;
import vn.tsolve.worker.service.TenantJobHandler;
import vn.tsolve.worker.service.TenantJobService;
import vn.tsolve.workspace.crypto.TokenCipher;

/**
 * One synchronisation of a linked Space (AC-009.7 to AC-009.11, AC-009.14 to AC-009.16). Every page is read first,
 * with no transaction open; then everything is written in one transaction that holds the link row, so a failed read
 * changes nothing and an unlinked Space gets nothing.
 */
@Component
public class WikiConfluenceSyncJobHandler implements TenantJobHandler {
    public static final String TYPE = "wiki-confluence-sync";
    private static final Logger log = LoggerFactory.getLogger(WikiConfluenceSyncJobHandler.class);
    private static final int MAX_TITLE = 200;

    private final SpaceConfluenceLinkRepository links;
    private final WikiDocumentRepository documents;
    private final WikiChunkRepository chunks;
    private final ConfluenceClient confluence;
    private final ConfluenceStorageText storageText;
    private final JiraServiceAccount jiraAccount;
    private final TokenCipher cipher;
    private final ObjectProvider<TenantContext> tenantContext;
    private final WikiSystemAuditRepository audit;
    private final ObjectProvider<TenantJobService> jobs;
    private final TransactionTemplate transaction;

    public WikiConfluenceSyncJobHandler(
            SpaceConfluenceLinkRepository links,
            WikiDocumentRepository documents,
            WikiChunkRepository chunks,
            ConfluenceClient confluence,
            ConfluenceStorageText storageText,
            JiraServiceAccount jiraAccount,
            TokenCipher cipher,
            ObjectProvider<TenantContext> tenantContext,
            WikiSystemAuditRepository audit,
            ObjectProvider<TenantJobService> jobs,
            PlatformTransactionManager transactions) {
        this.links = links;
        this.documents = documents;
        this.chunks = chunks;
        this.confluence = confluence;
        this.storageText = storageText;
        this.jiraAccount = jiraAccount;
        this.cipher = cipher;
        this.tenantContext = tenantContext;
        this.audit = audit;
        this.jobs = jobs;
        this.transaction = new TransactionTemplate(transactions);
    }

    @Override
    public String handlerType() {
        return TYPE;
    }

    @Override
    public void execute(UUID linkId) {
        Optional<SpaceConfluenceLink> claimed = transaction.execute(
                status -> links.start(linkId, Instant.now()) == 1 ? links.findById(linkId) : Optional.empty());
        if (claimed == null || claimed.isEmpty()) return;
        var link = claimed.get();
        List<PageRead> pages;
        try {
            pages = read(link);
        } catch (ConfluenceException failure) {
            fail(link, failure.getErrorCode(), failure.getHttpStatus(), failure);
            return;
        } catch (RuntimeException failure) {
            fail(link, "UNREACHABLE", 0, failure);
            return;
        }
        List<UUID> toIndex = transaction.execute(status -> write(linkId, pages));
        for (UUID document : toIndex == null ? List.<UUID>of() : toIndex) {
            try {
                jobs.getObject().enqueue("wiki-index", document);
            } catch (RuntimeException failure) {
                log.warn(
                        "Could not enqueue wiki-index for document {} ({})",
                        document,
                        failure.getClass().getSimpleName());
            }
        }
    }

    private List<PageRead> read(SpaceConfluenceLink link) {
        var site = jiraAccount.current().orElseThrow(() -> new ConfluenceException("NO_SITE", 0));
        String token = cipher.decrypt(tenantContext.getObject().requireWorkspaceId(), link.getApiTokenEncrypted());
        var account = new ConfluenceClient.Account(site.siteUrl(), link.getAccountEmail(), token);
        Map<Content, Boolean> restricted = new HashMap<>();
        Function<Content, Boolean> isRestricted =
                content -> restricted.computeIfAbsent(content, item -> confluence.isViewRestricted(account, item));
        var reads = new ArrayList<PageRead>();
        for (Page page : confluence.pages(account, link.getSpaceKey())) {
            boolean viewRestricted = isRestricted.apply(page.content())
                    || page.ancestors().stream().anyMatch(isRestricted::apply);
            reads.add(new PageRead(page, storageText.toText(page.storage()), viewRestricted));
        }
        return reads;
    }

    private List<UUID> write(UUID linkId, List<PageRead> pages) {
        var locked = links.lockById(linkId);
        if (locked.isEmpty()) return List.of();
        var link = locked.get();
        Instant now = Instant.now();
        Map<String, WikiDocument> stored =
                documents.findBySpaceIdAndSource(link.getSpaceId(), WikiDocumentSource.CONFLUENCE).stream()
                        .collect(Collectors.toMap(WikiDocument::getSourcePageId, Function.identity()));
        var toIndex = new ArrayList<UUID>();
        int created = 0;
        int updated = 0;
        int notAtSource = 0;
        int accessUnmapped = 0;
        for (PageRead read : pages) {
            Page page = read.page();
            String title = page.title().length() > MAX_TITLE ? page.title().substring(0, MAX_TITLE) : page.title();
            int words = words(read.text());
            WikiDocument document = stored.remove(page.id());
            if (document == null) {
                document = WikiDocument.fromConfluence(
                        link.getSpaceId(),
                        page.id(),
                        title,
                        page.url(),
                        page.modifiedAt(),
                        page.author(),
                        read.text(),
                        words,
                        now);
                if (read.restricted()) document.markAccessUnmapped(true, now);
                document = documents.save(document);
                created++;
                if (read.restricted()) accessUnmapped++;
                else toIndex.add(document.getId());
                continue;
            }
            boolean modified = !Objects.equals(document.getSourceModifiedAt(), page.modifiedAt());
            boolean foundAgain = document.isNotAtSource();
            boolean wasUnmapped = document.isAccessUnmapped();
            if (modified) {
                document.updateFromConfluence(
                        title, page.url(), page.modifiedAt(), page.author(), read.text(), words, now);
            }
            if (foundAgain) document.markNotAtSource(false, now);
            if (modified || foundAgain) updated++;
            if (read.restricted() != wasUnmapped) document.markAccessUnmapped(read.restricted(), now);
            if (read.restricted() && !wasUnmapped) {
                chunks.deleteByDocumentId(document.getId());
                accessUnmapped++;
            }
            if (!read.restricted() && (modified || wasUnmapped)) toIndex.add(document.getId());
        }
        for (WikiDocument gone : stored.values()) {
            if (!gone.isNotAtSource()) {
                gone.markNotAtSource(true, now);
                notAtSource++;
            }
        }
        link.finishSync(SyncResult.SUCCEEDED, null, now);
        if (created + updated + notAtSource + accessUnmapped > 0) {
            var details = new LinkedHashMap<String, Object>();
            details.put("operation", "SYNC");
            details.put("source", "CONFLUENCE");
            details.put("spaceKey", link.getSpaceKey());
            details.put("created", created);
            details.put("updated", updated);
            details.put("notAtSource", notAtSource);
            details.put("accessUnmapped", accessUnmapped);
            audit.record(
                    AuditAction.KNOWLEDGE_SOURCE_CHANGE,
                    "WIKI_SPACE",
                    links.findSpacePublicId(link.getSpaceId()),
                    details);
        }
        return toIndex;
    }

    private void fail(SpaceConfluenceLink link, String errorCode, int httpStatus, RuntimeException failure) {
        // AC-009.14: the Space, the Confluence space key, the HTTP status and the error class only.
        log.warn(
                "Confluence sync failed space={} spaceKey={} status={} error={}",
                link.getSpaceId(),
                link.getSpaceKey(),
                httpStatus,
                failure.getClass().getSimpleName());
        transaction.executeWithoutResult(status -> links.lockById(link.getId())
                .ifPresent(locked -> locked.finishSync(SyncResult.FAILED, errorCode, Instant.now())));
    }

    private static int words(String text) {
        return text.isEmpty() ? 0 : text.strip().split("(?U)\\s+").length;
    }

    private record PageRead(Page page, String text, boolean restricted) {}
}
