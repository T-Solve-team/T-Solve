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

import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import vn.tsolve.common.audit.AuditAction;
import vn.tsolve.common.audit.AuditService;
import vn.tsolve.common.exception.BusinessRuleException;
import vn.tsolve.common.exception.NotFoundException;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.tracker.dto.JiraAccount;
import vn.tsolve.tracker.service.JiraServiceAccount;
import vn.tsolve.wiki.config.WikiConfluenceSyncProperties;
import vn.tsolve.wiki.dto.LinkWikiConfluenceRequest;
import vn.tsolve.wiki.dto.ReplaceWikiConfluenceCredentialRequest;
import vn.tsolve.wiki.dto.WikiConfluenceLink;
import vn.tsolve.wiki.entity.SpaceConfluenceLink;
import vn.tsolve.wiki.exception.ConfluenceException;
import vn.tsolve.wiki.repository.AccessRepository;
import vn.tsolve.wiki.repository.SpaceConfluenceLinkRepository;
import vn.tsolve.wiki.repository.WikiPermissionRepository;
import vn.tsolve.wiki.service.ConfluenceClient;
import vn.tsolve.worker.service.TenantJobService;
import vn.tsolve.worker.service.WebJobQueue;
import vn.tsolve.workspace.crypto.TokenCipher;

@ExtendWith(MockitoExtension.class)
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

    private final TokenCipher cipher = new TokenCipher(new MockEnvironment()
            .withProperty("tsolve.workspace.secret-key", Base64.getEncoder().encodeToString(new byte[32])));
    private final UUID manager = UUID.randomUUID();
    private final UUID spaceId = UUID.randomUUID();
    private final WikiConfluenceLink view =
            new WikiConfluenceLink("SUP", "bot@acme.test", Instant.EPOCH, "Manager", null, null, null);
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
        @SuppressWarnings("unchecked")
        ObjectProvider<TenantJobService> jobProvider = mock(ObjectProvider.class);
        lenient().when(jobProvider.getIfAvailable()).thenReturn(jobs);
        @SuppressWarnings("unchecked")
        ObjectProvider<WebJobQueue> webProvider = mock(ObjectProvider.class);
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
    void storesTheLinkWithTheTokenEncryptedAndAudits_AC_009_2_AC_009_16() {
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

    @Test
    void refusesASpaceAlreadyLinked_AC_009_3() {
        when(links.findBySpaceId(7L)).thenReturn(Optional.of(link()));

        assertConflict(() -> service.link(manager, spaceId, request()));
        verifyNoInteractions(confluence);
    }

    @Test
    void refusesAConfluenceSpaceLinkedToAnotherSpace_AC_009_3() {
        when(links.existsBySpaceKey("SUP")).thenReturn(true);

        assertConflict(() -> service.link(manager, spaceId, request()));
        verifyNoInteractions(confluence);
    }

    @Test
    void refusesASpaceThatHoldsAFolderOrDocument_AC_009_4() {
        when(links.spaceHoldsContent(7L)).thenReturn(true);

        assertConflict(() -> service.link(manager, spaceId, request()));
        verify(links, never()).saveAndFlush(any());
    }

    @Test
    void answersMsg06WhenAConcurrentLinkWins_AC_009_3() {
        when(links.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("unique"));

        assertConflict(() -> service.link(manager, spaceId, request()));
        verify(audit, never()).record(any(), anyString(), any(), any());
    }

    @Test
    void answersMsg50WhenTheWorkspaceHasNoSite_AC_009_3() {
        when(jiraAccount.current()).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.link(manager, spaceId, request()))
                .isInstanceOfSatisfying(ConfluenceException.class, failure -> {
                    assertThat(failure.getCode()).isEqualTo("MSG50");
                    assertThat(failure.getErrorCode()).isEqualTo("NO_SITE");
                });
        verify(links, never()).saveAndFlush(any());
    }

    @Test
    void storesNoLinkWhenConfluenceRefusesTheAccount_AC_009_3() {
        doThrow(new ConfluenceException("UNAUTHORIZED", 401)).when(confluence).readSpace(any(), eq("SUP"));

        assertThatThrownBy(() -> service.link(manager, spaceId, request())).isInstanceOf(ConfluenceException.class);
        verify(links, never()).saveAndFlush(any());
        verify(audit, never()).record(any(), anyString(), any(), any());
    }

    @Test
    void refusesAUserWhoDoesNotManageTheSpace_AC_009_17() {
        when(access.managesSpace(manager, 7L)).thenReturn(false);

        assertThatThrownBy(() -> service.link(manager, spaceId, request()))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("MSG08");
        assertThatThrownBy(() -> service.unlink(manager, spaceId)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.replaceCredential(manager, spaceId, credential()))
                .isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(confluence, links, audit);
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

    @Test
    void answersMsg04ForTheCredentialOfAnUnlinkedSpace_AC_009_22() {
        assertNotLinked(() -> service.replaceCredential(manager, spaceId, credential()));
        verifyNoInteractions(confluence);
    }

    @Test
    void deletesTheDocumentsAndTheLinkAndAudits_AC_009_15_AC_009_16() {
        var link = link();
        when(links.lockBySpaceId(7L)).thenReturn(Optional.of(link));

        service.unlink(manager, spaceId);

        verify(links).deleteDocumentsOfSpace(7L);
        verify(links).delete(link);
        verify(audit)
                .record(
                        AuditAction.KNOWLEDGE_SOURCE_CHANGE,
                        "WIKI_SPACE",
                        spaceId,
                        Map.of("operation", "UNLINK", "source", "CONFLUENCE", "spaceKey", "SUP"));
    }

    @Test
    void answersMsg04WhenUnlinkingASpaceThatIsNotLinked_AC_009_15() {
        assertNotLinked(() -> service.unlink(manager, spaceId));
        verify(links, never()).deleteDocumentsOfSpace(7L);
    }

    @Test
    void queuesTheFirstSynchronisationAfterLinking_AC_009_2() {
        var stored = queuedLink();
        when(links.findBySpaceId(7L)).thenReturn(Optional.empty(), Optional.empty(), Optional.of(stored));
        when(links.reserve(eq(7L), any(), any())).thenReturn(1);

        service.link(manager, spaceId, request());

        verify(jobs).enqueueFromRequest(WikiConfluenceSyncJobHandler.TYPE, stored.getId());
    }

    @Test
    void keepsTheLinkWhenTheFirstSynchronisationCannotBeQueued_AC_009_2() {
        var stored = queuedLink();
        when(links.findBySpaceId(7L)).thenReturn(Optional.empty(), Optional.empty(), Optional.of(stored));
        when(links.reserve(eq(7L), any(), any())).thenReturn(1);
        when(jobs.enqueueFromRequest(any(), any())).thenThrow(new IllegalStateException("down"));

        assertThat(service.link(manager, spaceId, request())).isEqualTo(view);
        verify(links).release(stored.getId());
    }

    @Test
    void queuesOneSynchronisationOnSyncNow_AC_009_5() {
        var stored = queuedLink();
        when(links.findBySpaceId(7L)).thenReturn(Optional.of(stored));
        when(links.reserve(eq(7L), any(), any())).thenReturn(1);

        service.requestSync(manager, spaceId);

        verify(jobs).enqueueFromRequest(WikiConfluenceSyncJobHandler.TYPE, stored.getId());
    }

    @Test
    void queuesNoSecondSynchronisationWhileOneIsQueuedOrRunning_AC_009_6() {
        var stored = queuedLink();
        when(links.findBySpaceId(7L)).thenReturn(Optional.of(stored));

        service.requestSync(manager, spaceId);

        verifyNoInteractions(jobs);
    }

    @Test
    void answersMsg04ForSyncNowOnAnUnlinkedSpace_AC_009_6() {
        assertNotLinked(() -> service.requestSync(manager, spaceId));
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
    void queuesEverySyncableSpaceOnTheRecurringRun_AC_009_5() {
        var first = queuedLink();
        var second = queuedLink();
        when(links.findSyncableSpaces()).thenReturn(java.util.List.of(7L, 8L));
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
        return link;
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

    private static void assertNotLinked(Runnable action) {
        assertThatThrownBy(action::run)
                .isInstanceOfSatisfying(NotFoundException.class, failure -> assertThat(failure.getCode())
                        .isEqualTo("MSG04"));
    }
}
