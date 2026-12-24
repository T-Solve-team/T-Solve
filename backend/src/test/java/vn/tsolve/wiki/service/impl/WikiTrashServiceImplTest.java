package vn.tsolve.wiki.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import vn.tsolve.common.audit.AuditAction;
import vn.tsolve.common.audit.AuditService;
import vn.tsolve.common.exception.BusinessRuleException;
import vn.tsolve.common.exception.NotFoundException;
import vn.tsolve.platform.service.FileStorage;
import vn.tsolve.wiki.dto.WikiDocumentDetail;
import vn.tsolve.wiki.dto.WikiTrashItem;
import vn.tsolve.wiki.entity.WikiDocument;
import vn.tsolve.wiki.entity.WikiDocument.IndexStatus;
import vn.tsolve.wiki.entity.WikiDocument.Status;
import vn.tsolve.wiki.entity.WikiDocumentSource;
import vn.tsolve.wiki.entity.WikiDocumentType;
import vn.tsolve.wiki.repository.AccessRepository;
import vn.tsolve.wiki.repository.WikiDocumentRepository;
import vn.tsolve.wiki.repository.WikiSearchRepository;
import vn.tsolve.worker.service.TenantJobService;
import vn.tsolve.worker.service.WebJobQueue;

class WikiTrashServiceImplTest {
    private final WikiDocumentRepository documents = mock(WikiDocumentRepository.class);
    private final AccessRepository access = mock(AccessRepository.class);
    private final WikiSearchRepository search = mock(WikiSearchRepository.class);
    private final FileStorage storage = mock(FileStorage.class);
    private final AuditService audit = mock(AuditService.class);
    private final TenantJobService jobs = mock(TenantJobService.class);
    private final WikiTrashServiceImpl service = new WikiTrashServiceImpl(
            documents,
            access,
            search,
            provider(FileStorage.class, storage),
            audit,
            provider(TenantJobService.class, jobs),
            provider(WebJobQueue.class, null));
    private final UUID user = UUID.randomUUID();
    private final UUID space = UUID.randomUUID();
    private final UUID id = UUID.randomUUID();
    private final UUID folder = UUID.randomUUID();
    private WikiDocument document;

    @BeforeEach
    void setup() {
        document = new WikiDocument(
                42,
                folder,
                "Guide",
                WikiDocument.Visibility.DEPARTMENT,
                WikiDocumentType.OTHER,
                "Text",
                "wiki/file",
                "guide.pdf",
                42,
                "application/pdf",
                1,
                user,
                Instant.EPOCH);
        ReflectionTestUtils.setField(document, "id", id);
        when(documents.findForIndexing(id)).thenReturn(Optional.of(document));
        when(access.managesSpace(user, 42)).thenReturn(true);
        when(search.findDocumentSpace(id)).thenReturn(Optional.of(new WikiSearchRepository.DocumentSpace(42, space)));
        when(search.findSpace(user, space)).thenReturn(Optional.of(new WikiSearchRepository.SpaceAccess(42, true)));
        TransactionSynchronizationManager.initSynchronization();
    }

    @AfterEach
    void cleanup() {
        TransactionSynchronizationManager.clearSynchronization();
    }

    @Test
    void allowsManagerReadOnlyTrashDetailAndHidesItOtherwise_AC_005_4() {
        var detail = new WikiDocumentDetail(
                id,
                "Guide",
                space,
                "Wiki",
                folder,
                "Guides",
                "DEPARTMENT",
                WikiDocumentType.OTHER,
                "Owner",
                Instant.EPOCH,
                "Text",
                "guide.pdf",
                42L,
                false,
                true,
                IndexStatus.INDEXED,
                null,
                WikiDocumentSource.UPLOAD,
                null,
                false);
        var browse = new WikiBrowseServiceImpl(search);
        when(search.findDocument(user, id)).thenReturn(Optional.empty());
        when(search.findTrashedDocument(user, id)).thenReturn(Optional.of(detail));
        assertThat(browse.getDocument(user, id)).isEqualTo(detail);
        assertThat(browse.getDocument(user, id).canDelete()).isFalse();
        when(search.findTrashedDocument(user, id)).thenReturn(Optional.empty());
        assertMissing(() -> browse.getDocument(user, id));
    }

    @Test
    void marksTrashWithActorAndTimeAndRetainsIndexAndFile_AC_005_1_AC_005_11() {
        ReflectionTestUtils.setField(document, "indexStatus", IndexStatus.INDEXED);
        Instant before = Instant.now();
        service.trash(user, id);
        assertThat(document.getStatus()).isEqualTo(Status.DELETED);
        assertThat(document.getDeletedBy()).isEqualTo(user);
        assertThat(document.getDeletedAt()).isBetween(before, Instant.now());
        assertThat(document.getUpdatedAt()).isEqualTo(document.getDeletedAt());
        assertThat(document.getIndexStatus()).isEqualTo(IndexStatus.INDEXED);
        verify(documents).saveAndFlush(document);
        verify(audit).record(AuditAction.DELETE, "WIKI_DOCUMENT", id, details("TRASH", "Guide"));
        assertThat(TransactionSynchronizationManager.getSynchronizations()).isEmpty();
        verifyNoInteractions(storage, jobs);
    }

    @Test
    void listsOnlyManagedSpaceTrash_AC_005_3() {
        var item = new WikiTrashItem(id, "Guide", null, "Owner", "Manager", Instant.EPOCH);
        when(search.listTrash(42)).thenReturn(List.of(item));
        assertThat(service.listTrash(user, space)).containsExactly(item);
        when(access.managesSpace(user, 42)).thenReturn(false);
        assertThatThrownBy(() -> service.listTrash(user, space)).isInstanceOf(AccessDeniedException.class);
        when(search.findSpace(user, space)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.listTrash(user, space))
                .isInstanceOfSatisfying(NotFoundException.class, error -> assertThat(error.getCode())
                        .isEqualTo("MSG04"));
    }

    @Test
    void restoresInOriginalFolderAndClearsDeletionMetadata_AC_005_5_AC_005_11() {
        deleted();
        var result = service.restore(user, id);
        assertThat(result.title()).isEqualTo("Guide");
        assertThat(result.renamed()).isFalse();
        assertThat(document.getStatus()).isEqualTo(Status.PUBLISHED);
        assertThat(document.getFolderId()).isEqualTo(folder);
        assertThat(document.getDeletedBy()).isNull();
        assertThat(document.getDeletedAt()).isNull();
        verify(audit).record(AuditAction.PUBLISH, "WIKI_DOCUMENT", id, details("RESTORE", "Guide"));
    }

    @ParameterizedTest
    @MethodSource("takenTitles")
    void skipsTakenRestoredSuffixesAndShortensLongTitles_AC_005_6(String title, List<String> taken, String expected) {
        deleted();
        ReflectionTestUtils.setField(document, "title", title);
        for (String used : taken) {
            when(documents.existsBySpaceIdAndFolderIdAndStatusAndTitleIgnoreCase(42L, folder, Status.PUBLISHED, used))
                    .thenReturn(true);
        }
        var result = service.restore(user, id);
        assertThat(result.title()).isEqualTo(expected).hasSizeLessThanOrEqualTo(200);
        assertThat(result.renamed()).isTrue();
        assertThat(document.getTitle()).isEqualTo(result.title());
    }

    private static Stream<Arguments> takenTitles() {
        return Stream.of(
                Arguments.of("Guide", List.of("Guide", "Guide (restored)"), "Guide (restored 2)"),
                Arguments.of("x".repeat(200), List.of("x".repeat(200)), "x".repeat(189) + " (restored)"));
    }

    @Test
    void neverSplitsSurrogatePairWhenShorteningTitle_BUG_304() {
        deleted();
        String original = "x".repeat(188) + "\uD83D\uDE00" + "y".repeat(10);
        ReflectionTestUtils.setField(document, "title", original);
        when(documents.existsBySpaceIdAndFolderIdAndStatusAndTitleIgnoreCase(42L, folder, Status.PUBLISHED, original))
                .thenReturn(true);
        var result = service.restore(user, id);
        assertThat(result.title()).isEqualTo("x".repeat(188) + " (restored)");
    }

    @ParameterizedTest
    @EnumSource(IndexStatus.class)
    void enqueuesOnlyUnindexedRestoresAfterCommit_AC_005_7(IndexStatus index) {
        deleted();
        ReflectionTestUtils.setField(document, "indexStatus", index);
        service.restore(user, id);
        verifyNoInteractions(jobs);
        if (index == IndexStatus.INDEXED) {
            assertThat(TransactionSynchronizationManager.getSynchronizations()).isEmpty();
        } else {
            assertThat(TransactionSynchronizationManager.getSynchronizations()).hasSize(1);
            commit();
            verify(jobs).enqueueFromRequest("wiki-index", id);
        }
        assertThat(document.getIndexStatus()).isEqualTo(index);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void keepsRestoreCommittedWhenIndexEnqueueFails_AC_005_7_BUG_388(boolean hasWorker) {
        deleted();
        WebJobQueue webJobs = mock(WebJobQueue.class);
        var restoreService = new WikiTrashServiceImpl(
                documents,
                access,
                search,
                provider(FileStorage.class, storage),
                audit,
                provider(TenantJobService.class, hasWorker ? jobs : null),
                provider(WebJobQueue.class, hasWorker ? null : webJobs));
        var failure = new IllegalStateException("Workspace inactive");
        if (hasWorker) when(jobs.enqueueFromRequest("wiki-index", id)).thenThrow(failure);
        else when(webJobs.enqueue("wiki-index", id)).thenThrow(failure);

        restoreService.restore(user, id);
        verifyNoInteractions(jobs, webJobs);
        Logger logger = (Logger) LoggerFactory.getLogger(WikiTrashServiceImpl.class);
        var appender = new ListAppender<ILoggingEvent>();
        appender.start();
        logger.addAppender(appender);
        try {
            assertThatCode(this::commit).doesNotThrowAnyException();
            if (hasWorker) verify(jobs).enqueueFromRequest("wiki-index", id);
            else verify(webJobs).enqueue("wiki-index", id);
            assertThat(document.getStatus()).isEqualTo(Status.PUBLISHED);
            assertThat(document.getIndexStatus()).isEqualTo(IndexStatus.PENDING);
            assertThat(appender.list).anySatisfy(event -> {
                assertThat(event.getLevel()).isEqualTo(Level.WARN);
                assertThat(event.getFormattedMessage())
                        .contains(id.toString(), "IllegalStateException")
                        .doesNotContain(document.getTitle(), failure.getMessage());
                assertThat(event.getThrowableProxy()).isNull();
            });
        } finally {
            logger.detachAppender(appender);
            appender.stop();
        }
    }

    @Test
    void resolvesAuditSpaceBeforeRemovingDocument_AC_005_8_AC_005_11_BUG_279_BUG_302() {
        deleted();
        doAnswer(call -> {
                    when(search.findDocumentSpace(id)).thenReturn(Optional.empty());
                    return null;
                })
                .when(documents)
                .flush();
        service.deletePermanently(user, id);
        verify(search).findDocumentSpace(id);
        verify(documents).delete(document);
        verify(documents).flush();
        verify(audit).record(AuditAction.DELETE, "WIKI_DOCUMENT", id, details("PERMANENT", "Guide"));
        verifyNoInteractions(storage, jobs);
        commit();
        verify(storage).delete("wiki/file");
    }

    @Test
    void logsFileKeyAtWarnWithoutFailingCommittedDelete_AC_005_12() {
        deleted();
        doThrow(new IllegalStateException("offline")).when(storage).delete("wiki/file");
        Logger logger = (Logger) LoggerFactory.getLogger(WikiTrashServiceImpl.class);
        var appender = new ListAppender<ILoggingEvent>();
        appender.start();
        logger.addAppender(appender);
        try {
            service.deletePermanently(user, id);
            commit();
            assertThat(appender.list).anySatisfy(event -> {
                assertThat(event.getLevel()).isEqualTo(Level.WARN);
                assertThat(event.getFormattedMessage()).contains("wiki/file");
            });
            verify(documents).delete(document);
        } finally {
            logger.detachAppender(appender);
            appender.stop();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"TRASH", "RESTORE", "PERMANENT"})
    void rejectsWrongStateAndUnknownDocumentWithoutSideEffects_AC_005_9(String operation) {
        if (operation.equals("TRASH")) deleted();
        assertMissing(() -> act(operation));
        when(documents.findForIndexing(id)).thenReturn(Optional.empty());
        assertMissing(() -> act(operation));
        verify(documents, never()).saveAndFlush(any());
        verify(documents, never()).delete(any());
        verifyNoInteractions(audit, storage, jobs);
    }

    @ParameterizedTest
    @ValueSource(strings = {"TRASH", "RESTORE", "PERMANENT"})
    void returnsForbiddenForViewableDocumentAndNotFoundOtherwiseWithoutLocking_AC_005_10_BUG_302(String operation) {
        when(access.managesSpace(user, 42)).thenReturn(false);
        when(access.findAvailableDocuments(user, List.of(id))).thenReturn(Set.of(id));
        assertThatThrownBy(() -> act(operation)).isInstanceOf(AccessDeniedException.class);
        when(access.findAvailableDocuments(user, List.of(id))).thenReturn(Set.of());
        assertMissing(() -> act(operation));
        verify(documents, never()).findForIndexing(any());
        assertThat(document.getStatus()).isEqualTo(Status.PUBLISHED);
        verify(documents, never()).saveAndFlush(any());
        verify(documents, never()).delete(any());
        verifyNoInteractions(audit, storage, jobs);
    }

    @Test
    void mapsOnlyPublishedTitleConstraintAndSchedulesNothingOnConflict_AC_005_17_BUG_280() {
        deleted();
        var failure = new DataIntegrityViolationException(
                "duplicate", new ConstraintViolationException("duplicate", null, "uq_wiki_document_published_title"));
        when(documents.saveAndFlush(document)).thenThrow(failure);
        assertThatThrownBy(() -> service.restore(user, id))
                .isInstanceOfSatisfying(BusinessRuleException.class, error -> assertThat(error.getCode())
                        .isEqualTo("MSG84"));
        assertThat(TransactionSynchronizationManager.getSynchronizations()).isEmpty();
        verifyNoInteractions(audit, jobs, storage);
    }

    @Test
    void rethrowsAnyOtherIntegrityFailureOnRestore_AC_005_17() {
        deleted();
        var unrelated = new DataIntegrityViolationException(
                "other", new ConstraintViolationException("other", null, "unrelated_key"));
        doThrow(unrelated).when(documents).saveAndFlush(document);
        assertThatThrownBy(() -> service.restore(user, id)).isSameAs(unrelated);
        verifyNoInteractions(audit, jobs, storage);
    }

    @ParameterizedTest
    @ValueSource(strings = {"TRASH", "RESTORE", "PERMANENT"})
    void refusesEveryChangeInAConfluenceLinkedSpace(String operation) {
        when(access.isConfluenceLinked(42)).thenReturn(true);
        assertThatThrownBy(() -> act(operation))
                .isInstanceOfSatisfying(BusinessRuleException.class, error -> assertThat(error.getCode())
                        .isEqualTo("MSG06"));
        verify(documents, never()).findForIndexing(any());
        verifyNoInteractions(audit, storage, jobs);
    }

    @ParameterizedTest
    @ValueSource(strings = {"RESTORE", "PERMANENT"})
    void schedulesNoExternalSideEffectWhenAuditFails_AC_005_8_AC_005_11(String operation) {
        deleted();
        doThrow(new IllegalStateException("audit unavailable")).when(audit).record(any(), any(), any(), any());
        assertThatThrownBy(() -> act(operation)).isInstanceOf(IllegalStateException.class);
        assertThat(TransactionSynchronizationManager.getSynchronizations()).isEmpty();
        verifyNoInteractions(jobs, storage);
    }

    private Map<String, Object> details(String operation, String title) {
        return Map.of("operation", operation, "title", title, "spaceId", space);
    }

    private void deleted() {
        ReflectionTestUtils.setField(document, "status", Status.DELETED);
        ReflectionTestUtils.setField(document, "deletedBy", user);
        ReflectionTestUtils.setField(document, "deletedAt", Instant.EPOCH);
    }

    private void act(String operation) {
        act(service, operation);
    }

    private void act(WikiTrashServiceImpl service, String operation) {
        switch (operation) {
            case "TRASH" -> service.trash(user, id);
            case "RESTORE" -> service.restore(user, id);
            case "PERMANENT" -> service.deletePermanently(user, id);
            default -> throw new IllegalArgumentException(operation);
        }
    }

    @ParameterizedTest
    @CsvSource({"PERMANENT, 1", "RESTORE, 0"})
    void startsAndDeletesWithoutFileStorageOrWorker_BUG_307(String operation, int deletes) {
        var bare = new WikiTrashServiceImpl(
                documents,
                access,
                search,
                provider(FileStorage.class, null),
                audit,
                provider(TenantJobService.class, null),
                provider(WebJobQueue.class, null));
        deleted();
        act(bare, operation);
        assertThatCode(this::commit).doesNotThrowAnyException();
        verify(documents, times(deletes)).delete(document);
    }

    @Test
    void restoreQueuesTheIndexForTheWorkerProcessFromTheWebProcess_AC_005_7_BUG_360() {
        WebJobQueue webJobs = mock(WebJobQueue.class);
        var web = new WikiTrashServiceImpl(
                documents,
                access,
                search,
                provider(FileStorage.class, storage),
                audit,
                provider(TenantJobService.class, null),
                provider(WebJobQueue.class, webJobs));
        deleted();
        web.restore(user, id);
        commit();
        verify(webJobs).enqueue("wiki-index", id);
    }

    private static <T> ObjectProvider<T> provider(Class<T> type, T bean) {
        var factory = new StaticListableBeanFactory();
        if (bean != null) factory.addBean("bean", bean);
        return factory.getBeanProvider(type);
    }

    private void commit() {
        TransactionSynchronizationManager.getSynchronizations().forEach(sync -> sync.afterCommit());
    }

    private void assertMissing(org.assertj.core.api.ThrowableAssert.ThrowingCallable action) {
        assertThatThrownBy(action).isInstanceOfSatisfying(NotFoundException.class, error -> assertThat(error.getCode())
                .isEqualTo("MSG110"));
    }
}
