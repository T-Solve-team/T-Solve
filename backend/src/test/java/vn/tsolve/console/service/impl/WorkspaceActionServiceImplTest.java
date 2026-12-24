package vn.tsolve.console.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;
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
        assertThat(email.body()).contains(NOW.toString(), expectedSnippet);
        assertThat(outbound).isEqualTo(new OutboundEmail("admin@acme.test", email.subject(), email.body(), null));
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

    @Test
    void suspendsWorkspaceAuditsAndNotifiesAdmins_AC_008_1_AC_008_4() {
        var request = new WorkspaceActionRequest("OTHER", "Abuse", true, 1);
        when(repository.claim(id, 1, WorkspaceStatus.SUSPENDED))
                .thenReturn(Optional.of(new WorkspaceActionRepository.Claim("acme", "Acme", 1)));
        when(accounts.activeAdminEmails(id)).thenReturn(List.of("a@acme.test", "b@acme.test"));

        var result = service().changeStatus(id, WorkspaceStatus.SUSPENDED, request, "op@tsolve.io.vn");

        assertThat(result).isEqualTo(new WorkspaceActionResult(WorkspaceStatus.SUSPENDED, 2, true));
        verify(provisioning).suspend("acme");
        verify(audit)
                .record(new OperatorAuditRecord(
                        "op@tsolve.io.vn",
                        "WORKSPACE_SUSPENDED",
                        AuditTargetType.WORKSPACE,
                        id,
                        "Acme",
                        "acme",
                        null,
                        "OTHER",
                        "Abuse",
                        true,
                        "DONE",
                        null));
        var sent = ArgumentCaptor.forClass(OutboundEmail.class);
        verify(outbox, times(2)).queuePlatform(sent.capture());
        assertThat(sent.getAllValues())
                .extracting(OutboundEmail::recipient)
                .containsExactly("a@acme.test", "b@acme.test");
    }

    @Test
    void reactivatesWorkspaceAuditsAndSkipsOutboxWithoutAdmins_AC_008_2_AC_008_4() {
        var request = new WorkspaceActionRequest("LOAD", null, false, 2);
        when(repository.claim(id, 2, WorkspaceStatus.ACTIVE))
                .thenReturn(Optional.of(new WorkspaceActionRepository.Claim("acme", "Acme", 2)));
        when(accounts.activeAdminEmails(id)).thenReturn(List.of());

        var result = service().changeStatus(id, WorkspaceStatus.ACTIVE, request, "op@tsolve.io.vn");

        assertThat(result).isEqualTo(new WorkspaceActionResult(WorkspaceStatus.ACTIVE, 3, true));
        verify(provisioning).reactivate("acme");
        verify(audit)
                .record(new OperatorAuditRecord(
                        "op@tsolve.io.vn",
                        "WORKSPACE_REACTIVATED",
                        AuditTargetType.WORKSPACE,
                        id,
                        "Acme",
                        "acme",
                        null,
                        "LOAD",
                        null,
                        false,
                        "DONE",
                        null));
        verifyNoInteractions(outboxes);
    }

    @Test
    void returnsEmailNotQueuedWhenAdminLookupFails_AC_008_4() {
        var request = new WorkspaceActionRequest("LOAD", null, false, 1);
        when(repository.claim(id, 1, WorkspaceStatus.SUSPENDED))
                .thenReturn(Optional.of(new WorkspaceActionRepository.Claim("acme", "Acme", 1)));
        when(accounts.activeAdminEmails(id)).thenThrow(new IllegalStateException("tenant db down"));

        var result = service().changeStatus(id, WorkspaceStatus.SUSPENDED, request, "op@tsolve.io.vn");

        assertThat(result).isEqualTo(new WorkspaceActionResult(WorkspaceStatus.SUSPENDED, 2, false));
        verifyNoInteractions(outboxes);
    }

    @Test
    void returnsEmailNotQueuedWhenSecondAdminDeliveryFails_AC_008_4() {
        var request = new WorkspaceActionRequest("LOAD", null, false, 1);
        when(repository.claim(id, 1, WorkspaceStatus.SUSPENDED))
                .thenReturn(Optional.of(new WorkspaceActionRepository.Claim("acme", "Acme", 1)));
        when(accounts.activeAdminEmails(id)).thenReturn(List.of("first@acme.test", "second@acme.test"));
        when(outbox.queuePlatform(any())).thenReturn(UUID.randomUUID()).thenThrow(new IllegalStateException("smtp"));

        var result = service().changeStatus(id, WorkspaceStatus.SUSPENDED, request, "op@tsolve.io.vn");

        assertThat(result).isEqualTo(new WorkspaceActionResult(WorkspaceStatus.SUSPENDED, 2, false));
        verify(outbox, times(2)).queuePlatform(any());
    }

    @Test
    void failsChangeStatusWith404WhenWorkspaceMissing_AC_008_3() {
        var request = new WorkspaceActionRequest("LOAD", null, false, 1);
        when(repository.claim(id, 1, WorkspaceStatus.SUSPENDED)).thenReturn(Optional.empty());
        when(repository.conflict(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service().changeStatus(id, WorkspaceStatus.SUSPENDED, request, "op@tsolve.io.vn"))
                .isInstanceOfSatisfying(WorkspaceActionException.class, e -> {
                    assertThat(e.getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
                    assertThat(e.getCode()).isEqualTo("MSG06");
                });
        verifyNoInteractions(provisioning, audit, accounts, outboxes);
    }

    @Test
    void failsChangeStatusWith409ConflictDetails_AC_008_3() {
        var request = new WorkspaceActionRequest("LOAD", null, false, 1);
        when(repository.claim(id, 1, WorkspaceStatus.SUSPENDED)).thenReturn(Optional.empty());
        var conflict = new WorkspaceActionRepository.Conflict("SUSPENDED", "other@tsolve.io.vn", NOW);
        when(repository.conflict(id)).thenReturn(Optional.of(conflict));

        assertThatThrownBy(() -> service().changeStatus(id, WorkspaceStatus.SUSPENDED, request, "op@tsolve.io.vn"))
                .isInstanceOfSatisfying(WorkspaceActionException.class, e -> {
                    assertThat(e.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(e.getParams())
                            .isEqualTo(Map.of(
                                    "status", "SUSPENDED", "operator", "other@tsolve.io.vn", "at", NOW.toString()));
                });
        verifyNoInteractions(provisioning, audit, accounts, outboxes);
    }

    @Test
    void failsChangeStatusWith502WhenProvisioningThrows_AC_008_3() {
        var request = new WorkspaceActionRequest("LOAD", null, false, 1);
        when(repository.claim(id, 1, WorkspaceStatus.SUSPENDED))
                .thenReturn(Optional.of(new WorkspaceActionRepository.Claim("acme", "Acme", 1)));
        doThrow(new IllegalStateException("keycloak down")).when(provisioning).suspend("acme");

        assertThatThrownBy(() -> service().changeStatus(id, WorkspaceStatus.SUSPENDED, request, "op@tsolve.io.vn"))
                .isInstanceOfSatisfying(WorkspaceActionException.class, e -> {
                    assertThat(e.getStatus()).isEqualTo(HttpStatus.BAD_GATEWAY);
                    assertThat(e.getCode()).isEqualTo("MSG06");
                });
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

    static Stream<Arguments> resendPreconditionFailures() {
        return Stream.of(
                Arguments.of(Optional.empty(), false, HttpStatus.NOT_FOUND),
                Arguments.of(
                        Optional.of(new WorkspaceActionRepository.Found("acme", "Acme", null)),
                        false,
                        HttpStatus.CONFLICT),
                Arguments.of(
                        Optional.of(new WorkspaceActionRepository.Found("acme", "Acme", UUID.randomUUID())),
                        true,
                        HttpStatus.BAD_GATEWAY));
    }

    @ParameterizedTest
    @MethodSource("resendPreconditionFailures")
    void rejectsResendWithWorkspaceActionExceptionBeforeAudit_AC_009_3(
            Optional<WorkspaceActionRepository.Found> found, boolean accountReadFails, HttpStatus expectedStatus) {
        when(repository.find(id)).thenReturn(found);
        if (accountReadFails) {
            when(accounts.hasAdminSignedIn(id)).thenThrow(new IllegalStateException("db down"));
        }

        assertThatThrownBy(() -> service().resendFirstAdminInvitation(id, "op@tsolve.io.vn"))
                .isInstanceOfSatisfying(WorkspaceActionException.class, e -> {
                    assertThat(e.getStatus()).isEqualTo(expectedStatus);
                    assertThat(e.getCode()).isEqualTo("MSG06");
                });
        verifyNoInteractions(audit, provisioning);
    }

    @Test
    void rejectsResendWithMsg140WhenAdminAlreadySignedIn_AC_009_3() {
        when(repository.find(id))
                .thenReturn(Optional.of(new WorkspaceActionRepository.Found("acme", "Acme", UUID.randomUUID())));
        when(accounts.hasAdminSignedIn(id)).thenReturn(true);

        assertThatThrownBy(() -> service().resendFirstAdminInvitation(id, "op@tsolve.io.vn"))
                .isInstanceOfSatisfying(BusinessRuleException.class, e -> {
                    assertThat(e.getCode()).isEqualTo("MSG140");
                });
        verifyNoInteractions(audit, provisioning);
    }

    @Test
    void rethrowsMsg140RuleFailureFromProvisioningOnResend_AC_009_3() {
        UUID firstAdmin = UUID.randomUUID();
        when(repository.find(id))
                .thenReturn(Optional.of(new WorkspaceActionRepository.Found("acme", "Acme", firstAdmin)));
        when(accounts.hasAdminSignedIn(id)).thenReturn(false);
        when(accounts.accountEmail(id, firstAdmin)).thenReturn("admin@acme.test");
        var rule = new WorkspaceRuleException("MSG140", "workspace", "already signed in");
        doThrow(rule).when(provisioning).resendFirstAdminInvitation("acme");

        assertThatThrownBy(() -> service().resendFirstAdminInvitation(id, "op@tsolve.io.vn"))
                .isSameAs(rule);
    }

    static Stream<Arguments> resendProvisioningFailures() {
        return Stream.of(
                Arguments.of(new WorkspaceRuleException("MSG06", "workspace", "other rule")),
                Arguments.of(new IllegalStateException("smtp failure")));
    }

    @ParameterizedTest
    @MethodSource("resendProvisioningFailures")
    void wrapsOtherProvisioningFailuresAs502OnResend_AC_009_3(RuntimeException failure) {
        UUID firstAdmin = UUID.randomUUID();
        when(repository.find(id))
                .thenReturn(Optional.of(new WorkspaceActionRepository.Found("acme", "Acme", firstAdmin)));
        when(accounts.hasAdminSignedIn(id)).thenReturn(false);
        when(accounts.accountEmail(id, firstAdmin)).thenReturn("admin@acme.test");
        doThrow(failure).when(provisioning).resendFirstAdminInvitation("acme");

        assertThatThrownBy(() -> service().resendFirstAdminInvitation(id, "op@tsolve.io.vn"))
                .isInstanceOfSatisfying(WorkspaceActionException.class, e -> {
                    assertThat(e.getStatus()).isEqualTo(HttpStatus.BAD_GATEWAY);
                    assertThat(e.getCode()).isEqualTo("MSG06");
                });
    }
}
