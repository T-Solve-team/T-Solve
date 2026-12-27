package vn.tsolve.wiki.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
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
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import vn.tsolve.common.audit.AuditAction;
import vn.tsolve.common.audit.AuditService;
import vn.tsolve.common.exception.BusinessRuleException;
import vn.tsolve.common.exception.InvalidFieldsException;
import vn.tsolve.common.exception.NotFoundException;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.tracker.dto.JiraAccount;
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
import vn.tsolve.wiki.service.ConfluenceClient.Content;
import vn.tsolve.wiki.service.ConfluenceClient.TreeItem;
import vn.tsolve.worker.service.TenantJobService;
import vn.tsolve.worker.service.WebJobQueue;
import vn.tsolve.workspace.crypto.TokenCipher;

@ExtendWith({MockitoExtension.class, OutputCaptureExtension.class})
class WikiConfluenceServiceImplTest {
    private static final String SITE = "https://acme.atlassian.net";
    private static final String TOKEN = "secret-token";
    private static final UUID WORKSPACE = UUID.randomUUID();

    @Mock
    private AccessRepository access;

    @Mock
    private SpaceConfluenceLinkRepository links;

    @Mock
    private WikiPermissionRepository views;

    @Mock
    private ConfluenceClient confluence;

    @Mock
    private JiraServiceAccount jiraAccount;

    @Mock
    private AuditService audit;

    @Mock
    private TenantJobService jobs;

    @Mock
    private WebJobQueue web;

    @Mock
    private ObjectProvider<TenantJobService> jobProvider;

    @Mock
    private ObjectProvider<WebJobQueue> webProvider;

    private final TokenCipher cipher = new TokenCipher(new MockEnvironment()
            .withProperty("tsolve.workspace.secret-key", Base64.getEncoder().encodeToString(new byte[32])));
    private final UUID manager = UUID.randomUUID();
    private final UUID spaceId = UUID.randomUUID();
    private final WikiConfluenceLink view =
            new WikiConfluenceLink("SUP", "bot@acme.test", Instant.EPOCH, "Manager", true, null, null, null);
    private WikiConfluenceServiceImpl service;

    @BeforeEach
    void setUp() {
        TenantContext tenant = mock(TenantContext.class);
        lenient().when(tenant.requireWorkspaceId()).thenReturn(WORKSPACE);
        @SuppressWarnings("unchecked")
        ObjectProvider<TenantContext> tenantProvider = mock(ObjectProvider.class);
        lenient().when(tenantProvider.getObject()).thenReturn(tenant);
        PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
        lenient().when(transactions.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        lenient().when(jobProvider.getIfAvailable()).thenReturn(jobs);
        service = new WikiConfluenceServiceImpl(
                access,
                links,
                views,
                confluence,
                jiraAccount,
                cipher,
                tenantProvider,
                audit,
                transactions,
                jobProvider,
                webProvider,
                new WikiConfluenceSyncProperties(60));
        lenient().when(access.findActiveSpace(spaceId)).thenReturn(Optional.of(7L));
        lenient().when(access.managesSpace(manager, 7L)).thenReturn(true);
        lenient().when(access.lockActiveSpace(spaceId)).thenReturn(Optional.of(7L));
        lenient().when(jiraAccount.current()).thenReturn(Optional.of(new JiraAccount(SITE, "cloud", "jira-token")));
        lenient().when(views.findConfluenceLink(7L)).thenReturn(Optional.of(view));
    }

    @Test
    void storesTheLinkWithTheTokenEncryptedAuditsAndQueuesNothing_AC_009_2_AC_009_16() {
        var answer = service.link(manager, spaceId, new LinkWikiConfluenceRequest(" SUP ", "bot@acme.test", TOKEN));

        assertThat(answer).isEqualTo(view);
        verify(confluence).readSpace(new ConfluenceClient.Account(SITE, "bot@acme.test", TOKEN), "SUP");
        var saved = ArgumentCaptor.forClass(SpaceConfluenceLink.class);
        verify(links).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getSpaceKey()).isEqualTo("SUP");
        assertThat(saved.getValue().getApiTokenEncrypted()).doesNotContain(TOKEN);
        assertThat(cipher.decrypt(WORKSPACE, saved.getValue().getApiTokenEncrypted()))
                .isEqualTo(TOKEN);
        assertThat(saved.getValue().getLinkedBy()).isEqualTo(manager);
        assertThat(saved.getValue().hasPageSelection()).isFalse();
        verifyNoInteractions(jobs, web);
        verify(audit)
                .record(
                        AuditAction.KNOWLEDGE_SOURCE_CHANGE,
                        "WIKI_SPACE",
                        spaceId,
                        Map.of("operation", "LINK", "source", "CONFLUENCE", "spaceKey", "SUP"));
    }

    @Test
    void readsConfluenceOutsideTheTransaction_AC_009_1() {
        var order = inOrder(confluence, access);

        service.link(manager, spaceId, new LinkWikiConfluenceRequest("SUP", "bot@acme.test", TOKEN));

        order.verify(confluence).readSpace(any(), eq("SUP"));
        order.verify(access).lockActiveSpace(spaceId);
    }

    @ParameterizedTest
    @MethodSource("unlinkableSpaces")
    void refusesALinkedSpaceKeyOrNonEmptySpaceBeforeConfluence_AC_009_3_AC_009_4(
            Consumer<SpaceConfluenceLinkRepository> arrange) {
        arrange.accept(links);

        assertConflict(() -> service.link(manager, spaceId, request()));
        verifyNoInteractions(confluence);
        verify(links, never()).saveAndFlush(any());
    }

    private static Stream<Consumer<SpaceConfluenceLinkRepository>> unlinkableSpaces() {
        return Stream.of(
                links -> when(links.findBySpaceId(7L)).thenReturn(Optional.of(mock(SpaceConfluenceLink.class))),
                links -> when(links.existsBySpaceKey("SUP")).thenReturn(true),
                links -> when(links.spaceHoldsContent(7L)).thenReturn(true));
    }

    @Test
    void checksAgainUnderTheSpaceLockBeforeSaving_AC_009_4() {
        when(links.spaceHoldsContent(7L)).thenReturn(false, true);

        assertConflict(() -> service.link(manager, spaceId, request()));
        verify(links, never()).saveAndFlush(any());
    }

    @Test
    void answersMsg06WhenAConcurrentLinkWins_AC_009_3() {
        when(links.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("unique"));

        assertConflict(() -> service.link(manager, spaceId, request()));
        verify(audit, never()).record(any(), anyString(), any(), any());
    }

    @ParameterizedTest
    @CsvSource({"true, UNAUTHORIZED", "false, NO_SITE"})
    void storesNoLinkWithoutASiteOrWhenConfluenceRefuses_AC_009_3(boolean hasSite, String errorCode) {
        lenient()
                .when(jiraAccount.current())
                .thenReturn(Optional.of(new JiraAccount(SITE, "cloud", "jira-token"))
                        .filter(site -> hasSite));
        lenient()
                .doThrow(new ConfluenceException("UNAUTHORIZED", 401))
                .when(confluence)
                .readSpace(any(), eq("SUP"));

        assertThatThrownBy(() -> service.link(manager, spaceId, request()))
                .isInstanceOfSatisfying(ConfluenceException.class, failure -> {
                    assertThat(failure.getCode()).isEqualTo("MSG50");
                    assertThat(failure.getErrorCode()).isEqualTo(errorCode);
                });
        verify(links, never()).saveAndFlush(any());
        verify(audit, never()).record(any(), anyString(), any(), any());
    }

    @Test
    void logsTheStatusOfARefusedLinkWithoutTheAccount_AC_009_3_BUG_687(CapturedOutput output) {
        doThrow(new ConfluenceException("UNREACHABLE", 410)).when(confluence).readSpace(any(), anyString());

        assertThatThrownBy(() -> service.link(
                        manager, spaceId, new LinkWikiConfluenceRequest("SUP\nforged", "bot@acme.test", TOKEN)))
                .isInstanceOf(ConfluenceException.class);
        assertThat(output)
                .contains("space=7 spaceKey=SUP_forged status=410 error=UNREACHABLE")
                .doesNotContain(TOKEN, "bot@acme.test");
    }

    @ParameterizedTest
    @MethodSource("managerOperations")
    void refusesAUserWhoDoesNotManageTheSpace_AC_009_17(Consumer<WikiConfluenceServiceImplTest> operation) {
        when(access.managesSpace(manager, 7L)).thenReturn(false);

        assertThatThrownBy(() -> operation.accept(this))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("MSG08");
        verifyNoInteractions(confluence, links, audit);
    }

    private static Stream<Consumer<WikiConfluenceServiceImplTest>> managerOperations() {
        return Stream.of(
                t -> t.service.link(t.manager, t.spaceId, request()),
                t -> t.service.unlink(t.manager, t.spaceId),
                t -> t.service.replaceCredential(t.manager, t.spaceId, credential()),
                t -> t.service.listPages(t.manager, t.spaceId),
                t -> t.service.choosePages(t.manager, t.spaceId, choice(true)),
                t -> t.service.requestSync(t.manager, t.spaceId));
    }

    @Test
    void replacesTheEmailAndTokenAndAudits_AC_009_22() {
        var link = link();
        when(links.findBySpaceId(7L)).thenReturn(Optional.of(link));
        when(links.lockBySpaceId(7L)).thenReturn(Optional.of(link));

        var answer = service.replaceCredential(manager, spaceId, credential());

        assertThat(answer).isEqualTo(view);
        verify(confluence).readSpace(new ConfluenceClient.Account(SITE, "new@acme.test", "new-token"), "SUP");
        assertThat(link.getAccountEmail()).isEqualTo("new@acme.test");
        assertThat(cipher.decrypt(WORKSPACE, link.getApiTokenEncrypted())).isEqualTo("new-token");
        verify(audit)
                .record(
                        AuditAction.KNOWLEDGE_SOURCE_CHANGE,
                        "WIKI_SPACE",
                        spaceId,
                        Map.of("operation", "CREDENTIAL", "source", "CONFLUENCE", "spaceKey", "SUP"));
    }

    @Test
    void keepsTheStoredAccountWhenTheNewOneIsRefused_AC_009_22() {
        var link = link();
        when(links.findBySpaceId(7L)).thenReturn(Optional.of(link));
        doThrow(new ConfluenceException("FORBIDDEN", 403)).when(confluence).readSpace(any(), eq("SUP"));

        assertThatThrownBy(() -> service.replaceCredential(manager, spaceId, credential()))
                .isInstanceOf(ConfluenceException.class);
        assertThat(link.getAccountEmail()).isEqualTo("bot@acme.test");
        verify(audit, never()).record(any(), anyString(), any(), any());
    }

    @ParameterizedTest
    @MethodSource("operationsOnAnUnlinkedSpace")
    void answersMsg04ForAnUnlinkedSpace_AC_009_6_AC_009_15_AC_009_22_AC_009_26_AC_009_29(
            Consumer<WikiConfluenceServiceImplTest> operation) {
        assertThatThrownBy(() -> operation.accept(this))
                .isInstanceOfSatisfying(NotFoundException.class, failure -> assertThat(failure.getCode())
                        .isEqualTo("MSG04"));
        verifyNoInteractions(confluence, jobs, audit);
        verify(links, never()).deleteDocumentsOfSpace(7L);
    }

    private static Stream<Consumer<WikiConfluenceServiceImplTest>> operationsOnAnUnlinkedSpace() {
        return Stream.of(
                t -> t.service.replaceCredential(t.manager, t.spaceId, credential()),
                t -> t.service.unlink(t.manager, t.spaceId),
                t -> t.service.listPages(t.manager, t.spaceId),
                t -> t.service.choosePages(t.manager, t.spaceId, choice(true)),
                t -> t.service.requestSync(t.manager, t.spaceId));
    }

    @Test
    void deletesTheDocumentsAndTheLinkAndAudits_AC_009_15_AC_009_16() {
        var link = link();
        when(links.lockBySpaceId(7L)).thenReturn(Optional.of(link));

        service.unlink(manager, spaceId);

        verify(links).deleteDocumentsOfSpace(7L);
        verify(links).deleteFoldersOfSpace(7L);
        verify(links).delete(link);
        verify(audit)
                .record(
                        AuditAction.KNOWLEDGE_SOURCE_CHANGE,
                        "WIKI_SPACE",
                        spaceId,
                        Map.of("operation", "UNLINK", "source", "CONFLUENCE", "spaceKey", "SUP"));
    }

    @ParameterizedTest
    @MethodSource("queueingRequests")
    void queuesOneSynchronisationAfterChoosingPagesOrOnSyncNow_AC_009_5_AC_009_27(
            Consumer<WikiConfluenceServiceImplTest> operation) {
        var link = queuedLink();
        when(links.findBySpaceId(7L)).thenReturn(Optional.of(link));
        lenient().when(links.lockBySpaceId(7L)).thenReturn(Optional.of(link));
        when(links.reserve(eq(7L), any(), any())).thenReturn(1);

        operation.accept(this);

        verify(jobs).enqueueFromRequest(WikiConfluenceSyncJobHandler.TYPE, link.getId());
        var now = ArgumentCaptor.forClass(Instant.class);
        var stale = ArgumentCaptor.forClass(Instant.class);
        verify(links).reserve(eq(7L), now.capture(), stale.capture());
        assertThat(Duration.between(stale.getValue(), now.getValue())).isEqualTo(Duration.ofMinutes(120));
    }

    private static Stream<Consumer<WikiConfluenceServiceImplTest>> queueingRequests() {
        return Stream.of(
                t -> t.service.choosePages(t.manager, t.spaceId, choice(true)),
                t -> t.service.requestSync(t.manager, t.spaceId));
    }

    @Test
    void keepsTheSelectionWhenItsSynchronisationCannotBeQueued_AC_009_27() {
        var stored = queuedLink();
        when(links.lockBySpaceId(7L)).thenReturn(Optional.of(stored));
        when(links.findBySpaceId(7L)).thenReturn(Optional.of(stored));
        when(links.reserve(eq(7L), any(), any())).thenReturn(1);
        when(jobs.enqueueFromRequest(any(), any())).thenThrow(new IllegalStateException("down"));

        service.choosePages(manager, spaceId, choice(true));

        verify(stored).choosePages(eq(true), eq(Map.of()), any());
        verify(links).release(stored.getId());
    }

    @Test
    void savesTheMarksAndAudits_AC_009_16_AC_009_27() {
        var link = link();
        when(links.lockBySpaceId(7L)).thenReturn(Optional.of(link));

        service.choosePages(
                manager,
                spaceId,
                choice(false, new WikiConfluencePageMark("1", true), new WikiConfluencePageMark("2", false)));

        assertThat(link.getDefaultSelected()).isFalse();
        assertThat(link.getPageMarks()).isEqualTo(Map.of("1", true, "2", false));
        verify(audit)
                .record(
                        AuditAction.KNOWLEDGE_SOURCE_CHANGE,
                        "WIKI_SPACE",
                        spaceId,
                        Map.of("operation", "SELECTION", "source", "CONFLUENCE", "spaceKey", "SUP"));
    }

    @ParameterizedTest
    @MethodSource("invalidChoices")
    void refusesAnInvalidOrEmptySelection_AC_009_29(ChooseWikiConfluencePagesRequest request, String code) {
        assertThatThrownBy(() -> service.choosePages(manager, spaceId, request))
                .isInstanceOfSatisfying(InvalidFieldsException.class, failure -> {
                    assertThat(failure.getCode()).isEqualTo(code);
                    assertThat(failure.getErrors().getFirst().field()).isEqualTo("marks");
                });
        verifyNoInteractions(links, audit);
    }

    private static Stream<Arguments> invalidChoices() {
        return Stream.of(
                Arguments.of(choice(false), "MSG01"),
                Arguments.of(choice(false, new WikiConfluencePageMark("1", false)), "MSG01"),
                Arguments.of(choice(true, new WikiConfluencePageMark(" ", true)), "MSG01"),
                Arguments.of(choice(true, new WikiConfluencePageMark("1", null)), "MSG01"),
                Arguments.of(choice(true, (WikiConfluencePageMark) null), "MSG01"),
                Arguments.of(choice(true, new WikiConfluencePageMark("1".repeat(65), true)), "MSG02"),
                Arguments.of(
                        choice(true, new WikiConfluencePageMark("1", true), new WikiConfluencePageMark("1", false)),
                        "MSG02"));
    }

    @Test
    void readsTheTreeWithTheStoredAccountAndTicksAllBeforeAChoice_AC_009_26() {
        var link = link();
        when(links.findBySpaceId(7L)).thenReturn(Optional.of(link));
        when(confluence.tree(new ConfluenceClient.Account(SITE, "bot@acme.test", TOKEN), "SUP"))
                .thenReturn(List.of(new TreeItem(new Content("page", "2", "Guide"), "1")));

        var pages = service.listPages(manager, spaceId);

        assertThat(pages)
                .isEqualTo(new WikiConfluencePages(
                        true, List.of(), List.of(new WikiConfluencePages.Item("2", "1", "page", "Guide"))));
        link.choosePages(false, Map.of("2", true), Instant.now());
        assertThat(service.listPages(manager, spaceId).defaultSelected()).isFalse();
        assertThat(service.listPages(manager, spaceId).marks()).containsExactly(new WikiConfluencePageMark("2", true));
    }

    @Test
    void refusesSyncNowBeforePagesAreChosen_AC_009_6() {
        when(links.findBySpaceId(7L)).thenReturn(Optional.of(link()));

        assertConflict(() -> service.requestSync(manager, spaceId));
        verifyNoInteractions(jobs);
    }

    @Test
    void queuesNoSecondSynchronisationWhileOneIsQueuedOrRunning_AC_009_6() {
        var stored = queuedLink();
        when(links.findBySpaceId(7L)).thenReturn(Optional.of(stored));

        service.requestSync(manager, spaceId);

        verifyNoInteractions(jobs);
    }

    @Test
    void releasesTheReservationAndFailsWhenSyncNowCannotQueue_AC_009_5() {
        var stored = queuedLink();
        when(links.findBySpaceId(7L)).thenReturn(Optional.of(stored));
        when(links.reserve(eq(7L), any(), any())).thenReturn(1);
        when(jobs.enqueueFromRequest(any(), any())).thenThrow(new IllegalStateException("down"));

        assertThatThrownBy(() -> service.requestSync(manager, spaceId)).isInstanceOf(IllegalStateException.class);
        verify(links).release(stored.getId());
    }

    @Test
    void queuesThroughTheWebQueueWhenThisServiceHasNoWorker_AC_009_5() {
        var stored = queuedLink();
        when(jobProvider.getIfAvailable()).thenReturn(null);
        when(webProvider.getIfAvailable()).thenReturn(web);
        when(links.findBySpaceId(7L)).thenReturn(Optional.of(stored));
        when(links.reserve(eq(7L), any(), any())).thenReturn(1);

        service.requestSync(manager, spaceId);

        verify(web).enqueue(WikiConfluenceSyncJobHandler.TYPE, stored.getId());
    }

    @Test
    void releasesTheReservationWhenNoQueueIsConfigured_AC_009_5() {
        var stored = queuedLink();
        when(jobProvider.getIfAvailable()).thenReturn(null);
        when(links.findBySpaceId(7L)).thenReturn(Optional.of(stored));
        when(links.reserve(eq(7L), any(), any())).thenReturn(1);

        assertThatThrownBy(() -> service.requestSync(manager, spaceId))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("No worker configured");
        verify(links).release(stored.getId());
    }

    @Test
    void queuesEverySyncableSpaceOnTheRecurringRun_AC_009_5() {
        var first = queuedLink();
        var second = queuedLink();
        when(links.findSyncableSpaces()).thenReturn(List.of(7L, 8L));
        when(links.reserve(anyLong(), any(), any())).thenReturn(1);
        when(links.findBySpaceId(7L)).thenReturn(Optional.of(first));
        when(links.findBySpaceId(8L)).thenReturn(Optional.of(second));
        when(jobs.enqueue(WikiConfluenceSyncJobHandler.TYPE, first.getId())).thenThrow(new IllegalStateException());

        service.queueRecurringSyncs();

        verify(jobs).enqueue(WikiConfluenceSyncJobHandler.TYPE, second.getId());
        verify(links).release(first.getId());
    }

    private static SpaceConfluenceLink queuedLink() {
        var link = mock(SpaceConfluenceLink.class);
        lenient().when(link.getId()).thenReturn(UUID.randomUUID());
        lenient().when(link.hasPageSelection()).thenReturn(true);
        lenient().when(link.getSpaceKey()).thenReturn("SUP");
        return link;
    }

    private static ChooseWikiConfluencePagesRequest choice(boolean defaultSelected, WikiConfluencePageMark... marks) {
        return new ChooseWikiConfluencePagesRequest(defaultSelected, Arrays.asList(marks));
    }

    private static LinkWikiConfluenceRequest request() {
        return new LinkWikiConfluenceRequest("SUP", "bot@acme.test", TOKEN);
    }

    private static ReplaceWikiConfluenceCredentialRequest credential() {
        return new ReplaceWikiConfluenceCredentialRequest("new@acme.test", "new-token");
    }

    private SpaceConfluenceLink link() {
        return new SpaceConfluenceLink(
                7L, "SUP", "bot@acme.test", cipher.encrypt(WORKSPACE, TOKEN), manager, Instant.EPOCH);
    }

    private static void assertConflict(Runnable action) {
        assertThatThrownBy(action::run)
                .isInstanceOfSatisfying(BusinessRuleException.class, failure -> assertThat(failure.getCode())
                        .isEqualTo("MSG06"));
    }
}
