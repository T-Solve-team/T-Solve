package vn.tsolve.wiki.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import vn.tsolve.ai.client.EmbeddingClient;
import vn.tsolve.ai.exception.AiUnavailableException;
import vn.tsolve.platform.service.FileStorage;
import vn.tsolve.wiki.entity.WikiDocument;
import vn.tsolve.wiki.entity.WikiDocument.IndexStatus;
import vn.tsolve.wiki.entity.WikiDocument.Status;
import vn.tsolve.wiki.entity.WikiDocumentType;
import vn.tsolve.wiki.repository.WikiChunkRepository;
import vn.tsolve.wiki.repository.WikiDocumentRepository;
import vn.tsolve.wiki.service.DoclingClient;
import vn.tsolve.wiki.service.MarkdownStripper;
import vn.tsolve.wiki.service.PassageSplitter;
import vn.tsolve.wiki.service.TextCleaner;
import vn.tsolve.wiki.service.TypedChunker;

@ExtendWith(OutputCaptureExtension.class)
class WikiIndexJobHandlerTest {
    private final WikiDocumentRepository documents = mock(WikiDocumentRepository.class);
    private final WikiChunkRepository chunks = mock(WikiChunkRepository.class);
    private final EmbeddingClient embeddings = mock(EmbeddingClient.class);
    private final FileStorage storage = mock(FileStorage.class);
    private final DoclingClient docling = mock(DoclingClient.class);
    private final Transactions transactions = new Transactions();
    private final UUID id = UUID.randomUUID();
    private WikiIndexJobHandler handler;

    @BeforeEach
    void setUp() {
        var beans = new org.springframework.beans.factory.support.StaticListableBeanFactory(
                java.util.Map.of("storage", storage));
        handler = new WikiIndexJobHandler(
                documents,
                chunks,
                new PassageSplitter(),
                new TypedChunker(new MarkdownStripper()),
                new TextCleaner(),
                docling,
                beans.getBeanProvider(FileStorage.class),
                embeddings,
                transactions,
                "bge-m3");
    }

    @Test
    void usesOnlyBatchEmbeddingsForIndexing_AC_009_8_BUG_656() {
        published("Guide content");
        var passages = List.of(plainPassage("Guide content"));
        when(embeddings.embedInBatch(passages)).thenReturn(List.of(vector(1)));

        handler.execute(id);

        verify(embeddings).embedInBatch(passages);
        verify(embeddings, times(0)).embed(anyList());
        verify(documents).updateIndexStatus(id, IndexStatus.INDEXED);
    }

    @Test
    void embedsFirstTwoHundredPassagesInBatchesOfSixteenBeforeWriting_AC_004_14() {
        assertThat(handler.handlerType()).isEqualTo("wiki-index");
        List<String> passages = IntStream.range(0, 201)
                .mapToObj(i -> "passage-%03d ".formatted(i) + "x".repeat(980))
                .toList();
        published(String.join("\n\n", passages));
        AtomicInteger embedded = new AtomicInteger();
        List<Integer> batchSizes = new ArrayList<>();
        when(embeddings.embedInBatch(anyList())).thenAnswer(call -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive())
                    .isFalse();
            List<String> batch = call.getArgument(0);
            batchSizes.add(batch.size());
            assertThat(batch)
                    .containsExactlyElementsOf(passages.subList(embedded.get(), embedded.get() + batch.size()).stream()
                            .map(WikiIndexJobHandlerTest::plainPassage)
                            .toList());
            return batch.stream()
                    .map(text -> vector(embedded.getAndIncrement() + 1))
                    .toList();
        });
        doAnswer(call -> {
                    assertThat(embedded).hasValue(200);
                    assertWriteTransaction();
                    return null;
                })
                .when(chunks)
                .deleteByDocumentId(id);
        doAnswer(call -> {
                    assertWriteTransaction();
                    return null;
                })
                .when(chunks)
                .insert(any(), anyInt(), any(), any(), any());

        handler.execute(id);

        assertThat(batchSizes).containsExactly(16, 16, 16, 16, 16, 16, 16, 16, 16, 16, 16, 16, 8);
        for (int i = 0; i < 200; i++) {
            verify(chunks).insert(id, i, plainPassage(passages.get(i)), Arrays.toString(vector(i + 1)), "bge-m3");
        }
        var order = org.mockito.Mockito.inOrder(chunks, documents);
        order.verify(chunks).deleteByDocumentId(id);
        order.verify(chunks, times(200)).insert(eq(id), anyInt(), any(), any(), eq("bge-m3"));
        order.verify(documents).updateIndexStatus(id, IndexStatus.INDEXED);
        assertThat(transactions.writesCommitted).isEqualTo(1);
    }

    @Test
    void fallsBackWithoutStorageCallWhenDoclingIsUnsetAndLogsOnlyIdAndCause_AC_007_8(CapturedOutput output) {
        WikiDocument document = document("Private text");
        ReflectionTestUtils.setField(document, "documentType", WikiDocumentType.GUIDE);
        when(documents.findById(id)).thenReturn(Optional.of(document));
        when(documents.findForIndexing(id)).thenReturn(Optional.of(document));
        when(docling.convert(any(), eq("application/pdf")))
                .thenAnswer(call -> new DoclingClient("", "120s").convert(call.getArgument(0), call.getArgument(1)));
        when(embeddings.embedInBatch(List.of("[guide] Guide\nPrivate text"))).thenReturn(List.of(vector(1)));

        handler.execute(id);

        verifyNoInteractions(storage);
        verify(chunks).insert(id, 0, "[guide] Guide\nPrivate text", Arrays.toString(vector(1)), "bge-m3");
        verify(documents).updateIndexStatus(id, IndexStatus.INDEXED);
        assertThat(output)
                .contains("document=" + id, "cause=IllegalStateException")
                .doesNotContain("Private text", "wiki/file");
    }

    @ParameterizedTest
    @MethodSource("typedMarkdown")
    void cleansMarkdownAndStripsHeadingsButKeepsTheDocumentTitle_AC_008_5_AC_008_7(
            WikiDocumentType type, String title, String markdown, List<String> expected) {
        typed(type, title, markdown);

        assertThat(embedAndCapture()).containsExactlyElementsOf(expected);
    }

    private static Stream<Arguments> typedMarkdown() {
        String title = "**Literal title**\nwith_markdown";
        return Stream.of(
                Arguments.of(
                        WikiDocumentType.FAQ,
                        "Guide",
                        """
                        Contents . . . . 14
                        Q\u200b: First question?
                        Contact infor-
                        mation is here.
                        Q\u200b: Second question?
                        Re\u0301sume\u0301 details follow.""",
                        List.of(
                                "[faq] Guide\nQ: First question?\nContact information is here.",
                                "[faq] Guide\nQ: Second question?\nRésumé details follow.")),
                Arguments.of(
                        WikiDocumentType.GUIDE,
                        title,
                        "# **First section**\n## [Second](https://example.test)\n**Typed body text**",
                        List.of("[guide] " + title + " > First section > Second\nTyped body text")));
    }

    @Test
    void keepsIndentedCodeOutOfHeadingPaths_BUG_428_AC_008_5() {
        typed(WikiDocumentType.GUIDE, "Guide", "# Instructions\nFollow these steps.\n    # step\nContinue here.");

        assertThat(embedAndCapture())
                .containsExactly("[guide] Guide > Instructions\nFollow these steps.\n    # step\nContinue here.");
    }

    @Test
    void dropsTypedBodiesByUnicodeLengthAndCaseIndependentWhitespaceIgnoringEquality_AC_008_8() {
        typed(WikiDocumentType.GUIDE, "Guide", """
                # Long heading is not body text
                **abc 123 456**
                # First retained heading
                **Été ١٢٣ Việt**
                # Repeated under a separate heading
                éTÉ١٢٣\u2003VIỆT
                # Another passage
                Another useful body""");

        assertThat(embedAndCapture())
                .containsExactly(
                        "[guide] Guide > First retained heading\nÉté ١٢٣ Việt",
                        "[guide] Guide > Another passage\nAnother useful body");
    }

    @Test
    void capsTypedPassagesAfterDroppingDuplicatesAndNoise_AC_007_6() {
        String noise = "# Empty\n123\n".repeat(205);
        String distinct = IntStream.range(0, 201)
                .mapToObj(i -> "# Item " + i + "\nPassage body " + i)
                .collect(Collectors.joining("\n"));
        typed(
                WikiDocumentType.GUIDE,
                "Guide",
                "# First\nFirst retained\n# Duplicate\nFIRST RETAINED\n" + noise + distinct);

        assertThat(embedAndCapture())
                .containsExactlyElementsOf(java.util.stream.Stream.concat(
                                java.util.stream.Stream.of("[guide] Guide > First\nFirst retained"),
                                IntStream.range(0, 199)
                                        .mapToObj(i -> "[guide] Guide > Item " + i + "\nPassage body " + i))
                        .toList());
    }

    @Test
    void capsPlainPassagesAfterDroppingDuplicatesAndKeepsLiteralMarkdown_AC_004_14() {
        String repeat = ("x".repeat(1000) + "\n\n").repeat(202);
        List<String> distinct = IntStream.range(0, 200)
                .mapToObj(i -> "**Body %03d** ".formatted(i) + "z".repeat(982))
                .toList();
        published(repeat + String.join("\n\n", distinct));

        var embedded = embedAndCapture();
        assertThat(embedded).hasSize(200);
        assertThat(embedded.getFirst()).isEqualTo(plainPassage("x".repeat(1000)));
        assertThat(embedded.subList(1, 200))
                .containsExactlyElementsOf(distinct.subList(0, 199).stream()
                        .map(WikiIndexJobHandlerTest::plainPassage)
                        .toList());
    }

    @Test
    void fallsBackWhenMarkdownPassagesAllDropAndWarnsWithIdAndCause_AC_008_9(CapturedOutput output) {
        typed(WikiDocumentType.GUIDE, "Guide", "# Useful private heading\n![Private image](https://example.test)");

        assertThat(embedAndCapture()).containsExactly("[guide] Guide\nStored plain text");
        assertThat(output)
                .contains("WARN", "document=" + id, "cause=IllegalStateException")
                .doesNotContain("Useful private heading", "Private image", "Stored plain text");
    }

    @Test
    void repeatedDeliveryReplacesChunks_AC_004_14() {
        published("Guide content");
        when(embeddings.embedInBatch(List.of(plainPassage("Guide content")))).thenReturn(List.of(vector(1)));
        handler.execute(id);
        handler.execute(id);
        verify(chunks, times(2)).deleteByDocumentId(id);
        verify(chunks, times(2)).insert(id, 0, plainPassage("Guide content"), Arrays.toString(vector(1)), "bge-m3");
        verify(documents, times(2)).updateIndexStatus(id, IndexStatus.INDEXED);
    }

    @ParameterizedTest
    @MethodSource("embeddingFailures")
    void embeddingFailureKeepsNoNewPassagesAndRecordsFailure_AC_004_15(
            RuntimeException failure, boolean late, String reason, CapturedOutput output) {
        published(IntStream.range(0, 17)
                .mapToObj(i -> "private document " + i + " " + "x".repeat(980))
                .collect(Collectors.joining("\n\n")));
        when(embeddings.embedInBatch(anyList()))
                .thenAnswer(call -> {
                    if (late) {
                        List<String> batch = call.getArgument(0);
                        return batch.stream().map(text -> vector(1)).toList();
                    }
                    throw failure;
                })
                .thenThrow(failure);

        assertThatThrownBy(() -> handler.execute(id)).isSameAs(failure);

        verifyNoInteractions(chunks);
        verify(documents).markIndexFailed(id, reason);
        assertThat(transactions.writesCommitted).isEqualTo(1);
        assertThat(output).doesNotContain("private document", "private exception text");
    }

    private static Stream<Arguments> embeddingFailures() {
        return Stream.of(
                Arguments.of(new AiUnavailableException(), false, "The AI embedding service is unavailable."),
                Arguments.of(
                        new IllegalStateException("private exception text"),
                        true,
                        "The AI embedding service returned an invalid result."),
                Arguments.of(
                        new IllegalArgumentException("private exception text"),
                        false,
                        "An unexpected error stopped the embedding."));
    }

    @ParameterizedTest
    @MethodSource("unusableEmbeddings")
    void unusableEmbeddingIsAFailedRun_AC_004_15(List<float[]> answer) {
        published("Guide content");
        when(embeddings.embedInBatch(anyList())).thenReturn(answer);
        assertThatThrownBy(() -> handler.execute(id)).isInstanceOf(IllegalStateException.class);
        verifyNoInteractions(chunks);
        verify(documents).markIndexFailed(id, "The AI embedding service returned an invalid result.");
    }

    private static Stream<Arguments> unusableEmbeddings() {
        float[] notFinite = vector(1);
        notFinite[0] = Float.NaN;
        return Stream.of(
                Arguments.of(List.of()),
                Arguments.of(List.of(new float[3])),
                Arguments.of(Collections.singletonList(null)),
                Arguments.of(List.of(notFinite)),
                Arguments.of((Object) null));
    }

    @ParameterizedTest
    @CsvSource({"true, , false", "false, DELETED, false", "false, PUBLISHED, true"})
    void missingTrashedOrRestrictedDocumentChangesNothing_AC_004_16_AC_009_11(
            boolean missing, Status status, boolean restricted) {
        WikiDocument document = document("Guide");
        ReflectionTestUtils.setField(document, "status", status);
        document.markAccessUnmapped(restricted, Instant.EPOCH);
        when(documents.findById(id)).thenReturn(Optional.of(document).filter(found -> !missing));
        handler.execute(id);
        verify(documents).findById(id);
        verifyNoInteractions(embeddings, chunks);
        assertThat(transactions.writesCommitted).isZero();
        verify(documents, times(0)).updateIndexStatus(any(), any());
    }

    @ParameterizedTest
    @CsvSource({"DELETED, false, false", "DELETED, false, true", "PUBLISHED, true, false"})
    void documentTrashedOrRestrictedDuringEmbeddingIsUnchanged_AC_004_16_AC_009_11(
            Status status, boolean restricted, boolean embeddingFails) {
        published("Guide content");
        WikiDocument changed = document("Guide content");
        ReflectionTestUtils.setField(changed, "status", status);
        changed.markAccessUnmapped(restricted, Instant.EPOCH);
        doReturn(Optional.of(changed)).when(documents).findForIndexing(id);
        when(embeddings.embedInBatch(anyList())).thenAnswer(call -> {
            if (embeddingFails) throw new AiUnavailableException();
            return List.of(vector(1));
        });
        handler.execute(id);
        verify(embeddings).embedInBatch(anyList());
        verifyNoInteractions(chunks);
        verify(documents, times(0)).updateIndexStatus(any(), any());
        verify(documents, times(0)).markIndexFailed(any(), any());
    }

    @Test
    void storageFailureRollsBackAndPropagatesToTheWorker_AC_004_14() {
        published("Guide content");
        when(embeddings.embedInBatch(anyList())).thenReturn(List.of(vector(1)));
        doThrow(new IllegalStateException("storage unavailable"))
                .when(chunks)
                .insert(any(), anyInt(), any(), any(), any());
        assertThatThrownBy(() -> handler.execute(id)).isInstanceOf(IllegalStateException.class);
        assertThat(transactions.writesCommitted).isZero();
        assertThat(transactions.rollbacks).isEqualTo(1);
        verify(documents, times(0)).updateIndexStatus(any(), any());
    }

    private WikiDocument published(String content) {
        WikiDocument document = document(content);
        when(documents.findById(id)).thenAnswer(call -> {
            assertThat(TransactionSynchronizationManager.isCurrentTransactionReadOnly())
                    .isTrue();
            return Optional.of(document);
        });
        when(documents.findForIndexing(id)).thenAnswer(call -> {
            assertWriteTransaction();
            return Optional.of(document);
        });
        return document;
    }

    private void typed(WikiDocumentType type, String title, String markdown) {
        WikiDocument document = published("Stored plain text");
        ReflectionTestUtils.setField(document, "documentType", type);
        ReflectionTestUtils.setField(document, "title", title);
        when(docling.convert(any(), eq("application/pdf"))).thenReturn(markdown);
    }

    private List<String> embedAndCapture() {
        List<String> passages = new ArrayList<>();
        when(embeddings.embedInBatch(anyList())).thenAnswer(call -> {
            List<String> batch = call.getArgument(0);
            passages.addAll(batch);
            return batch.stream().map(text -> vector(1)).toList();
        });
        handler.execute(id);
        return passages;
    }

    private WikiDocument document(String content) {
        return new WikiDocument(
                1L,
                null,
                "Guide",
                WikiDocument.Visibility.COMPANY_WIDE,
                WikiDocumentType.OTHER,
                content,
                "wiki/file",
                "guide.pdf",
                42,
                "application/pdf",
                1,
                UUID.randomUUID(),
                Instant.now());
    }

    private static String plainPassage(String body) {
        return "[other] Guide\n" + body;
    }

    private static float[] vector(int value) {
        float[] vector = new float[EmbeddingClient.DIMENSIONS];
        vector[0] = value;
        return vector;
    }

    private static void assertWriteTransaction() {
        assertThat(TransactionSynchronizationManager.isActualTransactionActive())
                .isTrue();
        assertThat(TransactionSynchronizationManager.isCurrentTransactionReadOnly())
                .isFalse();
    }

    private static class Transactions extends AbstractPlatformTransactionManager {
        int writesCommitted;
        int rollbacks;

        @Override
        protected Object doGetTransaction() {
            return new Object();
        }

        @Override
        protected void doBegin(Object transaction, TransactionDefinition definition) {}

        @Override
        protected void doCommit(DefaultTransactionStatus status) {
            if (!status.isReadOnly()) writesCommitted++;
        }

        @Override
        protected void doRollback(DefaultTransactionStatus status) {
            rollbacks++;
        }
    }
}
