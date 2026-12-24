package vn.tsolve.notification.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.SimpleTransactionStatus;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.identity.account.service.AccountLookupService;
import vn.tsolve.notification.dto.NotificationStored;
import vn.tsolve.notification.dto.NotificationTarget;
import vn.tsolve.notification.dto.NotificationTargetType;
import vn.tsolve.notification.dto.NotificationType;
import vn.tsolve.platform.dto.WorkspaceStatus;
import vn.tsolve.platform.dto.WorkspaceSummary;
import vn.tsolve.platform.service.WorkspaceCatalog;
import vn.tsolve.tracker.dto.JiraAccount;
import vn.tsolve.tracker.service.JiraServiceAccount;
import vn.tsolve.worker.dto.OutboundEmail;
import vn.tsolve.worker.service.EmailOutboxService;

@ExtendWith(OutputCaptureExtension.class)
class NotificationEmailEnqueuerTest {

    private static final UUID WORKSPACE = UUID.randomUUID();
    private static final Instant CREATED = Instant.parse("2026-11-14T18:42:00Z");
    private static final String TARGET_ID = UUID.randomUUID().toString();
    private static final NotificationTarget TARGET =
            new NotificationTarget(NotificationTargetType.SOLUTION, TARGET_ID, "Fix login", "SRC-1", "JIRA-7", "Ops");

    private final TenantContext tenant = mock(TenantContext.class);
    private final AccountLookupService accounts = mock(AccountLookupService.class);
    private final EmailOutboxService outbox = mock(EmailOutboxService.class);
    private final WorkspaceCatalog catalog = mock(WorkspaceCatalog.class);
    private final JiraServiceAccount jira = mock(JiraServiceAccount.class);
    private final PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);

    private NotificationEmailEnqueuer enqueuer(boolean withOutbox, boolean withCatalog) {
        var outboxFactory = new StaticListableBeanFactory();
        if (withOutbox) {
            outboxFactory.addBean("outbox", outbox);
        }
        var catalogFactory = new StaticListableBeanFactory();
        if (withCatalog) {
            catalogFactory.addBean("catalog", catalog);
        }
        return new NotificationEmailEnqueuer(
                outboxFactory.getBeanProvider(EmailOutboxService.class),
                tenant,
                accounts,
                catalogFactory.getBeanProvider(WorkspaceCatalog.class),
                jira,
                transactions,
                "https://{slug}.tsolve.test");
    }

    private void runTenantAndReadTxInline() {
        doAnswer(call -> {
                    call.getArgument(1, Runnable.class).run();
                    return null;
                })
                .when(tenant)
                .runIn(any(UUID.class), any(Runnable.class));
        when(transactions.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
    }

    private static NotificationStored.Entry entry(UUID id, UUID recipientId, NotificationType type, String text) {
        return new NotificationStored.Entry(id, recipientId, type, TARGET, text, CREATED);
    }

    @Test
    void AC_005_6_logsOnlyTypeAndIdWhenJobQueueingIsDisabledInTheProcess(CapturedOutput output) {
        runTenantAndReadTxInline();
        var id = UUID.randomUUID();
        var target = new NotificationTarget(
                NotificationTargetType.SOLUTION, TARGET_ID, "Private title", "SRC-1", null, null);

        enqueuer(false, false)
                .onStored(new NotificationStored(
                        WORKSPACE,
                        List.of(
                                new NotificationStored.Entry(
                                        id,
                                        UUID.randomUUID(),
                                        NotificationType.SOLUTION_REJECTED,
                                        target,
                                        "Secret",
                                        Instant.now()),
                                new NotificationStored.Entry(
                                        UUID.randomUUID(),
                                        UUID.randomUUID(),
                                        NotificationType.SOLUTION_APPROVED,
                                        target,
                                        null,
                                        Instant.now()))));

        assertThat(output.getAll())
                .contains("SOLUTION_REJECTED", id.toString())
                .doesNotContain("Private title", "Secret", "SOLUTION_APPROVED");
        verifyNoInteractions(accounts, catalog, jira);
    }

    @Test
    void AC_005_1_skipsNonEmailNotificationsWithoutTouchingCollaborators() {
        var entry = entry(UUID.randomUUID(), UUID.randomUUID(), NotificationType.SOLUTION_APPROVED, null);

        enqueuer(true, true).onStored(new NotificationStored(WORKSPACE, List.of(entry)));

        verifyNoInteractions(tenant, outbox, accounts, catalog, jira, transactions);
    }

    @Test
    void AC_005_5_AC_005_10_populatesWorkspaceOriginNameAndJiraSiteInReadOnlyNewTransaction() {
        runTenantAndReadTxInline();
        var recipientId = UUID.randomUUID();
        when(catalog.findById(WORKSPACE))
                .thenReturn(Optional.of(new WorkspaceSummary(
                        WORKSPACE,
                        "acme",
                        "Acme Corp",
                        WorkspaceStatus.ACTIVE,
                        "acme.test",
                        Optional.empty(),
                        Optional.empty(),
                        Optional.empty())));
        when(jira.current()).thenReturn(Optional.of(new JiraAccount("https://jira.example.test", "cloud", "tok")));
        when(accounts.findActive(recipientId))
                .thenReturn(Optional.of(new TSolveUser(recipientId, "linh@example.test", "Linh", Set.of())));

        var item = entry(UUID.randomUUID(), recipientId, NotificationType.SOLUTION_REJECTED, "Needs fix");

        enqueuer(true, true).onStored(new NotificationStored(WORKSPACE, List.of(item)));

        var txDef = ArgumentCaptor.forClass(TransactionDefinition.class);
        verify(transactions).getTransaction(txDef.capture());
        assertThat(txDef.getValue().getPropagationBehavior()).isEqualTo(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        assertThat(txDef.getValue().isReadOnly()).isTrue();

        var sent = ArgumentCaptor.forClass(OutboundEmail.class);
        verify(outbox).queue(sent.capture());
        assertThat(sent.getValue().recipient()).isEqualTo("linh@example.test");
        assertThat(sent.getValue().bodyHtml())
                .contains(
                        "Acme Corp",
                        "https://acme.tsolve.test/tickets/" + TARGET_ID,
                        "https://jira.example.test/browse/JIRA-7");
    }

    @Test
    void AC_005_6_queuesEmailWithoutLinksWhenCatalogAndJiraLookupsThrow() {
        runTenantAndReadTxInline();
        var recipientId = UUID.randomUUID();
        when(catalog.findById(WORKSPACE)).thenThrow(new IllegalStateException("registry down"));
        when(jira.current()).thenThrow(new IllegalStateException("jira down"));
        when(accounts.findActive(recipientId))
                .thenReturn(Optional.of(new TSolveUser(recipientId, "linh@example.test", "Linh", Set.of())));

        var item = entry(UUID.randomUUID(), recipientId, NotificationType.SOLUTION_REJECTED, "Needs fix");

        enqueuer(true, true).onStored(new NotificationStored(WORKSPACE, List.of(item)));

        var sent = ArgumentCaptor.forClass(OutboundEmail.class);
        verify(outbox).queue(sent.capture());
        assertThat(sent.getValue().recipient()).isEqualTo("linh@example.test");
        assertThat(sent.getValue().bodyHtml()).doesNotContain("Open in T-Solve", "Update in Jira", "workspace");
    }

    @ParameterizedTest
    @MethodSource("skippedRecipients")
    void AC_007_4_skipsInactiveOrBlankEmailRecipientAndContinuesToNext(Optional<TSolveUser> skippedRecipient) {
        runTenantAndReadTxInline();
        var skippedId = UUID.randomUUID();
        var activeId = UUID.randomUUID();
        when(accounts.findActive(skippedId)).thenReturn(skippedRecipient);
        when(accounts.findActive(activeId))
                .thenReturn(Optional.of(new TSolveUser(activeId, "active@example.test", "Active", Set.of())));

        enqueuer(true, false)
                .onStored(new NotificationStored(
                        WORKSPACE,
                        List.of(
                                entry(UUID.randomUUID(), skippedId, NotificationType.SOLUTION_REJECTED, "First"),
                                entry(UUID.randomUUID(), activeId, NotificationType.SOLUTION_REJECTED, "Second"))));

        var sent = ArgumentCaptor.forClass(OutboundEmail.class);
        verify(outbox).queue(sent.capture());
        assertThat(sent.getValue().recipient()).isEqualTo("active@example.test");
    }

    private static Stream<Arguments> skippedRecipients() {
        return Stream.of(
                Arguments.of(Optional.empty()),
                Arguments.of(Optional.of(new TSolveUser(UUID.randomUUID(), "   ", "Blank", Set.of()))));
    }
}
