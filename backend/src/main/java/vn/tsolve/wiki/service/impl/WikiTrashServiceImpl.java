package vn.tsolve.wiki.service.impl;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.hibernate.exception.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import vn.tsolve.common.audit.AuditAction;
import vn.tsolve.common.audit.AuditService;
import vn.tsolve.common.exception.BusinessRuleException;
import vn.tsolve.common.exception.NotFoundException;
import vn.tsolve.platform.service.FileStorage;
import vn.tsolve.wiki.dto.WikiRestoreResult;
import vn.tsolve.wiki.dto.WikiTrashItem;
import vn.tsolve.wiki.entity.WikiDocument;
import vn.tsolve.wiki.repository.AccessRepository;
import vn.tsolve.wiki.repository.WikiDocumentRepository;
import vn.tsolve.wiki.repository.WikiSearchRepository;
import vn.tsolve.wiki.service.WikiTrashService;
import vn.tsolve.worker.service.TenantJobService;
import vn.tsolve.worker.service.WebJobQueue;

@Service
@Transactional
public class WikiTrashServiceImpl implements WikiTrashService {
    private static final Logger log = LoggerFactory.getLogger(WikiTrashServiceImpl.class);
    private final WikiDocumentRepository documents;
    private final AccessRepository access;
    private final WikiSearchRepository search;
    // Optional like every FileStorage and worker user: neither is in every setup (StorageConfig, BUG-296, BUG-307).
    private final ObjectProvider<FileStorage> storage;
    private final AuditService audit;
    private final ObjectProvider<TenantJobService> jobs;
    // The web process has no worker; it queues the job for the worker process instead (BUG-360).
    private final ObjectProvider<WebJobQueue> webJobs;

    public WikiTrashServiceImpl(
            WikiDocumentRepository documents,
            AccessRepository access,
            WikiSearchRepository search,
            ObjectProvider<FileStorage> storage,
            AuditService audit,
            ObjectProvider<TenantJobService> jobs,
            ObjectProvider<WebJobQueue> webJobs) {
        this.documents = documents;
        this.access = access;
        this.search = search;
        this.storage = storage;
        this.audit = audit;
        this.jobs = jobs;
        this.webJobs = webJobs;
    }

    @Override
    public void trash(UUID userId, UUID documentId) {
        Managed managed = requireManagedDocument(userId, documentId, WikiDocument.Status.PUBLISHED);
        WikiDocument document = managed.document();
        document.trash(userId, Instant.now());
        documents.saveAndFlush(document);
        record(managed, "TRASH", AuditAction.DELETE);
    }

    @Override
    @Transactional(readOnly = true)
    public List<WikiTrashItem> listTrash(UUID userId, UUID spaceId) {
        var space = search.findSpace(userId, spaceId).orElseThrow(() -> new NotFoundException("MSG04", Map.of()));
        if (!access.managesSpace(userId, space.spaceId())) throw new AccessDeniedException("MSG08");
        return search.listTrash(space.spaceId());
    }

    @Override
    public WikiRestoreResult restore(UUID userId, UUID documentId) {
        Managed managed = requireManagedDocument(userId, documentId, WikiDocument.Status.DELETED);
        WikiDocument document = managed.document();
        String original = document.getTitle();
        String title = original;
        for (int number = 1;
                documents.existsBySpaceIdAndFolderIdAndStatusAndTitleIgnoreCase(
                        document.getSpaceId(), document.getFolderId(), WikiDocument.Status.PUBLISHED, title);
                number++) {
            String suffix = number == 1 ? " (restored)" : " (restored " + number + ")";
            int end = Math.min(original.length(), 200 - suffix.length());
            // Never cut between the two halves of a surrogate pair.
            if (end > 0 && Character.isHighSurrogate(original.charAt(end - 1))) end--;
            title = original.substring(0, end) + suffix;
        }
        document.restore(title, Instant.now());
        try {
            documents.saveAndFlush(document);
        } catch (DataIntegrityViolationException failure) {
            for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
                if (cause instanceof ConstraintViolationException constraint
                        && "uq_wiki_document_published_title".equals(constraint.getConstraintName())) {
                    throw new BusinessRuleException("MSG84", Map.of());
                }
            }
            throw failure;
        }
        record(managed, "RESTORE", AuditAction.PUBLISH);
        if (document.getIndexStatus() != WikiDocument.IndexStatus.INDEXED) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    try {
                        TenantJobService worker = jobs.getIfAvailable();
                        WebJobQueue web = webJobs.getIfAvailable();
                        if (worker != null) worker.enqueueFromRequest("wiki-index", documentId);
                        else if (web != null) web.enqueue("wiki-index", documentId);
                        else log.warn("No worker configured; restored Wiki document {} stays unindexed", documentId);
                    } catch (RuntimeException failure) {
                        // The restore has committed, so an indexing failure must not fail the request.
                        log.warn(
                                "Could not enqueue wiki-index for restored Wiki document {} ({})",
                                documentId,
                                failure.getClass().getSimpleName());
                    }
                }
            });
        }
        return new WikiRestoreResult(title, !title.equals(original));
    }

    @Override
    public void deletePermanently(UUID userId, UUID documentId) {
        Managed managed = requireManagedDocument(userId, documentId, WikiDocument.Status.DELETED);
        WikiDocument document = managed.document();
        record(managed, "PERMANENT", AuditAction.DELETE);
        documents.delete(document);
        documents.flush();
        String key = document.getFileKey();
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                try {
                    FileStorage target = storage.getIfAvailable();
                    if (target == null) throw new IllegalStateException("No file storage configured");
                    target.delete(key);
                } catch (RuntimeException failure) {
                    log.warn("Could not remove permanently deleted Wiki file key={}", key);
                }
            }
        });
    }

    private Managed requireManagedDocument(UUID userId, UUID documentId, WikiDocument.Status status) {
        // Plain read first: only the Space's Knowledge Manager may take the row lock below.
        var space = search.findDocumentSpace(documentId).orElseThrow(() -> new NotFoundException("MSG110", Map.of()));
        if (!access.managesSpace(userId, space.spaceId())) {
            if (access.findAvailableDocuments(userId, List.of(documentId)).contains(documentId)) {
                throw new AccessDeniedException("MSG08");
            }
            throw new NotFoundException("MSG110", Map.of());
        }
        if (access.isConfluenceLinked(space.spaceId())) throw new BusinessRuleException("MSG06", Map.of());
        // Share the indexer's row lock so indexing and trash transitions cannot overwrite each other.
        WikiDocument document =
                documents.findForIndexing(documentId).orElseThrow(() -> new NotFoundException("MSG110", Map.of()));
        if (document.getStatus() != status) throw new NotFoundException("MSG110", Map.of());
        return new Managed(document, space.publicId());
    }

    private void record(Managed managed, String operation, AuditAction action) {
        WikiDocument document = managed.document();
        audit.record(
                action,
                "WIKI_DOCUMENT",
                document.getId(),
                Map.of("operation", operation, "title", document.getTitle(), "spaceId", managed.spacePublicId()));
    }

    private record Managed(WikiDocument document, UUID spacePublicId) {}
}
