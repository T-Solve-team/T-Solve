package vn.tsolve.wiki.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import vn.tsolve.common.audit.AuditAction;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.tracker.dto.JiraAccount;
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
import vn.tsolve.wiki.service.TextCleaner;
import vn.tsolve.worker.service.TenantJobService;
import vn.tsolve.workspace.crypto.TokenCipher;

@ExtendWith(OutputCaptureExtension.class)
class WikiConfluenceSyncJobHandlerTest {
    private static final Instant OLD = Instant.parse("2026-12-01T00:00:00Z");
    private static final Instant NEW = Instant.parse("2026-12-02T00:00:00Z");
    private static final String SITE = "https://acme.atlassian.net";
    private static final String TOKEN = "secret-token";

    private final SpaceConfluenceLinkRepository links = mock(SpaceConfluenceLinkRepository.class);
    private final WikiDocumentRepository documents = mock(WikiDocumentRepository.class);
    private final FolderRepository folders = mock(FolderRepository.class);
    private final WikiChunkRepository chunks = mock(WikiChunkRepository.class);
    private final ConfluenceClient confluence = mock(ConfluenceClient.class);
    private final JiraServiceAccount jiraAccount = mock(JiraServiceAccount.class);
    private final WikiSystemAuditRepository audit = mock(WikiSystemAuditRepository.class);
    private final TenantJobService jobs = mock(TenantJobService.class);
    private final TokenCipher cipher = new TokenCipher(new MockEnvironment()
            .withProperty("tsolve.workspace.secret-key", Base64.getEncoder().encodeToString(new byte[32])));
    private final UUID workspace = UUID.randomUUID();
    private final UUID linkId = UUID.randomUUID();
    private final UUID publicSpace = UUID.randomUUID();
    private final ConfluenceClient.Account account = new ConfluenceClient.Account(SITE, "bot@acme.test", TOKEN);
    private final SpaceConfluenceLink link = new SpaceConfluenceLink(
            7L, "SUP", "bot@acme.test", cipher.encrypt(workspace, TOKEN), UUID.randomUUID(), OLD);
    private WikiConfluenceSyncJobHandler handler;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(link, "id", linkId);
        link.choosePages(true, Map.of(), OLD);
        TenantContext tenant = mock(TenantContext.class);
        lenient().when(tenant.requireWorkspaceId()).thenReturn(workspace);
        @SuppressWarnings("unchecked")
        ObjectProvider<TenantContext> tenants = mock(ObjectProvider.class);
        lenient().when(tenants.getObject()).thenReturn(tenant);
        @SuppressWarnings("unchecked")
        ObjectProvider<TenantJobService> jobProvider = mock(ObjectProvider.class);
        lenient().when(jobProvider.getObject()).thenReturn(jobs);
        PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
        when(transactions.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        handler = new WikiConfluenceSyncJobHandler(
                links,
                documents,
                folders,
                chunks,
                confluence,
                new ConfluenceStorageText(new TextCleaner()),
                jiraAccount,
                cipher,
                tenants,
                audit,
                jobProvider,
                transactions);
        when(links.start(eq(linkId), any())).thenReturn(1);
        when(links.findById(linkId)).thenReturn(Optional.of(link));
        when(links.lockById(linkId)).thenReturn(Optional.of(link));
        when(links.findSpacePublicId(7L)).thenReturn(publicSpace);
        when(jiraAccount.current()).thenReturn(Optional.of(new JiraAccount(SITE, "cloud", "jira-token")));
        when(documents.save(any())).thenAnswer(call -> {
            WikiDocument document = call.getArgument(0);
            ReflectionTestUtils.setField(document, "id", UUID.randomUUID());
            return document;
        });
        when(folders.save(any())).thenAnswer(call -> {
            Folder folder = call.getArgument(0);
            ReflectionTestUtils.setField(folder, "id", UUID.randomUUID());
            return folder;
        });
    }

    @Test
    void doesNothingWhenTheLinkCannotBeClaimed_AC_009_6() {
        when(links.start(eq(linkId), any())).thenReturn(0);

        assertThat(handler.handlerType()).isEqualTo("wiki-confluence-sync");
        handler.execute(linkId);

        verifyNoInteractions(confluence, documents, jobs, audit);
    }

    @Test
    void createsPagesAndIndexesOnlyThoseWithoutViewRestrictions_AC_009_7_AC_009_10_AC_009_11_AC_009_16() {
        pages(
                page("1", "t".repeat(201), "<p>Three small words</p>", List.of(new Content("page", "root", "root"))),
                page("2", "Own restriction", "<p></p>", List.of(new Content("page", "root", "root"))),
                page("3", "Under restriction", "<p>x</p>", List.of(new Content("folder", "hidden", "hidden"))));
        when(confluence.isViewRestricted(account, new Content("page", "2", "Own restriction")))
                .thenReturn(true);
        when(confluence.isViewRestricted(account, new Content("folder", "hidden", "hidden")))
                .thenReturn(true);

        handler.execute(linkId);

        var saved = ArgumentCaptor.forClass(WikiDocument.class);
        verify(documents, times(3)).save(saved.capture());
        assertThat(saved.getAllValues())
                .extracting(WikiDocument::getTitle, WikiDocument::getWordCount, WikiDocument::isAccessUnmapped)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("t".repeat(200), 3, false),
                        org.assertj.core.groups.Tuple.tuple("Own restriction", 0, true),
                        org.assertj.core.groups.Tuple.tuple("Under restriction", 1, true));
        verify(confluence).isViewRestricted(account, new Content("page", "root", "root"));
        verify(jobs).enqueue("wiki-index", saved.getAllValues().getFirst().getId());
        verify(jobs).enqueue(anyString(), any());
        assertThat(link.getLastSyncResult()).isEqualTo(SyncResult.SUCCEEDED);
        assertThat(link.getLastSyncErrorCode()).isNull();
        verifyAudit(3, 0, 0, 2);
    }

    @ParameterizedTest
    @CsvSource({
        // modified, moved, unmapped, restricted, updated, queued, dropped, newlyUnmapped
        "false, false, false, false, 0, 0, 0, 0",
        "true,  false, false, false, 1, 1, 0, 0",
        "false, true,  false, false, 1, 0, 0, 0",
        "false, false, false, true,  0, 0, 1, 1",
        "false, false, true,  false, 0, 1, 0, 0",
        "true,  false, true,  true,  1, 0, 0, 0"
    })
    void updatesAStoredPageByWhatChanged_AC_009_8_AC_009_10_AC_009_11(
            boolean modified,
            boolean moved,
            boolean unmapped,
            boolean restricted,
            int updated,
            int queued,
            int dropped,
            int newlyUnmapped) {
        var document = stored("1");
        if (moved) document.moveTo(UUID.randomUUID(), OLD);
        document.markAccessUnmapped(unmapped, OLD);
        pages(new Page("1", "New title", "u", modified ? NEW : OLD, "Editor", "<p>New text</p>", List.of()));
        when(confluence.isViewRestricted(account, new Content("page", "1", "New title")))
                .thenReturn(restricted);

        handler.execute(linkId);

        assertThat(document.getTitle()).isEqualTo(modified ? "New title" : "Old title");
        assertThat(document.getFolderId()).isNull();
        assertThat(document.isAccessUnmapped()).isEqualTo(restricted);
        verify(documents, never()).save(any());
        verify(chunks, times(dropped)).deleteByDocumentId(document.getId());
        verify(jobs, times(queued)).enqueue("wiki-index", document.getId());
        verifyAudit(0, updated, 0, newlyUnmapped);
    }

    @Test
    void deletesThePagesGoneFromConfluence_AC_009_9_AC_009_16() {
        var gone = stored("1");
        pages();

        handler.execute(linkId);

        verify(documents).deleteByIds(List.of(gone.getId()));
        verifyAudit(0, 0, 1, 0);
        verifyNoInteractions(jobs);
    }

    @Test
    void namesAContentWithoutATitleUntitled_AC_009_23() {
        pages(page("1", "Guide", "<p>x</p>", List.of(new Content("embed", "8", ""))));

        handler.execute(linkId);

        var saved = ArgumentCaptor.forClass(Folder.class);
        verify(folders).save(saved.capture());
        assertThat(saved.getValue().getName()).isEqualTo("Untitled");
    }

    @Test
    void writesNothingWhenTheSpaceWasUnlinkedWhileReading_AC_009_15() {
        pages(page("1", "Guide", "<p>x</p>", List.of()));
        when(links.lockById(linkId)).thenReturn(Optional.empty());

        handler.execute(linkId);

        verifyNoInteractions(documents, chunks, jobs, audit);
    }

    @ParameterizedTest
    @MethodSource("failedReads")
    void recordsAFailedReadWithItsCodeAndWritesNothing_AC_009_14(
            Consumer<WikiConfluenceSyncJobHandlerTest> arrange, String errorCode, CapturedOutput output) {
        arrange.accept(this);

        handler.execute(linkId);

        assertThat(link.getLastSyncResult()).isEqualTo(SyncResult.FAILED);
        assertThat(link.getLastSyncErrorCode()).isEqualTo(errorCode);
        verifyNoInteractions(documents, chunks, jobs, audit);
        assertThat(output).contains("space=7", "spaceKey=SUP").doesNotContain(TOKEN, "private detail");
    }

    private static Stream<Arguments> failedReads() {
        Consumer<WikiConfluenceSyncJobHandlerTest> noSite =
                t -> when(t.jiraAccount.current()).thenReturn(Optional.empty());
        Consumer<WikiConfluenceSyncJobHandlerTest> refused =
                t -> when(t.confluence.pages(t.account, "SUP")).thenThrow(new ConfluenceException("UNAUTHORIZED", 401));
        Consumer<WikiConfluenceSyncJobHandlerTest> broken =
                t -> when(t.confluence.pages(t.account, "SUP")).thenThrow(new IllegalStateException("private detail"));
        return Stream.of(
                Arguments.of(noSite, "NO_SITE"),
                Arguments.of(refused, "UNAUTHORIZED"),
                Arguments.of(broken, "UNREACHABLE"));
    }

    @Test
    void queuesTheOtherPagesWhenOneCannotBeQueued_AC_009_7() {
        pages(page("1", "One", "<p>x</p>", List.of()), page("2", "Two", "<p>y</p>", List.of()));
        doThrow(new IllegalStateException("down"))
                .doReturn(UUID.randomUUID())
                .when(jobs)
                .enqueue(anyString(), any());

        handler.execute(linkId);

        verify(jobs, times(2)).enqueue(eq("wiki-index"), any());
    }

    private void pages(Page... pages) {
        when(confluence.pages(account, "SUP")).thenReturn(List.of(pages));
    }

    private static Page page(String id, String title, String storage, List<Content> ancestors) {
        return new Page(id, title, "u", NEW, "Editor", storage, ancestors);
    }

    private WikiDocument stored(String pageId) {
        var document = WikiDocument.fromConfluence(7L, pageId, "Old title", "u", OLD, "Editor", "Old text", 2, OLD);
        ReflectionTestUtils.setField(document, "id", UUID.randomUUID());
        when(documents.findBySpaceIdAndSource(7L, WikiDocumentSource.CONFLUENCE))
                .thenReturn(List.of(document));
        return document;
    }

    /** One audit entry with these counts, or none when the run changed nothing. */
    private void verifyAudit(int created, int updated, int deleted, int accessUnmapped) {
        verify(audit, times(created + updated + deleted + accessUnmapped > 0 ? 1 : 0))
                .record(
                        AuditAction.KNOWLEDGE_SOURCE_CHANGE,
                        "WIKI_SPACE",
                        publicSpace,
                        Map.of(
                                "operation", "SYNC",
                                "source", "CONFLUENCE",
                                "spaceKey", "SUP",
                                "created", created,
                                "updated", updated,
                                "deleted", deleted,
                                "accessUnmapped", accessUnmapped));
    }
}
