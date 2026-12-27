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
import vn.tsolve.wiki.entity.Folder;
import vn.tsolve.wiki.entity.SpaceConfluenceLink;
import vn.tsolve.wiki.entity.SpaceConfluenceLink.SyncResult;
import vn.tsolve.wiki.entity.WikiDocument;
import vn.tsolve.wiki.entity.WikiDocumentSource;
import vn.tsolve.wiki.exception.ConfluenceException;
import vn.tsolve.wiki.repository.FolderRepository;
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
 * One synchronisation of a linked Space (AC-009.7 to AC-009.11, AC-009.14 to AC-009.16, AC-009.23 to AC-009.25). Every page is read first,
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
    private final FolderRepository folders;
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
            FolderRepository folders,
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
        this.folders = folders;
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
        SourceRead source;
        try {
            source = read(link);
        } catch (ConfluenceException failure) {
            fail(link, failure.getErrorCode(), failure.getHttpStatus(), failure);
            return;
        } catch (RuntimeException failure) {
            fail(link, "UNREACHABLE", 0, failure);
            return;
        }
        List<UUID> toIndex = transaction.execute(status -> write(link, source));
        if (toIndex == null) {
            runAgain(linkId);
            return;
        }
        for (UUID document : toIndex) {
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

    /** AC-009.27: the row is QUEUED again; without a worker to take it, the next recurring run does (AC-009.5). */
    private void runAgain(UUID linkId) {
        try {
            jobs.getObject().enqueue(TYPE, linkId);
        } catch (RuntimeException failure) {
            transaction.execute(status -> links.release(linkId));
            log.warn(
                    "Could not queue the Confluence sync again link={} ({})",
                    linkId,
                    failure.getClass().getSimpleName());
        }
    }

    private SourceRead read(SpaceConfluenceLink link) {
        var site = jiraAccount.current().orElseThrow(() -> new ConfluenceException("NO_SITE", 0));
        String token = cipher.decrypt(tenantContext.getObject().requireWorkspaceId(), link.getApiTokenEncrypted());
        var account = new ConfluenceClient.Account(site.siteUrl(), link.getAccountEmail(), token);
        Map<Content, Boolean> restricted = new HashMap<>();
        Function<Content, Boolean> isRestricted =
                content -> restricted.computeIfAbsent(content, item -> confluence.isViewRestricted(account, item));
        var pages = new ArrayList<PageRead>();
        var tree = new LinkedHashMap<String, FolderRead>();
        for (Page page : confluence.pages(account, link.getSpaceKey())) {
            if (!link.isSelected(
                    page.id(), page.ancestors().stream().map(Content::id).toList())) continue;
            String parentId = null;
            int level = 0;
            boolean viewRestricted = false;
            for (Content ancestor : page.ancestors().reversed()) {
                viewRestricted |= isRestricted.apply(ancestor);
                tree.putIfAbsent(ancestor.id(), new FolderRead(ancestor, parentId, ++level, viewRestricted));
                parentId = ancestor.id();
            }
            viewRestricted |= isRestricted.apply(page.content());
            pages.add(new PageRead(page, parentId, storageText.toText(page.storage()), viewRestricted));
        }
        return new SourceRead(pages, List.copyOf(tree.values()));
    }

    /** Answers the documents to index, or null when the selection changed since {@code claimed} was read. */
    private List<UUID> write(SpaceConfluenceLink claimed, SourceRead source) {
        var locked = links.lockById(claimed.getId());
        if (locked.isEmpty()) return List.of();
        var link = locked.get();
        Instant now = Instant.now();
        if (!link.hasSameSelection(claimed)) {
            link.requeueSync(now);
            return null;
        }
        Map<String, Folder> goneFolders = folders.findBySpaceId(link.getSpaceId()).stream()
                .collect(Collectors.toMap(Folder::getSourceContentId, Function.identity()));
        Map<String, UUID> folderIds = writeFolders(link, source.folders(), goneFolders, now);
        Map<String, WikiDocument> stored =
                documents.findBySpaceIdAndSource(link.getSpaceId(), WikiDocumentSource.CONFLUENCE).stream()
                        .collect(Collectors.toMap(WikiDocument::getSourcePageId, Function.identity()));
        var toIndex = new ArrayList<UUID>();
        int created = 0;
        int updated = 0;
        int accessUnmapped = 0;
        for (PageRead read : source.pages()) {
            Page page = read.page();
            String title = cut(page.title());
            // A page with pages below it is a folder and lies inside it (AC-009.23).
            UUID folderId = folderIds.getOrDefault(page.id(), folderIds.get(read.parentId()));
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
                document.moveTo(folderId, now);
                if (read.restricted()) document.markAccessUnmapped(true, now);
                document = documents.save(document);
                created++;
                if (read.restricted()) accessUnmapped++;
                else toIndex.add(document.getId());
                continue;
            }
            boolean modified = !Objects.equals(document.getSourceModifiedAt(), page.modifiedAt());
            boolean moved = !Objects.equals(document.getFolderId(), folderId);
            boolean wasUnmapped = document.isAccessUnmapped();
            if (modified) {
                document.updateFromConfluence(
                        title, page.url(), page.modifiedAt(), page.author(), read.text(), words, now);
            }
            if (moved) document.moveTo(folderId, now);
            if (modified || moved) updated++;
            if (read.restricted() != wasUnmapped) document.markAccessUnmapped(read.restricted(), now);
            if (read.restricted() && !wasUnmapped) {
                chunks.deleteByDocumentId(document.getId());
                accessUnmapped++;
            }
            if (!read.restricted() && (modified || wasUnmapped)) toIndex.add(document.getId());
        }
        int deleted = stored.size();
        // Moved documents leave their old folders before these go: the foreign keys restrict.
        documents.flush();
        if (deleted > 0)
            documents.deleteByIds(
                    stored.values().stream().map(WikiDocument::getId).toList());
        if (!goneFolders.isEmpty())
            folders.deleteByIds(goneFolders.values().stream().map(Folder::getId).toList());
        link.finishSync(SyncResult.SUCCEEDED, null, now);
        if (created + updated + deleted + accessUnmapped > 0) {
            var details = new LinkedHashMap<String, Object>();
            details.put("operation", "SYNC");
            details.put("source", "CONFLUENCE");
            details.put("spaceKey", link.getSpaceKey());
            details.put("created", created);
            details.put("updated", updated);
            details.put("deleted", deleted);
            details.put("accessUnmapped", accessUnmapped);
            audit.record(
                    AuditAction.KNOWLEDGE_SOURCE_CHANGE,
                    "WIKI_SPACE",
                    links.findSpacePublicId(link.getSpaceId()),
                    details);
        }
        return toIndex;
    }

    /** Creates and updates the folders, parents first, and leaves in {@code stored} those no longer in the tree. */
    private Map<String, UUID> writeFolders(
            SpaceConfluenceLink link, List<FolderRead> reads, Map<String, Folder> stored, Instant now) {
        var ids = new HashMap<String, UUID>();
        for (FolderRead read : reads) {
            Content content = read.content();
            String name = content.title().isBlank() ? "Untitled" : cut(content.title());
            UUID parentId = ids.get(read.parentId());
            Folder folder = stored.remove(content.id());
            if (folder == null) {
                folder = folders.save(Folder.fromConfluence(
                        link.getSpaceId(),
                        content.id(),
                        parentId,
                        name,
                        (short) read.level(),
                        read.restricted(),
                        link.getLinkedBy(),
                        now));
            } else {
                folder.updateFromConfluence(parentId, name, (short) read.level(), read.restricted(), now);
            }
            ids.put(content.id(), folder.getId());
        }
        folders.flush();
        return ids;
    }

    private void fail(SpaceConfluenceLink link, String errorCode, int httpStatus, RuntimeException failure) {
        // AC-009.14: the Space, the Confluence space key, the HTTP status and the error class only.
        log.warn(
                "Confluence sync failed space={} spaceKey={} status={} error={}",
                link.getSpaceId(),
                link.getSpaceKey(),
                httpStatus,
                failure.getClass().getSimpleName());
        Boolean again = transaction.execute(status -> {
            var locked = links.lockById(link.getId());
            if (locked.isEmpty()) return false;
            locked.get().finishSync(SyncResult.FAILED, errorCode, Instant.now());
            if (locked.get().hasSameSelection(link)) return false;
            locked.get().requeueSync(Instant.now());
            return true;
        });
        if (Boolean.TRUE.equals(again)) runAgain(link.getId());
    }

    private static String cut(String title) {
        return title.length() > MAX_TITLE ? title.substring(0, MAX_TITLE) : title;
    }

    private static int words(String text) {
        return text.isEmpty() ? 0 : text.strip().split("(?U)\\s+").length;
    }

    private record PageRead(Page page, String parentId, String text, boolean restricted) {}

    /** A content above a page; {@code restricted} counts its own ancestors too (AC-009.24). */
    private record FolderRead(Content content, String parentId, int level, boolean restricted) {}

    /** The folders come parents first. */
    private record SourceRead(List<PageRead> pages, List<FolderRead> folders) {}
}
