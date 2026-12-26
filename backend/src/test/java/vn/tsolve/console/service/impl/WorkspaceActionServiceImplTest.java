package vn.tsolve.console.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Stream;
import org.assertj.core.api.ThrowingConsumer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.BeanFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.PlatformTransactionManager;
import vn.tsolve.common.exception.BusinessRuleException;
import vn.tsolve.common.exception.FieldMessageCodeException;
import vn.tsolve.console.dto.InvitationResent;
import vn.tsolve.console.dto.OperatorAuditRecord;
import vn.tsolve.console.dto.WorkspaceActionRequest;
import vn.tsolve.console.dto.WorkspaceActionResult;
import vn.tsolve.console.entity.AuditTargetType;
import vn.tsolve.console.exception.WorkspaceActionException;
import vn.tsolve.console.repository.WorkspaceActionRepository;
import vn.tsolve.console.service.OperatorAuditService;
import vn.tsolve.identity.service.WorkspaceAccountReader;
import vn.tsolve.platform.dto.WorkspaceStatus;
import vn.tsolve.platform.exception.WorkspaceRuleException;
import vn.tsolve.platform.service.WorkspaceProvisioning;
import vn.tsolve.worker.dto.OutboundEmail;
import vn.tsolve.worker.service.EmailOutboxService;

class WorkspaceActionServiceImplTest {
    private static final Instant NOW = Instant.parse("2026-12-18T10:00:00Z");

    private final UUID id = UUID.randomUUID();
    private final WorkspaceActionRepository repository = mock(WorkspaceActionRepository.class);
    private final WorkspaceProvisioning provisioning = mock(WorkspaceProvisioning.class);
    private final OperatorAuditService audit = mock(OperatorAuditService.class);
    private final WorkspaceAccountReader accounts = mock(WorkspaceAccountReader.class);
    private final EmailOutboxService outbox = mock(EmailOutboxService.class);

    @SuppressWarnings("unchecked")
    private final ObjectProvider<EmailOutboxService> outboxes = mock(ObjectProvider.class);

    @SuppressWarnings("unchecked")
    private WorkspaceActionServiceImpl service() {
        var clocks = (ObjectProvider<Clock>) mock(ObjectProvider.class);
        when(clocks.getIfAvailable(any())).thenReturn(Clock.fixed(NOW, ZoneOffset.UTC));
        var beans = mock(BeanFactory.class);
        when(beans.getBean("registryTransactionManager", PlatformTransactionManager.class))
                .thenReturn(mock(PlatformTransactionManager.class));
        when(outboxes.getObject()).thenReturn(outbox);
        return new WorkspaceActionServiceImpl(repository, provisioning, audit, accounts, outboxes, clocks, beans);
    }

    static Stream<Arguments> composedEmails() {
        return Stream.of(
                Arguments.of(
                        WorkspaceStatus.SUSPENDED,
                        new WorkspaceActionRequest("LOAD", "Spike", true, 1),
                        "Your T-Solve workspace acme was suspended",
                        "Reason: Load affecting other Workspaces\nNote: Spike"),
                Arguments.of(
                        WorkspaceStatus.ACTIVE,
                        new WorkspaceActionRequest("SECURITY", null, true, 1),
                        "Your T-Solve workspace acme is active again",
                        "Reason: Security incident\n\nContact"),
                Arguments.of(
                        WorkspaceStatus.SUSPENDED,
                        new WorkspaceActionRequest("COMPANY_REQUEST", "  ", true, 1),
                        "Your T-Solve workspace acme was suspended",
                        "Reason: Requested by the company\n\nContact"),
                Arguments.of(
                        WorkspaceStatus.SUSPENDED,
                        new WorkspaceActionRequest("TERMS", null, true, 1),
                        "Your T-Solve workspace acme was suspended",
                        "Reason: Terms violation"),
                Arguments.of(
                        WorkspaceStatus.SUSPENDED,
                        new WorkspaceActionRequest("OTHER", "Details", true, 1),
                        "Your T-Solve workspace acme was suspended",
                        "Reason: Other\nNote: Details"),
                Arguments.of(
                        WorkspaceStatus.ACTIVE,
                        new WorkspaceActionRequest("LOAD", "Hidden", false, 1),
                        "Your T-Solve workspace acme is active again",
                        "for operational reasons."));
    }

    @ParameterizedTest
    @MethodSource("composedEmails")
    void composesWorkspaceActionEmail_AC_008_4(
            WorkspaceStatus status, WorkspaceActionRequest request, String expectedSubject, String expectedSnippet) {
        var email = WorkspaceActionEmail.compose("acme", status, NOW, request);
        var outbound = email.to("admin@acme.test");

        assertThat(email.subject()).isEqualTo(expectedSubject);
        assertThat(email.body())
                .contains("at 18 Dec 2026, 17:00 (GMT+7)", expectedSnippet)
                .doesNotContain(NOW.toString());
        assertThat(outbound).isEqualTo(new OutboundEmail("admin@acme.test", email.subject(), email.body(), null));
    }

    @Test
    void formatsWorkspaceActionTime_AC_008_3_BUG_653() {
        var request = new WorkspaceActionRequest("SECURITY", null, true, 1);
        var suspendedAt = Instant.parse("2026-12-25T12:49:55.390035160Z");
        var reactivatedAt = Instant.parse("2026-12-25T17:05:00Z");

        var suspension = WorkspaceActionEmail.compose("acme", WorkspaceStatus.SUSPENDED, suspendedAt, request);
        var reactivation = WorkspaceActionEmail.compose("acme", WorkspaceStatus.ACTIVE, reactivatedAt, request);

        assertThat(suspension.body())
                .startsWith("Your T-Solve workspace acme was suspended at 25 Dec 2026, 19:49 (GMT+7).");
        assertThat(reactivation.body())
                .startsWith("Your T-Solve workspace acme is active again at 26 Dec 2026, 00:05 (GMT+7).");
    }

    @Test
    void rejectsUnknownEmailReasonCode() {
        var request = new WorkspaceActionRequest("UNKNOWN", null, true, 1);

        assertThatThrownBy(() -> WorkspaceActionEmail.compose("acme", WorkspaceStatus.SUSPENDED, NOW, request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Unknown workspace action reason");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"   "})
    void rejectsOtherReasonWithoutNote_AC_008_1_AC_008_2(String note) {
        var request = new WorkspaceActionRequest("OTHER", note, true, 1);

        assertThatThrownBy(() -> service().changeStatus(id, WorkspaceStatus.SUSPENDED, request, "op@tsolve.io.vn"))
                .isInstanceOfSatisfying(FieldMessageCodeException.class, e -> {
                    assertThat(e.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(e.getCode()).isEqualTo("MSG01");
                    assertThat(e.getField()).isEqualTo("note");
                });
        verifyNoInteractions(repository, provisioning, audit, accounts, outboxes);
    }

    static Stream<Arguments> statusChanges() {
        Consumer<WorkspaceProvisioning> suspended =
                provisioning -> verify(provisioning).suspend("acme");
        Consumer<WorkspaceProvisioning> reactivated =
                provisioning -> verify(provisioning).reactivate("acme");
        return Stream.of(
                Arguments.of(
                        WorkspaceStatus.SUSPENDED,
                        new WorkspaceActionRequest("OTHER", "Abuse", true, 1),
                        "WORKSPACE_SUSPENDED",
                        suspended,
                        List.of("a@acme.test", "b@acme.test"),
                        1,
                        "Your T-Solve workspace acme was suspended",
                        "Note: Abuse"),
                Arguments.of(
                        WorkspaceStatus.ACTIVE,
                        new WorkspaceActionRequest("LOAD", null, false, 2),
                        "WORKSPACE_REACTIVATED",
                        reactivated,
                        List.of("a@acme.test"),
                        1,
                        "Your T-Solve workspace acme is active again",
                        "for operational reasons."),
                Arguments.of(
                        WorkspaceStatus.ACTIVE,
                        new WorkspaceActionRequest("LOAD", null, false, 2),
                        "WORKSPACE_REACTIVATED",
                        reactivated,
                        List.of(),
                        0,
                        null,
                        null));
    }

    @ParameterizedTest
    @MethodSource("statusChanges")
    void changesStatusAuditsAndNotifiesEveryAdmin_AC_008_1_AC_008_2_AC_008_4(
            WorkspaceStatus target,
            WorkspaceActionRequest request,
            String action,
            Consumer<WorkspaceProvisioning> provisioned,
            List<String> admins,
            int outboxLookups,
            String subject,
            String text) {
        int version = request.version();
        when(repository.claim(id, version, target))
                .thenReturn(Optional.of(new WorkspaceActionRepository.Claim("acme", "Acme", version)));
        when(accounts.activeAdminEmails(id)).thenReturn(admins);

        var result = service().changeStatus(id, target, request, "op@tsolve.io.vn");

        assertThat(result).isEqualTo(new WorkspaceActionResult(target, version + 1, true));
        provisioned.accept(provisioning);
        verifyNoMoreInteractions(provisioning);
        verify(audit)
                .record(new OperatorAuditRecord(
                        "op@tsolve.io.vn",
                        action,
                        AuditTargetType.WORKSPACE,
                        id,
                        "Acme",
                        "acme",
                        null,
                        request.reasonCode(),
                        request.note(),
                        request.shareReason(),
                        "DONE",
                        null));
        verify(outboxes, times(outboxLookups)).getObject();
        verifyNoMoreInteractions(outboxes);
        var sent = ArgumentCaptor.forClass(OutboundEmail.class);
        verify(outbox, times(admins.size())).queuePlatform(sent.capture());
        assertThat(sent.getAllValues()).extracting(OutboundEmail::recipient).containsExactlyElementsOf(admins);
        assertThat(sent.getAllValues()).allSatisfy(mail -> {
            assertThat(mail.subject()).isEqualTo(subject);
            assertThat(mail.bodyText())
                    .contains("at 18 Dec 2026, 17:00 (GMT+7)", text)
                    .doesNotContain(NOW.toString());
        });
    }

    static Stream<Arguments> emailsNotQueued() {
        Consumer<WorkspaceActionServiceImplTest> lookupFails = test ->
                when(test.accounts.activeAdminEmails(test.id)).thenThrow(new IllegalStateException("tenant db down"));
        Consumer<WorkspaceActionServiceImplTest> firstDeliveryFails = test -> {
            when(test.accounts.activeAdminEmails(test.id)).thenReturn(List.of("first@acme.test", "second@acme.test"));
            when(test.outbox.queuePlatform(any()))
                    .thenThrow(new IllegalStateException("smtp"))
                    .thenReturn(UUID.randomUUID());
        };
        return Stream.of(Arguments.of(lookupFails, 0, 0), Arguments.of(firstDeliveryFails, 1, 2));
    }

    @ParameterizedTest
    @MethodSource("emailsNotQueued")
    void returnsEmailNotQueuedWhenLookupOrADeliveryFails_AC_008_4(
            Consumer<WorkspaceActionServiceImplTest> failure, int outboxLookups, int queueCalls) {
        var request = new WorkspaceActionRequest("LOAD", null, false, 1);
        when(repository.claim(id, 1, WorkspaceStatus.SUSPENDED))
                .thenReturn(Optional.of(new WorkspaceActionRepository.Claim("acme", "Acme", 1)));
        failure.accept(this);

        var result = service().changeStatus(id, WorkspaceStatus.SUSPENDED, request, "op@tsolve.io.vn");

        assertThat(result).isEqualTo(new WorkspaceActionResult(WorkspaceStatus.SUSPENDED, 2, false));
        verify(outboxes, times(outboxLookups)).getObject();
        verifyNoMoreInteractions(outboxes);
        verify(outbox, times(queueCalls)).queuePlatform(any());
    }

    static Stream<Arguments> changeStatusFailures() {
        Consumer<WorkspaceActionServiceImplTest> missing = test -> {
            when(test.repository.claim(test.id, 1, WorkspaceStatus.SUSPENDED)).thenReturn(Optional.empty());
            when(test.repository.conflict(test.id)).thenReturn(Optional.empty());
        };
        Consumer<WorkspaceActionServiceImplTest> alreadyChanged = test -> {
            when(test.repository.claim(test.id, 1, WorkspaceStatus.SUSPENDED)).thenReturn(Optional.empty());
            var conflict = new WorkspaceActionRepository.Conflict("SUSPENDED", "other@tsolve.io.vn", NOW);
            when(test.repository.conflict(test.id)).thenReturn(Optional.of(conflict));
        };
        Consumer<WorkspaceActionServiceImplTest> provisioningThrows = test -> {
            when(test.repository.claim(test.id, 1, WorkspaceStatus.SUSPENDED))
                    .thenReturn(Optional.of(new WorkspaceActionRepository.Claim("acme", "Acme", 1)));
            doThrow(new IllegalStateException("keycloak down"))
                    .when(test.provisioning)
                    .suspend("acme");
        };
        return Stream.of(
                Arguments.of(missing, HttpStatus.NOT_FOUND, Map.of(), 0),
                Arguments.of(
                        alreadyChanged,
                        HttpStatus.CONFLICT,
                        Map.of("status", "SUSPENDED", "operator", "other@tsolve.io.vn", "at", NOW.toString()),
                        0),
                Arguments.of(provisioningThrows, HttpStatus.BAD_GATEWAY, Map.of(), 1));
    }

    @ParameterizedTest
    @MethodSource("changeStatusFailures")
    void failsChangeStatusWithoutAuditOrEmail_AC_008_3(
            Consumer<WorkspaceActionServiceImplTest> arrange,
            HttpStatus status,
            Map<String, Object> params,
            int suspendCalls) {
        var request = new WorkspaceActionRequest("LOAD", null, false, 1);
        arrange.accept(this);

        assertThatThrownBy(() -> service().changeStatus(id, WorkspaceStatus.SUSPENDED, request, "op@tsolve.io.vn"))
                .isInstanceOfSatisfying(WorkspaceActionException.class, e -> {
                    assertThat(e.getStatus()).isEqualTo(status);
                    assertThat(e.getCode()).isEqualTo("MSG06");
                    assertThat(e.getParams()).isEqualTo(params);
                });
        verify(provisioning, times(suspendCalls)).suspend("acme");
        verifyNoMoreInteractions(provisioning);
        verifyNoInteractions(audit, accounts, outboxes);
    }

    @Test
    void resendsFirstAdminInvitationAndAudits_AC_009_2() {
        UUID firstAdmin = UUID.randomUUID();
        when(repository.find(id))
                .thenReturn(Optional.of(new WorkspaceActionRepository.Found("acme", "Acme", firstAdmin)));
        when(accounts.hasAdminSignedIn(id)).thenReturn(false);
        when(accounts.accountEmail(id, firstAdmin)).thenReturn("admin@acme.test");

        assertThat(service().resendFirstAdminInvitation(id, "op@tsolve.io.vn"))
                .isEqualTo(new InvitationResent("admin@acme.test"));
        verify(audit)
                .record(new OperatorAuditRecord(
                        "op@tsolve.io.vn",
                        "INVITATION_RESENT",
                        AuditTargetType.WORKSPACE,
                        id,
                        "Acme",
                        "acme",
                        null,
                        null,
                        null,
                        false,
                        "DONE",
                        null));
        verify(provisioning).resendFirstAdminInvitation("acme");
    }

    static Stream<Arguments> resendFailures() {
        UUID firstAdmin = UUID.randomUUID();
        var found = Optional.of(new WorkspaceActionRepository.Found("acme", "Acme", firstAdmin));
        Consumer<WorkspaceActionServiceImplTest> unknown =
                test -> when(test.repository.find(test.id)).thenReturn(Optional.empty());
        Consumer<WorkspaceActionServiceImplTest> noFirstAdmin = test -> when(test.repository.find(test.id))
                .thenReturn(Optional.of(new WorkspaceActionRepository.Found("acme", "Acme", null)));
        Consumer<WorkspaceActionServiceImplTest> accountReadFails = test -> {
            when(test.repository.find(test.id)).thenReturn(found);
            when(test.accounts.hasAdminSignedIn(test.id)).thenThrow(new IllegalStateException("db down"));
        };
        Consumer<WorkspaceActionServiceImplTest> signedIn = test -> {
            when(test.repository.find(test.id)).thenReturn(found);
            when(test.accounts.hasAdminSignedIn(test.id)).thenReturn(true);
        };
        Function<RuntimeException, Consumer<WorkspaceActionServiceImplTest>> sendFails = failure -> test -> {
            when(test.repository.find(test.id)).thenReturn(found);
            when(test.accounts.hasAdminSignedIn(test.id)).thenReturn(false);
            when(test.accounts.accountEmail(test.id, firstAdmin)).thenReturn("admin@acme.test");
            doThrow(failure).when(test.provisioning).resendFirstAdminInvitation("acme");
        };
        var alreadySignedIn = new WorkspaceRuleException("MSG140", "workspace", "already signed in");
        ThrowingConsumer<Throwable> sameRule = e -> assertThat(e).isSameAs(alreadySignedIn);
        ThrowingConsumer<Throwable> msg140 = e -> assertThat(e)
                .isInstanceOfSatisfying(BusinessRuleException.class, refused -> assertThat(refused.getCode())
                        .isEqualTo("MSG140"));
        return Stream.of(
                Arguments.of(unknown, actionFailure(HttpStatus.NOT_FOUND), 0, 0),
                Arguments.of(noFirstAdmin, actionFailure(HttpStatus.CONFLICT), 0, 0),
                Arguments.of(accountReadFails, actionFailure(HttpStatus.BAD_GATEWAY), 0, 0),
                Arguments.of(signedIn, msg140, 0, 0),
                Arguments.of(sendFails.apply(alreadySignedIn), sameRule, 1, 1),
                Arguments.of(
                        sendFails.apply(new WorkspaceRuleException("MSG06", "workspace", "other rule")),
                        actionFailure(HttpStatus.BAD_GATEWAY),
                        1,
                        1),
                Arguments.of(
                        sendFails.apply(new IllegalStateException("smtp failure")),
                        actionFailure(HttpStatus.BAD_GATEWAY),
                        1,
                        1));
    }

    private static ThrowingConsumer<Throwable> actionFailure(HttpStatus status) {
        return thrown -> assertThat(thrown).isInstanceOfSatisfying(WorkspaceActionException.class, e -> {
            assertThat(e.getStatus()).isEqualTo(status);
            assertThat(e.getCode()).isEqualTo("MSG06");
        });
    }

    @ParameterizedTest
    @MethodSource("resendFailures")
    void rejectsOrFailsResend_AC_009_3(
            Consumer<WorkspaceActionServiceImplTest> arrange,
            ThrowingConsumer<Throwable> expected,
            int auditCalls,
            int sendCalls) {
        arrange.accept(this);

        assertThatThrownBy(() -> service().resendFirstAdminInvitation(id, "op@tsolve.io.vn"))
                .satisfies(expected);
        verify(audit, times(auditCalls)).record(any());
        verifyNoMoreInteractions(audit);
        verify(provisioning, times(sendCalls)).resendFirstAdminInvitation("acme");
        verifyNoMoreInteractions(provisioning);
    }
}
