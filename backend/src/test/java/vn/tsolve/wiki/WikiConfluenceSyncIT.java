package vn.tsolve.wiki;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManagerFactory;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.TransactionTemplate;
import vn.tsolve.common.audit.AuditAction;
import vn.tsolve.common.audit.AuditService;
import vn.tsolve.common.exception.NotFoundException;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.tracker.dto.JiraAccount;
import vn.tsolve.tracker.service.JiraServiceAccount;
import vn.tsolve.wiki.config.WikiConfluenceSyncProperties;
import vn.tsolve.wiki.dto.ChooseWikiConfluencePagesRequest;
import vn.tsolve.wiki.dto.WikiConfluencePageMark;
import vn.tsolve.wiki.dto.WikiFolder;
import vn.tsolve.wiki.exception.ConfluenceException;
import vn.tsolve.wiki.repository.AccessRepository;
import vn.tsolve.wiki.repository.FolderRepository;
import vn.tsolve.wiki.repository.SpaceConfluenceLinkRepository;
import vn.tsolve.wiki.repository.WikiChunkRepository;
import vn.tsolve.wiki.repository.WikiDocumentRepository;
import vn.tsolve.wiki.repository.WikiPermissionRepository;
import vn.tsolve.wiki.repository.WikiSystemAuditRepository;
import vn.tsolve.wiki.service.ConfluenceClient;
import vn.tsolve.wiki.service.ConfluenceClient.Content;
import vn.tsolve.wiki.service.ConfluenceClient.Page;
import vn.tsolve.wiki.service.ConfluenceStorageText;
import vn.tsolve.wiki.service.TextCleaner;
import vn.tsolve.wiki.service.impl.WikiConfluenceServiceImpl;
import vn.tsolve.wiki.service.impl.WikiConfluenceSyncJobHandler;
import vn.tsolve.worker.service.TenantJobService;
import vn.tsolve.worker.service.WebJobQueue;
import vn.tsolve.workspace.crypto.TokenCipher;

class WikiConfluenceSyncIT extends WikiReadTestSupport {
    private static final UUID WORKSPACE = UUID.randomUUID();
    private static final String SITE = "https://acme.atlassian.net";
    private static final Instant MODIFIED = Instant.parse("2026-12-01T10:00:00Z");
    private static final TokenCipher CIPHER = new TokenCipher(new MockEnvironment()
            .withProperty("tsolve.workspace.secret-key", Base64.getEncoder().encodeToString(new byte[32])));
    private static AnnotationConfigApplicationContext context;
    private ConfluenceClient confluence;
    private TenantJobService jobs;
    private WikiSystemAuditRepository audit;
    private SpaceConfluenceLinkRepository links;
    private WikiConfluenceSyncJobHandler handler;
    private UUID link;

    @BeforeAll
    static void startServices() {
        context = new AnnotationConfigApplicationContext();
        context.registerBean(DataSource.class, () -> jdbc.getDataSource());
        context.register(Config.class);
        context.refresh();
    }

    @AfterAll
    static void closeServices() {
        if (context != null) context.close();
    }

    @BeforeEach
    void prepareHandler() {
        confluence = mock(ConfluenceClient.class);
        jobs = mock(TenantJobService.class);
        audit = spy(new WikiSystemAuditRepository(jdbc, new ObjectMapper()));
        links = context.getBean(SpaceConfluenceLinkRepository.class);
        var jira = jiraAccount();
        var tenant = tenant();
        handler = new WikiConfluenceSyncJobHandler(
                links,
                context.getBean(WikiDocumentRepository.class),
                context.getBean(FolderRepository.class),
                context.getBean(WikiChunkRepository.class),
                confluence,
                new ConfluenceStorageText(new TextCleaner()),
                jira,
                CIPHER,
                provider(tenant),
                audit,
                provider(jobs),
                context.getBean(PlatformTransactionManager.class));
        link = jdbc.queryForObject("""
                INSERT INTO wiki_confluence_link(space_id, space_key, account_email, api_token_encrypted, linked_by,
                    linked_at, sync_state, default_selected, created_at, updated_at)
                VALUES (?, 'SUP', 'bot@acme.test', ?, ?, now(), 'QUEUED', TRUE, now(), now())
                RETURNING wiki_confluence_link_id
                """, UUID.class, space, CIPHER.encrypt(WORKSPACE, "secret-token"), user);
    }

    @Test
    void storesNewPagesAsDepartmentDocumentsAndQueuesTheirIndexing_AC_009_7_AC_009_13_AC_009_16() {
        pages(page("101", "Reset a password", MODIFIED, List.of()));

        handler.execute(link);

        var row = jdbc.queryForMap("SELECT * FROM wiki_document WHERE source_page_id = '101'");
        assertThat(row)
                .containsEntry("space_id", space)
                .containsEntry("folder_id", null)
                .containsEntry("status", "PUBLISHED")
                .containsEntry("visibility", "DEPARTMENT")
                .containsEntry("document_type", "OTHER")
                .containsEntry("owner_id", null)
                .containsEntry("file_key", null)
                .containsEntry("source", "CONFLUENCE")
                .containsEntry("title", "Reset a password")
                .containsEntry("source_url", SITE + "/wiki/spaces/SUP/pages/101")
                .containsEntry("source_author", "Author")
                .containsEntry("content", "Heading\nBody of 101")
                .containsEntry("index_status", "PENDING");
        verify(confluence).pages(new ConfluenceClient.Account(SITE, "bot@acme.test", "secret-token"), "SUP");
        verify(jobs).enqueue("wiki-index", (UUID) row.get("wiki_document_id"));
        assertThat(jdbc.queryForMap(
                        "SELECT sync_state, last_sync_result, last_sync_error_code FROM wiki_confluence_link"))
                .containsEntry("sync_state", "IDLE")
                .containsEntry("last_sync_result", "SUCCEEDED")
                .containsEntry("last_sync_error_code", null);
        verify(audit)
                .record(
                        AuditAction.KNOWLEDGE_SOURCE_CHANGE,
                        "WIKI_SPACE",
                        spaceId,
                        Map.of(
                                "operation", "SYNC",
                                "source", "CONFLUENCE",
                                "spaceKey", "SUP",
                                "created", 1,
                                "updated", 0,
                                "deleted", 0,
                                "accessUnmapped", 0));
        assertThat(jdbc.queryForMap("SELECT actor_id, actor_email FROM audit_log_entry WHERE target_id = ?", spaceId))
                .containsEntry("actor_id", null)
                .containsEntry("actor_email", "T-Solve");
    }

    @Test
    void cutsALongTitleTo200Characters_AC_009_7() {
        pages(page("101", "T".repeat(250), MODIFIED, List.of()));

        handler.execute(link);

        assertThat(jdbc.queryForObject("SELECT length(title) FROM wiki_document", Integer.class))
                .isEqualTo(200);
    }

    @Test
    void updatesAStoredPageOnlyWhenItChangedAtTheSource_AC_009_8() {
        pages(page("101", "Old", MODIFIED, List.of()));
        handler.execute(link);
        UUID document = jdbc.queryForObject("SELECT wiki_document_id FROM wiki_document", UUID.class);
        jdbc.update("UPDATE wiki_document SET index_status = 'INDEXED'");

        requeue();
        pages(page("101", "Unchanged copy", MODIFIED, List.of()));
        handler.execute(link);
        assertThat(jdbc.queryForObject("SELECT title FROM wiki_document", String.class))
                .isEqualTo("Old");

        requeue();
        pages(page("101", "New", MODIFIED.plusSeconds(60), List.of()));
        handler.execute(link);

        assertThat(jdbc.queryForMap("SELECT title, index_status FROM wiki_document"))
                .containsEntry("title", "New")
                .containsEntry("index_status", "PENDING");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM wiki_document", Integer.class))
                .isEqualTo(1);
        verify(jobs, times(2)).enqueue("wiki-index", document);
    }

    @Test
    void writesNoAuditEntryForARunThatChangesNothing_AC_009_16() {
        pages(page("101", "Same", MODIFIED, List.of()));
        handler.execute(link);
        requeue();
        clearInvocations(audit);

        handler.execute(link);

        verify(audit, never()).record(any(), anyString(), any(), any());
        assertThat(jdbc.queryForObject("SELECT last_sync_result FROM wiki_confluence_link", String.class))
                .isEqualTo("SUCCEEDED");
    }

    @Test
    void deletesAPageGoneFromTheSourceAndStoresItAgainWhenItReturns_AC_009_9_AC_009_16() {
        pages(page("101", "Page", MODIFIED, List.of()), page("102", "Kept", MODIFIED, List.of()));
        handler.execute(link);
        UUID gone = documentId("101");
        chunk(gone, 0, 1, 0);

        requeue();
        pages(page("102", "Kept", MODIFIED, List.of()));
        handler.execute(link);
        assertThat(jdbc.queryForList("SELECT source_page_id FROM wiki_document", String.class))
                .containsExactly("102");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM wiki_chunk", Integer.class))
                .isZero();
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM audit_log_entry WHERE CAST(details AS text) LIKE '%\"deleted\": 1%'"
                                + " OR CAST(details AS text) LIKE '%\"deleted\":1%'",
                        Integer.class))
                .isEqualTo(1);

        requeue();
        pages(page("101", "Page", MODIFIED, List.of()), page("102", "Kept", MODIFIED, List.of()));
        handler.execute(link);
        assertThat(documentId("101")).isNotEqualTo(gone);
    }

    @Test
    void buildsTheFoldersOfThePageTreeAtAnyDepth_AC_009_7_AC_009_23() {
        var root = new Content("page", "1", "Handbook");
        var section = new Content("folder", "2", "Section");
        var third = new Content("page", "3", "Third");
        var fourth = new Content("page", "4", "x".repeat(250));
        pages(
                page("5", "Leaf", MODIFIED, List.of(fourth, third, section, root)),
                page("4", "x".repeat(250), MODIFIED, List.of(third, section, root)),
                page("3", "Third", MODIFIED, List.of(section, root)),
                page("1", "Handbook", MODIFIED, List.of()),
                page("6", "Alone", MODIFIED, List.of()));

        handler.execute(link);

        assertThat(jdbc.queryForList(
                        "SELECT source_content_id || ':' || level FROM folder ORDER BY level", String.class))
                .containsExactly("1:1", "2:2", "3:3", "4:4");
        assertThat(folderOf("5")).isEqualTo("4");
        assertThat(folderOf("4")).isEqualTo("4");
        assertThat(folderOf("3")).isEqualTo("3");
        assertThat(folderOf("1")).isEqualTo("1");
        assertThat(folderOf("6")).isNull();
        assertThat(jdbc.queryForObject(
                        "SELECT p.source_content_id FROM folder f JOIN folder p ON p.folder_id = f.parent_id"
                                + " WHERE f.source_content_id = '3'",
                        String.class))
                .isEqualTo("2");
        assertThat(jdbc.queryForObject("SELECT length(name) FROM folder WHERE level = 4", Integer.class))
                .isEqualTo(200);
    }

    @Test
    void movesAndRenamesFoldersAndDeletesEmptyOnesWithoutIndexingAgain_AC_009_8_AC_009_25() {
        var a = new Content("page", "1", "A");
        var b = new Content("folder", "2", "B");
        var c = new Content("folder", "3", "C");
        pages(page("1", "A", MODIFIED, List.of()), page("4", "Leaf", MODIFIED, List.of(c, b, a)));
        handler.execute(link);
        UUID kept = jdbc.queryForObject("SELECT folder_id FROM folder WHERE source_content_id = '3'", UUID.class);
        clearInvocations(jobs);

        requeue();
        var renamed = new Content("folder", "3", "C renamed");
        pages(page("1", "A", MODIFIED, List.of()), page("4", "Leaf", MODIFIED, List.of(renamed)));
        handler.execute(link);

        assertThat(jdbc.queryForMap("SELECT folder_id, name, level, parent_id FROM folder"))
                .containsEntry("folder_id", kept)
                .containsEntry("name", "C renamed")
                .containsEntry("level", 1)
                .containsEntry("parent_id", null);
        assertThat(folderOf("1")).isNull();
        assertThat(folderOf("4")).isEqualTo("3");
        verify(jobs, never()).enqueue(any(), any());
    }

    @Test
    void storesEqualNamesUnderOneParentAndSwappedTitles_AC_009_23() {
        pages(
                page("1", "Same", MODIFIED, List.of(new Content("folder", "8", "Twin"))),
                page("2", "Other", MODIFIED, List.of(new Content("folder", "9", "Twin"))),
                page("3", "First", MODIFIED, List.of()),
                page("4", "Second", MODIFIED, List.of()));
        handler.execute(link);

        requeue();
        pages(
                page("3", "Second", MODIFIED.plusSeconds(1), List.of()),
                page("4", "First", MODIFIED.plusSeconds(1), List.of()));
        handler.execute(link);

        assertThat(jdbc.queryForObject("SELECT last_sync_result FROM wiki_confluence_link", String.class))
                .isEqualTo("SUCCEEDED");
        assertThat(jdbc.queryForList("SELECT title FROM wiki_document ORDER BY source_page_id", String.class))
                .containsExactly("Second", "First");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM folder", Integer.class))
                .isZero();
    }

    @Test
    void showsTheFoldersOfARestrictedBranchToKnowledgeManagersOnly_AC_009_24_AC_002_3_AC_002_6() {
        var secret = new Content("page", "1", "Secret plan");
        var below = new Content("folder", "2", "Below");
        var open = new Content("folder", "3", "Open");
        when(confluence.isViewRestricted(any(), eq(secret))).thenReturn(true);
        pages(
                page("1", "Secret plan", MODIFIED, List.of()),
                page("4", "Leaf", MODIFIED, List.of(below, secret)),
                page("5", "Public", MODIFIED, List.of(open)));
        handler.execute(link);
        UUID hidden = jdbc.queryForObject("SELECT folder_id FROM folder WHERE source_content_id = '2'", UUID.class);

        assertThat(browse.listFolders(user, spaceId))
                .extracting(WikiFolder::name)
                .containsExactly("Open");
        assertThatThrownBy(() -> browse.listDocuments(user, spaceId, hidden))
                .isInstanceOfSatisfying(NotFoundException.class, error -> assertThat(error.getCode())
                        .isEqualTo("MSG04"));

        manager();
        assertThat(browse.listFolders(user, spaceId))
                .extracting(WikiFolder::name)
                .containsExactly("Below", "Open", "Secret plan");
        assertThat(browse.listDocuments(user, spaceId, hidden)).hasSize(1);
    }

    @Test
    void marksAPageWithARestrictedAncestorAndDeletesItsPassages_AC_009_10_AC_009_11() {
        pages(
                page("101", "Open", MODIFIED, List.of()),
                page("102", "Child", MODIFIED, List.of(new Content("page", "101", "Open"))));
        handler.execute(link);
        UUID child = jdbc.queryForObject(
                "SELECT wiki_document_id FROM wiki_document WHERE source_page_id = '102'", UUID.class);
        chunk(child, 0, 1, 0);

        requeue();
        when(confluence.isViewRestricted(any(), eq(new Content("page", "101", "Open"))))
                .thenReturn(true);
        clearInvocations(jobs);
        handler.execute(link);

        assertThat(jdbc.queryForList(
                        "SELECT source_page_id FROM wiki_document WHERE access_unmapped ORDER BY source_page_id",
                        String.class))
                .containsExactly("101", "102");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM wiki_chunk", Integer.class))
                .isZero();
        verify(jobs, never()).enqueue(eq("wiki-index"), any());

        requeue();
        when(confluence.isViewRestricted(any(), eq(new Content("page", "101", "Open"))))
                .thenReturn(false);
        handler.execute(link);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM wiki_document WHERE access_unmapped", Integer.class))
                .isZero();
        verify(jobs).enqueue("wiki-index", child);
    }

    @Test
    void keepsEveryDocumentAndRecordsTheFailureWhenConfluenceFails_AC_009_14() {
        pages(page("101", "Page", MODIFIED, List.of()));
        handler.execute(link);
        requeue();
        when(confluence.pages(any(), eq("SUP"))).thenThrow(new ConfluenceException("UNAUTHORIZED", 401));

        handler.execute(link);

        assertThat(jdbc.queryForObject("SELECT title FROM wiki_document", String.class))
                .isEqualTo("Page");
        assertThat(jdbc.queryForMap(
                        "SELECT sync_state, last_sync_result, last_sync_error_code FROM wiki_confluence_link"))
                .containsEntry("sync_state", "IDLE")
                .containsEntry("last_sync_result", "FAILED")
                .containsEntry("last_sync_error_code", "UNAUTHORIZED");
    }

    @Test
    void storesNothingWhenTheSpaceIsUnlinkedDuringTheRun_AC_009_15() {
        when(confluence.pages(any(), eq("SUP"))).thenAnswer(call -> {
            jdbc.update("DELETE FROM wiki_confluence_link");
            return List.of(page("101", "Page", MODIFIED, List.of()));
        });

        handler.execute(link);

        assertThat(jdbc.queryForObject("SELECT count(*) FROM wiki_document", Integer.class))
                .isZero();
        verify(jobs, never()).enqueue(any(), any());
    }

    @Test
    void doesNothingWhenTheLinkIsNotQueued_AC_009_6() {
        jdbc.update("UPDATE wiki_confluence_link SET sync_state = 'RUNNING'");

        handler.execute(link);

        verify(confluence, never()).pages(any(), any());
    }

    @Test
    void reservesOneSynchronisationPerSpaceAndTakesOverAStaleOne_AC_009_5_AC_009_6() {
        jdbc.update("UPDATE wiki_confluence_link SET sync_state = 'IDLE'");
        Instant now = Instant.parse("2026-12-17T10:00:00Z");

        assertThat(reserve(now, now.minusSeconds(7200))).isEqualTo(1);
        assertThat(reserve(now.plusSeconds(60), now.minusSeconds(7200))).isZero();
        assertThat(reserve(now.plusSeconds(60), now.plusSeconds(1))).isEqualTo(1);
    }

    @Test
    void synchronisesOnlyLinkedSpacesWhoseSpaceAndDepartmentAreActive_AC_009_5() {
        var other = space(department("Operations"), "Ops Wiki");
        jdbc.update("""
                INSERT INTO wiki_confluence_link(space_id, space_key, account_email, api_token_encrypted, linked_by,
                    linked_at, created_at, updated_at)
                VALUES (?, 'OPS', 'bot@acme.test', 'v1:x', ?, now(), now(), now())
                """, other, user);
        // Without a saved page selection there is nothing to synchronise yet.
        assertThat(links.findSyncableSpaces()).containsExactly(space);
        jdbc.update("UPDATE wiki_confluence_link SET default_selected = FALSE WHERE space_id = ?", other);
        assertThat(links.findSyncableSpaces()).containsExactlyInAnyOrder(space, other);

        jdbc.update("UPDATE department SET status = 'DELETED' WHERE department_id = ?", department);

        assertThat(links.findSyncableSpaces()).containsExactly(other);
    }

    private int reserve(Instant now, Instant staleBefore) {
        return context.getBean(TransactionTemplate.class).execute(status -> links.reserve(space, now, staleBefore));
    }

    @Test
    void anUnlinkDuringTheWritePhaseLeavesNoPageBehind_BUG_531_AC_009_15() throws Exception {
        manager();
        pages(page("101", "Written while unlinking", MODIFIED, List.of(new Content("folder", "7", "Folder"))));
        var inWrite = new CountDownLatch(1);
        var stored = context.getBean(WikiDocumentRepository.class);
        // Holds the write phase after it locked the link row and before it inserts the page.
        WikiDocumentRepository documents = mock(WikiDocumentRepository.class, delegatesTo(stored));
        doAnswer(call -> {
                    inWrite.countDown();
                    awaitABlockedTransaction();
                    return stored.findBySpaceIdAndSource(call.getArgument(0), call.getArgument(1));
                })
                .when(documents)
                .findBySpaceIdAndSource(anyLong(), any());
        var sync = new WikiConfluenceSyncJobHandler(
                links,
                documents,
                context.getBean(FolderRepository.class),
                context.getBean(WikiChunkRepository.class),
                confluence,
                new ConfluenceStorageText(new TextCleaner()),
                jiraAccount(),
                CIPHER,
                provider(tenant()),
                audit,
                provider(jobs),
                context.getBean(PlatformTransactionManager.class));
        var service = service();
        var threads = Executors.newFixedThreadPool(2);
        try {
            var run = threads.submit(() -> sync.execute(link));
            assertThat(inWrite.await(10, TimeUnit.SECONDS)).isTrue();
            var unlink = threads.submit(() -> service.unlink(user, spaceId));
            run.get(20, TimeUnit.SECONDS);
            unlink.get(20, TimeUnit.SECONDS);
        } finally {
            threads.shutdownNow();
        }

        assertThat(jdbc.queryForObject("SELECT count(*) FROM wiki_document WHERE space_id = ?", Integer.class, space))
                .isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM folder", Integer.class))
                .isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM wiki_confluence_link", Integer.class))
                .isZero();
    }

    private WikiConfluenceServiceImpl service() {
        return new WikiConfluenceServiceImpl(
                context.getBean(AccessRepository.class),
                links,
                mock(WikiPermissionRepository.class),
                confluence,
                mock(JiraServiceAccount.class),
                CIPHER,
                provider(mock(TenantContext.class)),
                mock(AuditService.class),
                context.getBean(PlatformTransactionManager.class),
                provider(jobs),
                provider(mock(WebJobQueue.class)),
                new WikiConfluenceSyncProperties(15));
    }

    @Test
    void synchronisesOnlyTheChosenPagesAndDeletesTheUntickedOnes_AC_009_7_AC_009_9_AC_009_27_AC_009_28() {
        manager();
        var parent = new Content("page", "1", "Parent");
        pages(
                page("1", "Parent", MODIFIED, List.of()),
                page("2", "Child", MODIFIED, List.of(parent)),
                page("3", "New child", MODIFIED, List.of(parent)),
                page("4", "Other", MODIFIED, List.of()));
        handler.execute(link);
        assertThat(pageIds()).containsExactly("1", "2", "3", "4");

        choose(false, new WikiConfluencePageMark("1", true), new WikiConfluencePageMark("2", false));
        handler.execute(link);
        assertThat(pageIds()).containsExactly("1", "3");

        choose(true, new WikiConfluencePageMark("1", false), new WikiConfluencePageMark("2", true));
        handler.execute(link);
        assertThat(pageIds()).containsExactly("2", "4");
        // The unticked parent stays as the folder of its ticked child, with no document of its own (AC-009.23).
        assertThat(folderOf("2")).isEqualTo("1");
    }

    @Test
    void storesNothingAndRunsAgainWhenTheSelectionChangesDuringTheRun_AC_009_27() {
        manager();
        when(confluence.pages(any(), eq("SUP"))).thenAnswer(call -> {
            choose(false, new WikiConfluencePageMark("2", true));
            return List.of(page("1", "One", MODIFIED, List.of()), page("2", "Two", MODIFIED, List.of()));
        });
        handler.execute(link);

        assertThat(pageIds()).isEmpty();
        assertThat(jdbc.queryForObject("SELECT sync_state FROM wiki_confluence_link", String.class))
                .isEqualTo("QUEUED");
        verify(jobs).enqueue(WikiConfluenceSyncJobHandler.TYPE, link);

        handler.execute(link);
        assertThat(pageIds()).containsExactly("2");
    }

    @Test
    void runsAgainWhenARunFailsAfterTheSelectionChanged_AC_009_27() {
        manager();
        when(confluence.pages(any(), eq("SUP"))).thenAnswer(call -> {
            choose(false, new WikiConfluencePageMark("2", true));
            throw new ConfluenceException("UNREACHABLE", 0);
        });

        handler.execute(link);

        verify(jobs).enqueue(WikiConfluenceSyncJobHandler.TYPE, link);
        assertThat(jdbc.queryForMap("SELECT sync_state, last_sync_result FROM wiki_confluence_link"))
                .containsEntry("sync_state", "QUEUED")
                .containsEntry("last_sync_result", "FAILED");
    }

    private void choose(boolean defaultSelected, WikiConfluencePageMark... marks) {
        service().choosePages(user, spaceId, new ChooseWikiConfluencePagesRequest(defaultSelected, List.of(marks)));
    }

    private static List<String> pageIds() {
        return jdbc.queryForList("SELECT source_page_id FROM wiki_document ORDER BY source_page_id", String.class);
    }

    /** Lets the write phase go on once the unlink waits on a row lock, or after 5 seconds without one. */
    private static void awaitABlockedTransaction() throws InterruptedException {
        for (int i = 0; i < 50; i++) {
            Integer waiting = jdbc.queryForObject(
                    "SELECT count(*) FROM pg_stat_activity WHERE wait_event_type = 'Lock'", Integer.class);
            if (waiting != null && waiting > 0) return;
            Thread.sleep(100);
        }
    }

    private static JiraServiceAccount jiraAccount() {
        var jira = mock(JiraServiceAccount.class);
        when(jira.current()).thenReturn(Optional.of(new JiraAccount(SITE, "cloud", "jira-token")));
        return jira;
    }

    private static TenantContext tenant() {
        var tenant = mock(TenantContext.class);
        when(tenant.requireWorkspaceId()).thenReturn(WORKSPACE);
        return tenant;
    }

    private static UUID documentId(String pageId) {
        return jdbc.queryForObject(
                "SELECT wiki_document_id FROM wiki_document WHERE source_page_id = ?", UUID.class, pageId);
    }

    /** The Confluence id of the folder that holds the page, or null at the top level. */
    private static String folderOf(String pageId) {
        return jdbc.queryForObject("""
                SELECT f.source_content_id FROM wiki_document w LEFT JOIN folder f ON f.folder_id = w.folder_id
                WHERE w.source_page_id = ?
                """, String.class, pageId);
    }

    private void requeue() {
        jdbc.update("UPDATE wiki_confluence_link SET sync_state = 'QUEUED'");
    }

    private void pages(Page... pages) {
        when(confluence.pages(any(), eq("SUP"))).thenReturn(List.of(pages));
    }

    private static Page page(String id, String title, Instant modified, List<Content> ancestors) {
        return new Page(
                id,
                title,
                SITE + "/wiki/spaces/SUP/pages/" + id,
                modified,
                "Author",
                "<h1>Heading</h1><p>Body of " + id + "</p>",
                ancestors);
    }

    @SuppressWarnings("unchecked")
    private static <T> ObjectProvider<T> provider(T value) {
        ObjectProvider<T> provider = mock(ObjectProvider.class);
        when(provider.getObject()).thenReturn(value);
        when(provider.getIfAvailable()).thenReturn(value);
        return provider;
    }

    @Configuration
    @EnableTransactionManagement
    @EnableJpaRepositories(basePackageClasses = WikiDocumentRepository.class)
    static class Config {
        @Bean
        LocalContainerEntityManagerFactoryBean entityManagerFactory(DataSource source) {
            var factory = new LocalContainerEntityManagerFactoryBean();
            factory.setDataSource(source);
            factory.setPackagesToScan("vn.tsolve.wiki.entity");
            factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
            return factory;
        }

        @Bean
        JpaTransactionManager transactionManager(EntityManagerFactory factory) {
            return new JpaTransactionManager(factory);
        }

        @Bean
        TransactionTemplate transactionTemplate(PlatformTransactionManager transactions) {
            return new TransactionTemplate(transactions);
        }
    }
}
