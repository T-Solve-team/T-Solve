package vn.tsolve.wiki.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.argThat;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.TextNode;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mapstruct.factory.Mappers;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartFile;
import vn.tsolve.ai.client.LlmClient;
import vn.tsolve.common.audit.AuditAction;
import vn.tsolve.common.audit.AuditService;
import vn.tsolve.common.exception.CodedException;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.common.tenant.ThreadLocalTenantContext;
import vn.tsolve.platform.service.FileStorage;
import vn.tsolve.wiki.InMemoryFileStorage;
import vn.tsolve.wiki.dto.WikiDocumentRef;
import vn.tsolve.wiki.dto.WikiPublishMetadata;
import vn.tsolve.wiki.dto.WikiUploadPreview;
import vn.tsolve.wiki.entity.Folder;
import vn.tsolve.wiki.entity.WikiDocument;
import vn.tsolve.wiki.entity.WikiDocument.Visibility;
import vn.tsolve.wiki.entity.WikiDocumentType;
import vn.tsolve.wiki.exception.WikiStorageUnavailableException;
import vn.tsolve.wiki.mapper.WikiDocumentMapper;
import vn.tsolve.wiki.repository.AccessRepository;
import vn.tsolve.wiki.repository.FolderRepository;
import vn.tsolve.wiki.repository.WikiDocumentRepository;
import vn.tsolve.wiki.repository.WikiSearchRepository;
import vn.tsolve.wiki.service.DocumentTypeClassifier;
import vn.tsolve.wiki.service.TextCleaner;
import vn.tsolve.wiki.service.TextExtractor;
import vn.tsolve.worker.service.TenantJobService;
import vn.tsolve.worker.service.WebJobQueue;

class WikiUploadServiceImplTest {
    private static final UUID FOLDER = UUID.randomUUID();

    private final WikiDocumentRepository documents = mock(WikiDocumentRepository.class);
    private final FolderRepository folders = mock(FolderRepository.class);
    private final AccessRepository access = mock(AccessRepository.class);
    private final WikiSearchRepository spaces = mock(WikiSearchRepository.class);
    private final AuditService audit = mock(AuditService.class);
    private final TenantJobService jobs = mock(TenantJobService.class);
    private boolean deleteFails;
    private final InMemoryFileStorage storage = new InMemoryFileStorage() {
        @Override
        public void delete(String key) {
            if (deleteFails) throw new IllegalStateException("Delete failed");
            super.delete(key);
        }
    };
    private final TestTransactions transactions = new TestTransactions();
    private final UUID user = UUID.randomUUID();
    private final UUID space = UUID.randomUUID();
    private final LlmClient llm = mock(LlmClient.class);
    private final DocumentTypeClassifier classifier =
            spy(new DocumentTypeClassifier(llm, new ObjectMapper(), "3s", "60s"));
    private final WikiUploadServiceImpl service = service(
            new TextExtractor(new TextCleaner()), provider(FileStorage.class, storage), jobProvider(), none(), none());

    @BeforeEach
    void setup() {
        when(spaces.findSpace(user, space)).thenReturn(Optional.of(new WikiSearchRepository.SpaceAccess(1L, true)));
        when(access.lockActiveSpace(space)).thenReturn(Optional.of(1L));
        when(access.managesSpace(user, 1L)).thenReturn(true);
        when(documents.saveAndFlush(any())).thenAnswer(call -> {
            WikiDocument document = call.getArgument(0);
            ReflectionTestUtils.setField(document, "id", UUID.randomUUID());
            return document;
        });
    }

    @Test
    void previewsInOrderWithTruncatedTitlesExcerptsAndNoWrites_AC_004_1_AC_004_2() throws IOException {
        List<MultipartFile> files = List.of(
                file("guide.pdf", "  " + "a".repeat(205) + ".PDF"),
                file("guide.docx", "doc.docx"),
                file("encrypted.pdf", "encrypted.pdf"),
                file("image-only.pdf", "scan.pdf"));
        when(llm.chat(any(), any())).thenReturn("{\"documentType\":\"GUIDE\"}");
        var result = service.extract(user, space, files);
        assertThat(result).hasSize(4);
        assertThat(result.getFirst().title()).isEqualTo("a".repeat(200));
        assertThat(result.getFirst().excerpt()).startsWith("Wiki guide").hasSizeLessThanOrEqualTo(300);
        assertThat(result.getFirst().wordCount()).isEqualTo(5);
        assertThat(result.get(1).fileName()).isEqualTo("doc.docx");
        assertThat(result.get(1).result()).isEqualTo("READY");
        assertThat(result.subList(0, 2))
                .allSatisfy(row -> assertThat(row.documentType()).isEqualTo(WikiDocumentType.GUIDE));
        assertThat(result.subList(2, 4)).allSatisfy(row -> {
            assertThat(row.result()).isEqualTo("UNREADABLE");
            assertThat(row.excerpt()).isEmpty();
            assertThat(row.wordCount()).isZero();
            assertThat(row.documentType()).isEqualTo(WikiDocumentType.OTHER);
        });
        assertThat(storage.files).isEmpty();
        verifyNoInteractions(documents, audit, jobs);
    }

    @ParameterizedTest
    @CsvSource({"'\u200b', UNREADABLE, ''", "'Wiki\u200b\u00a0guide', READY, 'Wiki guide\n'"})
    void previewsAndClassifiesCleanedDocxText_AC_008_1(String text, String result, String classified)
            throws IOException {
        when(llm.chat(any(), any())).thenReturn("{\"documentType\":\"GUIDE\"}");

        var preview = service.extract(user, space, List.of(docx(text)));

        assertThat(preview.getFirst().result()).isEqualTo(result);
        verify(classifier).classify(any(), eq(classified), any());
    }

    @Test
    void classifiesTheFilesOneAtATime_AC_007_2_BUG_355() throws IOException {
        var running = new AtomicInteger();
        var mostAtOnce = new AtomicInteger();
        when(llm.chat(any(), any())).thenAnswer(call -> {
            mostAtOnce.accumulateAndGet(running.incrementAndGet(), Math::max);
            Thread.sleep(50);
            running.decrementAndGet();
            return "{\"documentType\":\"GUIDE\"}";
        });
        var result = service.extract(
                user,
                space,
                List.of(file("guide.pdf", "one.pdf"), file("guide.pdf", "two.pdf"), file("guide.docx", "three.docx")));
        assertThat(result).extracting(WikiUploadPreview::documentType).containsOnly(WikiDocumentType.GUIDE);
        assertThat(mostAtOnce).hasValue(1);
    }

    @ParameterizedTest
    @MethodSource("refusedSelections")
    void refusesTheFileSelectionBeforeAnyStore_AC_004_3_AC_004_4_AC_004_10_AC_004_11(
            boolean publish, List<MultipartFile> files, String code, String field) {
        assertCode(() -> invoke(publish, files), code, field);
        assertThat(storage.files).isEmpty();
        verifyNoInteractions(documents, audit, jobs);
    }

    private static Stream<Arguments> refusedSelections() throws IOException {
        var eleven = Collections.<MultipartFile>nCopies(11, file("guide.pdf", "guide.pdf"));
        var fake = List.<MultipartFile>of(file("fake.pdf", "fake.pdf"));
        return Stream.of(false, true)
                .flatMap(publish -> Stream.of(
                        Arguments.of(publish, null, "MSG01", "files"),
                        Arguments.of(publish, List.of(), "MSG01", "files"),
                        Arguments.of(publish, eleven, "MSG88", null),
                        Arguments.of(publish, fake, "MSG89", null),
                        Arguments.of(publish, List.of(unreadable("notes.txt")), "MSG89", null),
                        Arguments.of(publish, List.of(unreadable(null)), "MSG89", null)));
    }

    @ParameterizedTest
    @MethodSource("oversizedFiles")
    void refusesOversizedFilesBeforeAnyStore_AC_004_5_AC_004_10_AC_004_11(boolean publish, MultipartFile large) {
        assertThatThrownBy(() -> invoke(publish, List.of(large))).isInstanceOf(MaxUploadSizeExceededException.class);
        assertThat(storage.files).isEmpty();
        verifyNoInteractions(documents, audit, jobs);
    }

    private static Stream<Arguments> oversizedFiles() throws IOException {
        byte[] bytes = new byte[10 * 1024 * 1024 + 1];
        var declared = new MockMultipartFile("files", "large.pdf", "application/pdf", bytes);
        // A part whose declared size is small is still cut off by what it actually streams.
        var understated = mock(MultipartFile.class);
        when(understated.getOriginalFilename()).thenReturn("large.pdf");
        when(understated.getInputStream()).thenAnswer(call -> new ByteArrayInputStream(bytes));
        return Stream.of(
                Arguments.of(false, declared),
                Arguments.of(true, declared),
                Arguments.of(false, understated),
                Arguments.of(true, understated));
    }

    @ParameterizedTest
    @ValueSource(strings = {"broken.pdf", "broken.DOCX"})
    void treatsMultipartReadFailureAsUnreadable_AC_004_2_AC_004_9_BUG_270(String name) {
        var broken = unreadable(name);
        var result = service.extract(user, space, List.of(broken));
        assertThat(result.getFirst().result()).isEqualTo("UNREADABLE");
        assertThat(result.getFirst().excerpt()).isEmpty();
        assertThat(result.getFirst().wordCount()).isZero();
        assertCode(() -> publish(List.of(broken), metadata("Guide")), "MSG90", null);
        assertThat(storage.files).isEmpty();
    }

    @Test
    void acceptsTenFilesAtExactlyTenMegabytes_AC_004_1_AC_004_3_AC_004_5() {
        byte[] bytes = new byte[10 * 1024 * 1024];
        System.arraycopy("%PDF-".getBytes(), 0, bytes, 0, 5);
        TextExtractor parser = mock(TextExtractor.class);
        when(parser.extract(any(), any())).thenReturn("word ".repeat(100));
        var boundary = service(parser, provider(FileStorage.class, storage), jobProvider(), none(), none());
        var file = new MockMultipartFile("files", "large.pdf", "application/pdf", bytes);
        assertThat(boundary.extract(user, space, Collections.nCopies(10, file)))
                .hasSize(10)
                .allSatisfy(row -> {
                    assertThat(row.result()).isEqualTo("READY");
                    assertThat(row.excerpt()).isEqualTo("word ".repeat(60));
                    assertThat(row.wordCount()).isEqualTo(100);
                });
        assertThat(storage.files).isEmpty();
    }

    @ParameterizedTest
    @MethodSource("refusedPublications")
    void refusesConflictingTitlesUnreadableFilesAndForeignFolders_AC_004_8_AC_004_9_AC_004_11(
            Consumer<WikiUploadServiceImplTest> arrange,
            List<MultipartFile> files,
            WikiPublishMetadata metadata,
            String code,
            String field) {
        arrange.accept(this);
        assertCode(() -> publish(files, metadata), code, field);
        assertThat(storage.files).isEmpty();
        verifyNoInteractions(audit, jobs);
    }

    private static Stream<Arguments> refusedPublications() throws IOException {
        Consumer<WikiUploadServiceImplTest> nothing = t -> {};
        Consumer<WikiUploadServiceImplTest> titleExists =
                t -> when(t.documents.existsBySpaceIdAndFolderIdAndStatusAndTitleIgnoreCase(
                                1L, null, WikiDocument.Status.PUBLISHED, "Guide"))
                        .thenReturn(true);
        Consumer<WikiUploadServiceImplTest> titleRace =
                t -> doThrow(integrityFailure("uq_wiki_document_published_title"))
                        .when(t.documents)
                        .saveAndFlush(any());
        Consumer<WikiUploadServiceImplTest> foreignFolder = t -> when(t.folders.findById(FOLDER))
                .thenReturn(Optional.of(new Folder(2, null, "Other", (short) 1, t.user, Instant.EPOCH)));
        var one = List.<MultipartFile>of(file("guide.pdf", "guide.pdf"));
        var two = List.<MultipartFile>of(file("guide.pdf", "first.pdf"), file("guide.docx", "second.docx"));
        var intoFolder = new WikiPublishMetadata(FOLDER, List.of(row("Guide")));
        return Stream.of(
                Arguments.of(titleExists, one, metadata("Guide"), "MSG84", "documents[0].title"),
                Arguments.of(titleRace, one, metadata("Guide"), "MSG84", "documents[0].title"),
                Arguments.of(
                        nothing,
                        two,
                        new WikiPublishMetadata(null, List.of(row("Guide"), row(" GUIDE "))),
                        "MSG84",
                        "documents[1].title"),
                Arguments.of(
                        nothing, List.of(file("encrypted.pdf", "encrypted.pdf")), metadata("Secret"), "MSG90", null),
                Arguments.of(nothing, one, intoFolder, "MSG04", null),
                Arguments.of(foreignFolder, one, intoFolder, "MSG04", null));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void publishesOriginalTextOwnerVisibilityAndPendingIndexWithAudit_AC_004_6_AC_004_12_AC_004_13(boolean inFolder)
            throws IOException {
        UUID folder = inFolder ? FOLDER : null;
        when(folders.findById(FOLDER))
                .thenReturn(Optional.of(new Folder(1, null, "Own", (short) 1, user, Instant.EPOCH)));
        doAnswer(call -> {
                    assertThat(TransactionSynchronizationManager.isActualTransactionActive())
                            .isTrue();
                    return null;
                })
                .when(audit)
                .record(any(), any(), any(), any());
        doAnswer(call -> {
                    assertThat(transactions.committed).isTrue();
                    return UUID.randomUUID();
                })
                .when(jobs)
                .enqueueFromRequest(eq("wiki-index"), any());
        var result = publish(
                List.of(file("guide.pdf", "guide.pdf")), new WikiPublishMetadata(folder, List.of(row("  Guide  "))));
        assertThat(result).hasSize(1);
        assertThat(result.getFirst().title()).isEqualTo("Guide");
        var captor = org.mockito.ArgumentCaptor.forClass(WikiDocument.class);
        verify(documents).saveAndFlush(captor.capture());
        WikiDocument document = captor.getValue();
        assertThat(document.getOwnerId()).isEqualTo(user);
        assertThat(document.getContent()).contains("Wiki guide");
        assertThat(document.getWordCount()).isEqualTo(5);
        assertThat(document.getVisibility()).isEqualTo(Visibility.DEPARTMENT);
        assertThat(document.getStatus()).isEqualTo(WikiDocument.Status.PUBLISHED);
        assertThat(document.getIndexStatus()).isEqualTo(WikiDocument.IndexStatus.PENDING);
        assertThat(document.getFolderId()).isEqualTo(folder);
        assertThat(document.getContentType()).isEqualTo("application/pdf");
        assertThat(storage.files.get(document.getFileKey()))
                .isEqualTo(file("guide.pdf", "guide.pdf").getBytes());
        verify(audit)
                .record(
                        eq(AuditAction.PUBLISH),
                        eq("WIKI_DOCUMENT"),
                        eq(document.getId()),
                        argThat(details -> details.size() == 6
                                && details.get("operation").equals("UPLOAD")
                                && details.get("title").equals("Guide")
                                && details.get("spaceId").equals(space)
                                && details.containsKey("folderId")
                                && details.get("documentType").equals("GUIDE")
                                && details.get("visibility").equals("DEPARTMENT")));
        verify(jobs).enqueueFromRequest("wiki-index", document.getId());
    }

    @Test
    void anEnqueueFailureAfterCommitStillReturnsEveryPublishedDocument_BUG_295() throws IOException {
        when(jobs.enqueueFromRequest(eq("wiki-index"), any()))
                .thenThrow(new IllegalStateException("JobRunr down"))
                .thenReturn(UUID.randomUUID());
        var result = publish(
                List.of(file("guide.pdf", "a.pdf"), file("guide.pdf", "b.pdf")),
                new WikiPublishMetadata(null, List.of(row("A"), row("B"))));
        assertThat(result).extracting(WikiDocumentRef::title).containsExactly("A", "B");
        verify(jobs, times(2)).enqueueFromRequest(eq("wiki-index"), any());
        assertThat(storage.files).hasSize(2);
    }

    @Test
    void extractHoldsNoTransactionWhileParsingFiles_BUG_294() throws NoSuchMethodException {
        assertThat(WikiUploadServiceImpl.class
                        .getMethod("extract", UUID.class, UUID.class, List.class)
                        .isAnnotationPresent(org.springframework.transaction.annotation.Transactional.class))
                .isFalse();
    }

    @ParameterizedTest
    @MethodSource("invalidMetadata")
    void refusesInvalidMetadataWithoutWrites_AC_004_7_AC_004_10_AC_004_11_BUG_272(
            String metadata, String code, String field) throws IOException {
        assertCode(() -> service.publish(user, space, List.of(file("guide.pdf", "guide.pdf")), metadata), code, field);
        assertThat(storage.files).isEmpty();
        verify(documents, never()).saveAndFlush(any());
        verifyNoInteractions(audit, jobs);
    }

    private static Stream<Arguments> invalidMetadata() {
        String typed = "\"visibility\":\"DEPARTMENT\",\"documentType\":\"GUIDE\"}]}";
        String titled = "{\"documents\":[{\"title\":\"";
        return Stream.concat(
                Stream.of(
                                null,
                                "",
                                " ",
                                "null",
                                "{",
                                "{}",
                                "{\"documents\":[]}",
                                "{\"documents\":[null]}",
                                "{\"documents\":[{\"title\":\"Guide\",\"visibility\":\"PUBLIC\"}]}")
                        .map(json -> Arguments.of(json, "MSG01", "metadata")),
                Stream.of(
                        Arguments.of(titled + "\"," + typed, "MSG01", "documents[0].title"),
                        Arguments.of(titled + " \"," + typed, "MSG01", "documents[0].title"),
                        Arguments.of(titled + "\u2003\"," + typed, "MSG01", "documents[0].title"),
                        Arguments.of("{\"documents\":[{" + typed, "MSG01", "documents[0].title"),
                        Arguments.of(titled + "a".repeat(201) + "\"," + typed, "MSG02", "documents[0].title"),
                        Arguments.of(
                                titled + "Guide\",\"documentType\":\"GUIDE\"}]}", "MSG01", "documents[0].visibility")));
    }

    @ParameterizedTest
    @CsvSource({
        "'', MSG01", "' , \"documentType\": null', MSG01",
        "' , \"documentType\": \"\"', MSG01", "' , \"documentType\": \"guide\"', MSG06",
        "' , \"documentType\": 1', MSG06", "' , \"documentType\": {}', MSG06"
    })
    void rejectsMissingOrInvalidTypeOnItsOwnField_AC_004_10(String typeField, String code) throws IOException {
        List<MultipartFile> files = List.of(file("guide.pdf", "guide.pdf"), file("guide.pdf", "second.pdf"));
        String metadata = """
                {"documents":[{"title":"First","visibility":"DEPARTMENT","documentType":"POLICY"},
                              {"title":"Second","visibility":"DEPARTMENT"%s}]}
                """.formatted(typeField);
        assertCode(() -> service.publish(user, space, files, metadata), code, "documents[1].documentType");
        assertThat(storage.files).isEmpty();
        verifyNoInteractions(documents, audit, jobs);
    }

    @ParameterizedTest
    @MethodSource("failedPublications")
    void removesStoredFilesUnlessTheRowsWereCommitted_AC_004_11_AC_004_13(
            Consumer<WikiUploadServiceImplTest> arrange,
            Class<? extends Throwable> failure,
            int saved,
            int audited,
            boolean rolledBack,
            int filesLeft,
            int queued)
            throws IOException {
        arrange.accept(this);
        var files = List.<MultipartFile>of(file("guide.pdf", "one.pdf"), file("guide.docx", "two.docx"));
        var metadata = new WikiPublishMetadata(null, List.of(row("One"), row("Two")));

        assertThatThrownBy(() -> publish(files, metadata)).isInstanceOf(failure);

        assertThat(storage.files).hasSize(filesLeft);
        assertThat(transactions.rolledBack).isEqualTo(rolledBack);
        verify(documents, times(saved)).saveAndFlush(any());
        verify(audit, times(audited)).record(any(), any(), any(), any());
        verify(jobs, times(queued)).enqueueFromRequest(any(), any());
    }

    private static Stream<Arguments> failedPublications() {
        Consumer<WikiUploadServiceImplTest> storeFails = t -> t.storage.failOnStore = 2;
        Consumer<WikiUploadServiceImplTest> databaseDown = t -> doThrow(new IllegalStateException("Database down"))
                .when(t.documents)
                .saveAndFlush(any());
        Consumer<WikiUploadServiceImplTest> otherConstraint = t ->
                doThrow(integrityFailure("unrelated_key")).when(t.documents).saveAndFlush(any());
        Consumer<WikiUploadServiceImplTest> noConstraint = t -> doThrow(new DataIntegrityViolationException("other"))
                .when(t.documents)
                .saveAndFlush(any());
        Consumer<WikiUploadServiceImplTest> commitFails = t -> t.transactions.failCommit = true;
        Consumer<WikiUploadServiceImplTest> cleanupFailsToo = t -> {
            t.transactions.failCommit = true;
            t.deleteFails = true;
        };
        Consumer<WikiUploadServiceImplTest> failsAfterCommit = t -> t.transactions.failAfterCommit = true;
        return Stream.of(
                Arguments.of(storeFails, IllegalStateException.class, 0, 0, false, 0, 0),
                Arguments.of(databaseDown, IllegalStateException.class, 1, 0, true, 0, 0),
                Arguments.of(otherConstraint, DataIntegrityViolationException.class, 1, 0, true, 0, 0),
                Arguments.of(noConstraint, DataIntegrityViolationException.class, 1, 0, true, 0, 0),
                Arguments.of(commitFails, IllegalStateException.class, 2, 2, true, 0, 0),
                Arguments.of(cleanupFailsToo, IllegalStateException.class, 2, 2, true, 2, 0),
                Arguments.of(failsAfterCommit, IllegalStateException.class, 2, 2, false, 2, 2));
    }

    @ParameterizedTest
    @CsvSource({
        "false, false, org.springframework.security.access.AccessDeniedException",
        "true, true, vn.tsolve.common.exception.BusinessRuleException"
    })
    void deniesOtherUsersAndLinkedSpacesBeforeReadingOrWritingFiles_AC_004_17(
            boolean manages, boolean linked, Class<? extends RuntimeException> refusal) throws IOException {
        when(access.managesSpace(user, 1L)).thenReturn(manages);
        when(access.isConfluenceLinked(1L)).thenReturn(linked);
        var files = List.<MultipartFile>of(file("guide.pdf", "guide.pdf"));
        assertThatThrownBy(() -> service.extract(user, space, files)).isInstanceOf(refusal);
        assertThatThrownBy(() -> publish(files, metadata("Guide"))).isInstanceOf(refusal);
        assertThat(storage.files).isEmpty();
        verifyNoInteractions(documents, audit, jobs);
    }

    @ParameterizedTest
    @CsvSource({
        "false, false, org.springframework.security.access.AccessDeniedException, MSG08",
        "true, true, vn.tsolve.common.exception.BusinessRuleException, MSG06"
    })
    void rechecksAccessUnderTheSpaceLockAndRemovesTheStoredFiles_AC_004_11_AC_004_17(
            boolean stillManages, boolean linkedSince, Class<? extends RuntimeException> refusal, String message)
            throws IOException {
        when(access.managesSpace(user, 1L)).thenReturn(true, stillManages);
        when(access.isConfluenceLinked(1L)).thenReturn(false, linkedSince);

        assertThatThrownBy(() -> publish(List.of(file("guide.pdf", "guide.pdf")), metadata("Guide")))
                .isInstanceOf(refusal)
                .hasMessageContaining(message);

        assertThat(storage.files).isEmpty();
        verify(documents, never()).saveAndFlush(any());
        verifyNoInteractions(audit, jobs);
    }

    @Test
    void streamsOnlyViewableOriginalAndClosesOnSuccessOrClientFailure_AC_002_12() throws IOException {
        UUID id = UUID.randomUUID();
        var document = stored(storage, id);
        var download = service.download(user, id);
        var output = new ByteArrayOutputStream();
        download.content().writeTo(output);
        assertThat(output.toByteArray()).isEqualTo(storage.files.get(document.getFileKey()));
        assertThat(download.fileName()).isEqualTo("guide.pdf");
        assertThat(storage.closedReads).isEqualTo(1);
        assertThatThrownBy(() -> download.content().writeTo(disconnected())).isInstanceOf(IOException.class);
        assertThat(storage.closedReads).isEqualTo(2);
    }

    @ParameterizedTest
    @CsvSource({"false, UPLOAD", "true, CONFLUENCE"})
    void hidesDownloadsThatAreNotViewableOrHaveNoOriginal_AC_002_12_AC_009_18(boolean viewable, String source)
            throws IOException {
        UUID id = UUID.randomUUID();
        var document = stored(storage, id);
        ReflectionTestUtils.setField(document, "source", vn.tsolve.wiki.entity.WikiDocumentSource.valueOf(source));
        when(access.findAvailableDocuments(user, List.of(id))).thenReturn(viewable ? Set.of(id) : Set.of());

        assertCode(() -> service.download(user, id), "MSG110", null);
    }

    @Test
    @DisplayName("AC-002.12 the download body written on another thread reads the file in the request's Workspace")
    void theDownloadBodyOnAnotherThreadReadsInTheRequestsWorkspace_AC_002_12() throws Exception {
        UUID workspace = UUID.randomUUID();
        var holder = new ThreadLocalTenantContext(Set.of(workspace)::contains);
        var readAt = new AtomicReference<Optional<UUID>>();
        var recording = new InMemoryFileStorage() {
            @Override
            public InputStream read(String key) {
                readAt.set(holder.currentWorkspaceId());
                return super.read(key);
            }
        };
        UUID id = UUID.randomUUID();
        var document = stored(recording, id);
        var requestScoped = service(
                new TextExtractor(new TextCleaner()),
                provider(FileStorage.class, recording),
                jobProvider(),
                none(),
                provider(TenantContext.class, holder));

        var output = new ByteArrayOutputStream();
        var failure = new AtomicReference<Throwable>();
        var clientFailure = new AtomicReference<Throwable>();
        var unboundAfter = new AtomicReference<Optional<UUID>>();
        holder.runIn(workspace, () -> {
            var download = requestScoped.download(user, id);
            Thread writer = new Thread(() -> {
                try {
                    download.content().writeTo(output);
                } catch (Throwable error) {
                    failure.set(error);
                }
                unboundAfter.set(holder.currentWorkspaceId());
                try {
                    download.content().writeTo(disconnected());
                } catch (Throwable error) {
                    clientFailure.set(error);
                }
            });
            writer.start();
            try {
                writer.join(5000);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
        });

        assertThat(failure.get()).isNull();
        assertThat(clientFailure.get()).isExactlyInstanceOf(IOException.class).hasMessage("Disconnected");
        assertThat(readAt.get()).contains(workspace);
        assertThat(output.toByteArray()).isEqualTo(recording.files.get(document.getFileKey()));
        assertThat(unboundAfter.get()).isEmpty();
        assertThat(holder.currentWorkspaceId()).isEmpty();
    }

    @Test
    void publishAnswers503WithMsg06WhenNoFileStorageIsConfigured_BUG_296() throws IOException {
        var unconfigured = service(new TextExtractor(new TextCleaner()), none(), jobProvider(), none(), none());
        String metadata = new ObjectMapper().writeValueAsString(metadata("Guide"));
        var files = List.<MultipartFile>of(file("guide.pdf", "guide.pdf"));
        assertThatThrownBy(() -> unconfigured.publish(user, space, files, metadata))
                .isInstanceOfSatisfying(WikiStorageUnavailableException.class, error -> assertThat(error.getCode())
                        .isEqualTo("MSG06"));
        verifyNoInteractions(audit, jobs);
    }

    @Test
    void publishWithoutAWorkerStillReturnsThePendingDocuments_BUG_296() throws IOException {
        var noWorker = service(
                new TextExtractor(new TextCleaner()), provider(FileStorage.class, storage), none(), none(), none());
        var result = noWorker.publish(
                user,
                space,
                List.of(file("guide.pdf", "guide.pdf")),
                new ObjectMapper().writeValueAsString(metadata("Guide")));
        assertThat(result).extracting(WikiDocumentRef::title).containsExactly("Guide");
    }

    @Test
    void publishQueuesTheIndexForTheWorkerProcessFromTheWebProcess_BUG_360() throws IOException {
        WebJobQueue webJobs = mock(WebJobQueue.class);
        var web = service(
                new TextExtractor(new TextCleaner()),
                provider(FileStorage.class, storage),
                none(),
                provider(WebJobQueue.class, webJobs),
                none());
        web.publish(
                user,
                space,
                List.of(file("guide.pdf", "guide.pdf")),
                new ObjectMapper().writeValueAsString(metadata("Guide")));
        var captor = org.mockito.ArgumentCaptor.forClass(WikiDocument.class);
        verify(documents).saveAndFlush(captor.capture());
        verify(webJobs).enqueue("wiki-index", captor.getValue().getId());
    }

    private WikiUploadServiceImpl service(
            TextExtractor extractor,
            ObjectProvider<FileStorage> files,
            ObjectProvider<TenantJobService> worker,
            ObjectProvider<WebJobQueue> web,
            ObjectProvider<TenantContext> tenant) {
        return new WikiUploadServiceImpl(
                documents,
                folders,
                access,
                spaces,
                extractor,
                classifier,
                files,
                audit,
                worker,
                web,
                transactions,
                tenant,
                Mappers.getMapper(WikiDocumentMapper.class),
                new ObjectMapper());
    }

    private ObjectProvider<TenantJobService> jobProvider() {
        return provider(TenantJobService.class, jobs);
    }

    private static <T> ObjectProvider<T> none() {
        @SuppressWarnings("unchecked")
        ObjectProvider<T> empty = mock(ObjectProvider.class);
        return empty;
    }

    private static <T> ObjectProvider<T> provider(Class<T> type, T bean) {
        var factory = new StaticListableBeanFactory();
        factory.addBean("bean", bean);
        return factory.getBeanProvider(type);
    }

    /** A published upload the user may view, with its bytes in {@code target}. */
    private WikiDocument stored(InMemoryFileStorage target, UUID id) throws IOException {
        var file = target.store(file("guide.pdf", "guide.pdf").getInputStream());
        var document = new WikiDocument(
                1,
                null,
                "Guide",
                Visibility.DEPARTMENT,
                WikiDocumentType.OTHER,
                "text",
                file.key(),
                "guide.pdf",
                file.sizeBytes(),
                "application/pdf",
                1,
                user,
                Instant.now());
        when(access.findAvailableDocuments(user, List.of(id))).thenReturn(Set.of(id));
        when(documents.findById(id)).thenReturn(Optional.of(document));
        return document;
    }

    private static OutputStream disconnected() {
        return new OutputStream() {
            @Override
            public void write(int value) throws IOException {
                throw new IOException("Disconnected");
            }
        };
    }

    private static DataIntegrityViolationException integrityFailure(String constraint) {
        return new DataIntegrityViolationException(
                "duplicate", new ConstraintViolationException("duplicate", new java.sql.SQLException(), constraint));
    }

    private static MultipartFile unreadable(String name) {
        var broken = mock(MultipartFile.class);
        lenient().when(broken.getOriginalFilename()).thenReturn(name);
        try {
            when(broken.getInputStream()).thenThrow(new IOException("Cannot read"));
        } catch (IOException impossible) {
            throw new AssertionError(impossible);
        }
        return broken;
    }

    private List<WikiDocumentRef> publish(List<MultipartFile> files, WikiPublishMetadata metadata) {
        try {
            return service.publish(user, space, files, new ObjectMapper().writeValueAsString(metadata));
        } catch (JsonProcessingException error) {
            throw new IllegalArgumentException(error);
        }
    }

    private void invoke(boolean publish, List<MultipartFile> files) {
        if (publish) publish(files, metadata("Guide"));
        else service.extract(user, space, files);
    }

    private static WikiPublishMetadata metadata(String title) {
        return new WikiPublishMetadata(null, List.of(row(title)));
    }

    private static WikiPublishMetadata.Document row(String title) {
        return new WikiPublishMetadata.Document(title, Visibility.DEPARTMENT, TextNode.valueOf("GUIDE"));
    }

    private static MockMultipartFile file(String fixture, String name) throws IOException {
        try (var input = WikiUploadServiceImplTest.class.getResourceAsStream("/wiki/" + fixture)) {
            return new MockMultipartFile("files", name, "application/octet-stream", input.readAllBytes());
        }
    }

    private MockMultipartFile docx(String text) throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (var document = new XWPFDocument()) {
            document.createParagraph().createRun().setText(text);
            document.write(bytes);
        }
        return new MockMultipartFile("files", "guide.docx", "application/octet-stream", bytes.toByteArray());
    }

    private void assertCode(org.assertj.core.api.ThrowableAssert.ThrowingCallable call, String code, String field) {
        assertThatThrownBy(call).isInstanceOfSatisfying(CodedException.class, error -> {
            assertThat(error.getCode()).isEqualTo(code);
            assertThat(error.getField()).isEqualTo(field);
        });
    }

    private static class TestTransactions extends AbstractPlatformTransactionManager {
        boolean committed;
        boolean rolledBack;
        boolean failCommit;
        boolean failAfterCommit;

        @Override
        protected Object doGetTransaction() {
            return new Object();
        }

        @Override
        protected void doBegin(Object transaction, TransactionDefinition definition) {}

        @Override
        protected void doCommit(DefaultTransactionStatus status) {
            if (failCommit) throw new IllegalStateException("Commit failed");
            committed = true;
        }

        @Override
        protected void doRollback(DefaultTransactionStatus status) {
            rolledBack = true;
        }

        @Override
        protected void doCleanupAfterCompletion(Object transaction) {
            if (failAfterCommit) throw new IllegalStateException("Connection release failed");
        }
    }
}
