package vn.tsolve.console.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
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
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.BeanFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.PlatformTransactionManager;
import vn.tsolve.common.exception.FieldMessageCodeException;
import vn.tsolve.common.exception.NotFoundException;
import vn.tsolve.console.dto.OperatorAuditRecord;
import vn.tsolve.console.dto.SignupApproved;
import vn.tsolve.console.dto.SignupRejected;
import vn.tsolve.console.dto.SignupReview;
import vn.tsolve.console.entity.AuditTargetType;
import vn.tsolve.console.exception.SignupProblem;
import vn.tsolve.console.repository.WorkspaceActionRepository;
import vn.tsolve.console.repository.WorkspaceSignupRepository;
import vn.tsolve.console.repository.WorkspaceSignupRepository.Decision;
import vn.tsolve.console.service.OperatorAuditService;
import vn.tsolve.platform.dto.WorkspaceStatus;
import vn.tsolve.platform.dto.WorkspaceSummary;
import vn.tsolve.platform.exception.WorkspaceCreationFailedException;
import vn.tsolve.platform.exception.WorkspaceRuleException;
import vn.tsolve.platform.service.WorkspaceCatalog;
import vn.tsolve.platform.service.WorkspaceProvisioning;
import vn.tsolve.worker.dto.OutboundEmail;
import vn.tsolve.worker.service.EmailOutboxService;

/** Review list, approve, reject and reconciliation rules of the Sign-up queue. */
@ExtendWith(OutputCaptureExtension.class)
class SignupReviewServiceImplTest {
    private static final Instant NOW = Instant.parse("2026-12-18T10:00:00Z");

    private final UUID id = UUID.randomUUID();
    private final WorkspaceSignupRepository signups = mock(WorkspaceSignupRepository.class);
    private final WorkspaceCatalog catalog = mock(WorkspaceCatalog.class);
    private final WorkspaceActionRepository workspaces = mock(WorkspaceActionRepository.class);
    private final WorkspaceProvisioning provisioning = mock(WorkspaceProvisioning.class);
    private final OperatorAuditService audit = mock(OperatorAuditService.class);
    private final EmailOutboxService outbox = mock(EmailOutboxService.class);

    @SuppressWarnings("unchecked")
    private SignupReviewServiceImpl service() {
        var clocks = (ObjectProvider<Clock>) mock(ObjectProvider.class);
        when(clocks.getIfAvailable(any())).thenReturn(Clock.fixed(NOW, ZoneOffset.UTC));
        var beans = mock(BeanFactory.class);
        when(beans.getBean("registryTransactionManager", PlatformTransactionManager.class))
                .thenReturn(mock(PlatformTransactionManager.class));
        return new SignupReviewServiceImpl(
                signups,
                catalog,
                workspaces,
                provisioning,
                audit,
                outbox,
                "https://{slug}.example.test",
                clocks,
                beans);
    }

    private SignupReview claim(String siteName) {
        return new SignupReview(
                id,
                "Acme",
                siteName,
                "acme.test",
                "alice@acme.test",
                Instant.EPOCH,
                "PROVISIONING",
                1,
                false,
                "operator@tsolve.io.vn",
                NOW,
                null);
    }

    private static WorkspaceSummary workspace(UUID workspaceId, String siteName, String domain) {
        return new WorkspaceSummary(
                workspaceId,
                siteName,
                "Acme",
                WorkspaceStatus.ACTIVE,
                domain,
                Optional.empty(),
                Optional.empty(),
                Optional.empty());
    }

    @ParameterizedTest
    @CsvSource({"OPEN, false", "HISTORY, true"})
    void listsSignupsByView_AC_004_1(String view, boolean history) {
        when(signups.list(history, PageRequest.of(1, 20))).thenReturn(Page.empty());

        assertThat(service().list(view, 1, 20)).isEmpty();
        verify(signups).list(history, PageRequest.of(1, 20));
    }

    @ParameterizedTest
    @CsvSource({"ALL, 0, 20, view", "OPEN, -1, 20, page", "OPEN, 0, 0, size", "HISTORY, 0, 51, size"})
    void rejectsInvalidListParameters_AC_004_1(String view, int page, int size, String field) {
        assertThatThrownBy(() -> service().list(view, page, size))
                .isInstanceOfSatisfying(FieldMessageCodeException.class, e -> {
                    assertThat(e.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(e.getCode()).isEqualTo("MSG06");
                    assertThat(e.getField()).isEqualTo(field);
                });
        verifyNoInteractions(signups);
    }

    @Test
    void approvesClaimAndAudits_AC_004_2() {
        UUID workspaceId = UUID.randomUUID();
        when(signups.claim(id, 0, "operator@tsolve.io.vn", NOW)).thenReturn(Optional.of(claim("acme")));
        when(provisioning.create("acme", "alice@acme.test", "acme.test", "Acme"))
                .thenReturn(workspace(workspaceId, "acme", "acme.test"));
        when(signups.approve(id, 1, workspaceId, true)).thenReturn(true);

        assertThat(service().approve(id, 0, "operator@tsolve.io.vn")).isEqualTo(new SignupApproved("acme"));

        var audited = ArgumentCaptor.forClass(OperatorAuditRecord.class);
        verify(audit).record(audited.capture());
        assertThat(audited.getValue())
                .isEqualTo(new OperatorAuditRecord(
                        "operator@tsolve.io.vn",
                        "SIGNUP_APPROVED",
                        AuditTargetType.SIGNUP,
                        id,
                        "Acme",
                        "acme",
                        "a***@acme.test",
                        null,
                        null,
                        null,
                        "DONE",
                        null));
    }

    @Test
    void treatsAlreadyApprovedSameWorkspaceAsSuccess_AC_004_10() {
        UUID workspaceId = UUID.randomUUID();
        when(signups.claim(any(), anyInt(), anyString(), any())).thenReturn(Optional.of(claim("acme")));
        when(provisioning.create(anyString(), anyString(), anyString(), anyString()))
                .thenReturn(workspace(workspaceId, "acme", "acme.test"));
        when(signups.approve(id, 1, workspaceId, true)).thenReturn(false);
        when(signups.decision(id))
                .thenReturn(Optional.of(new Decision("APPROVED", "operator@tsolve.io.vn", NOW, workspaceId)));

        assertThat(service().approve(id, 0, "operator@tsolve.io.vn")).isEqualTo(new SignupApproved("acme"));
        verifyNoInteractions(audit);
    }

    @Test
    void logsTheClassNamesOfAFailedUndo_AC_004_5(CapturedOutput output) {
        when(signups.claim(any(), anyInt(), anyString(), any())).thenReturn(Optional.of(claim("acme")));
        var failure = new WorkspaceCreationFailedException(5, new IllegalStateException());
        failure.addSuppressed(new UnsupportedOperationException("alice@acme.test"));
        when(provisioning.create(anyString(), anyString(), anyString(), anyString()))
                .thenThrow(failure);

        assertThatThrownBy(() -> service().approve(id, 0, "operator@tsolve.io.vn"))
                .isInstanceOf(SignupProblem.class);

        assertThat(output.getAll().lines().filter(line -> line.contains("ERROR")))
                .singleElement()
                .asString()
                .contains(id.toString(), "step 5", "UnsupportedOperationException");
        assertThat(output).doesNotContain("alice@acme.test");
    }

    @Test
    void logsAWorkspaceLeftWithoutAnApprovedSignup_AC_004_10(CapturedOutput output) {
        UUID workspace = UUID.randomUUID();
        var summary = mock(WorkspaceSummary.class);
        when(summary.id()).thenReturn(workspace);
        when(signups.claim(any(), anyInt(), anyString(), any())).thenReturn(Optional.of(claim("acme")));
        when(provisioning.create(anyString(), anyString(), anyString(), anyString()))
                .thenReturn(summary);
        when(signups.decision(id))
                .thenReturn(Optional.of(new Decision("REJECTED", "other@tsolve.io.vn", Instant.EPOCH, null)));

        assertThatThrownBy(() -> service().approve(id, 0, "operator@tsolve.io.vn"))
                .isInstanceOf(SignupProblem.class);

        assertThat(output.getAll().lines().filter(line -> line.contains("ERROR")))
                .singleElement()
                .asString()
                .contains(id.toString(), workspace.toString());
    }

    @Test
    void conflictsWhenApprovedForDifferentWorkspace_AC_004_10(CapturedOutput output) {
        UUID created = UUID.randomUUID();
        UUID existing = UUID.randomUUID();
        when(signups.claim(any(), anyInt(), anyString(), any())).thenReturn(Optional.of(claim("acme")));
        when(provisioning.create(anyString(), anyString(), anyString(), anyString()))
                .thenReturn(workspace(created, "acme", "acme.test"));
        when(signups.decision(id))
                .thenReturn(Optional.of(new Decision("APPROVED", "other@tsolve.io.vn", NOW, existing)));

        assertThatThrownBy(() -> service().approve(id, 0, "operator@tsolve.io.vn"))
                .isInstanceOfSatisfying(SignupProblem.class, p -> {
                    assertThat(p.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(p.getBody().getProperties().get("params"))
                            .isEqualTo(Map.of(
                                    "status", "APPROVED", "operator", "other@tsolve.io.vn", "at", NOW.toString()));
                });
        assertThat(output.getAll().lines().filter(line -> line.contains("ERROR")))
                .singleElement()
                .asString()
                .contains(id.toString(), created.toString());
    }

    @Test
    void conflictsApproveWhenSignupWasAlreadyDecided_AC_004_4() {
        when(signups.claim(id, 0, "operator@tsolve.io.vn", NOW)).thenReturn(Optional.empty());
        when(signups.decision(id))
                .thenReturn(Optional.of(new Decision("PROVISIONING", "other@tsolve.io.vn", NOW, null)));

        assertThatThrownBy(() -> service().approve(id, 0, "operator@tsolve.io.vn"))
                .isInstanceOfSatisfying(SignupProblem.class, p -> {
                    assertThat(p.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(p.getBody().getProperties().get("params"))
                            .isEqualTo(Map.of(
                                    "status", "PROVISIONING", "operator", "other@tsolve.io.vn", "at", NOW.toString()));
                });
        verifyNoInteractions(provisioning, audit);
    }

    @Test
    void returnsNotFoundWhenApprovingUnknownSignup_AC_004_4() {
        when(signups.claim(id, 0, "operator@tsolve.io.vn", NOW)).thenReturn(Optional.empty());
        when(signups.decision(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service().approve(id, 0, "operator@tsolve.io.vn"))
                .isInstanceOfSatisfying(NotFoundException.class, e -> {
                    assertThat(e.getCode()).isEqualTo("MSG04");
                });
        verifyNoInteractions(provisioning, audit);
    }

    static Stream<Arguments> creationFailures() {
        return Stream.of(
                Arguments.of(
                        "acme",
                        new WorkspaceCreationFailedException(3, new IllegalStateException()),
                        false,
                        false,
                        "3",
                        Map.of("step", "3")),
                Arguments.of(
                        "acme",
                        new IllegalStateException("unexpected"),
                        false,
                        false,
                        "unknown",
                        Map.of("step", "unknown")),
                Arguments.of(
                        "acme",
                        new WorkspaceRuleException("MSG155", "googleDomain", "Domain held"),
                        false,
                        true,
                        "0",
                        Map.of("step", "0", "field", "googleDomain", "taken", "GOOGLE_DOMAIN", "code", "MSG155")),
                Arguments.of(
                        "acme",
                        new WorkspaceRuleException("MSG155", "googleDomain", "Domain invalid"),
                        false,
                        false,
                        "0",
                        Map.of("step", "0", "field", "googleDomain", "code", "MSG155")),
                Arguments.of(
                        "acme",
                        new WorkspaceRuleException(null, "companyName", "Company name refused"),
                        false,
                        false,
                        "0",
                        Map.of("step", "0", "field", "companyName", "rule", "Company name refused")),
                Arguments.of(
                        "acme",
                        new WorkspaceRuleException(null, "siteName", "Taken"),
                        true,
                        false,
                        "0",
                        Map.of("step", "0", "field", "siteName", "taken", "SITE_NAME", "code", "MSG125")),
                Arguments.of(
                        "BAD!",
                        new WorkspaceRuleException(null, "siteName", "Invalid"),
                        false,
                        false,
                        "0",
                        Map.of("step", "0", "field", "siteName", "code", "MSG126")),
                Arguments.of(
                        "admin",
                        new WorkspaceRuleException(null, "siteName", "Reserved"),
                        false,
                        false,
                        "0",
                        Map.of("step", "0", "field", "siteName", "code", "MSG139")),
                Arguments.of(
                        "acme",
                        new WorkspaceRuleException(null, "siteName", "Custom site rule"),
                        false,
                        false,
                        "0",
                        Map.of("step", "0", "field", "siteName", "rule", "Custom site rule")));
    }

    @ParameterizedTest
    @MethodSource("creationFailures")
    void restoresAndReportsCreationFailures_AC_004_5_AC_004_6(
            String siteName,
            RuntimeException failure,
            boolean siteTaken,
            boolean domainTaken,
            String expectedStep,
            Map<String, Object> expectedParams) {
        when(signups.claim(id, 0, "operator@tsolve.io.vn", NOW)).thenReturn(Optional.of(claim(siteName)));
        when(provisioning.create(siteName, "alice@acme.test", "acme.test", "Acme"))
                .thenThrow(failure);
        when(signups.restore(id, 1, expectedStep)).thenReturn(true);
        if (siteTaken) {
            when(catalog.findBySiteName(siteName))
                    .thenReturn(Optional.of(workspace(UUID.randomUUID(), siteName, "other.test")));
        }
        String catalogDomain = domainTaken ? "ACME.TEST" : "other.test";
        when(catalog.findAll()).thenReturn(List.of(workspace(UUID.randomUUID(), "other", catalogDomain)));

        assertThatThrownBy(() -> service().approve(id, 0, "operator@tsolve.io.vn"))
                .isInstanceOfSatisfying(SignupProblem.class, p -> {
                    assertThat(p.getStatusCode()).isEqualTo(HttpStatus.BAD_GATEWAY);
                    assertThat(p.getBody().getProperties().get("params")).isEqualTo(expectedParams);
                });
        verify(signups).restore(id, 1, expectedStep);
        var audited = ArgumentCaptor.forClass(OperatorAuditRecord.class);
        verify(audit).record(audited.capture());
        assertThat(audited.getValue().action()).isEqualTo("SIGNUP_APPROVE_FAILED");
        assertThat(audited.getValue().result()).isEqualTo("FAILED: " + expectedStep);
    }

    @ParameterizedTest
    @CsvSource(
            value = {"NULL, true, 1", "other.test, false, 0"},
            nullValues = "NULL")
    void restoresTimedOutClaimWhenNoMatchingWorkspaceExists_AC_004_7(
            String catalogDomain, boolean restored, int auditCalls) {
        var timedOut = claim("acme");
        Optional<WorkspaceSummary> found = catalogDomain == null
                ? Optional.empty()
                : Optional.of(workspace(UUID.randomUUID(), "acme", catalogDomain));
        when(catalog.findBySiteName("acme")).thenReturn(found);
        when(signups.restore(id, 1, "timeout")).thenReturn(restored);

        service().reconcile(timedOut);

        verify(signups).restore(id, 1, "timeout");
        verify(audit, times(auditCalls)).record(any());
    }

    @Test
    void keepsTimedOutClaimProvisioningWithoutFirstAdmin_AC_004_7(CapturedOutput output) {
        UUID workspaceId = UUID.randomUUID();
        when(catalog.findBySiteName("acme")).thenReturn(Optional.of(workspace(workspaceId, "acme", "ACME.TEST")));
        when(workspaces.find(workspaceId))
                .thenReturn(Optional.of(new WorkspaceActionRepository.Found("acme", "Acme", null)));

        service().reconcile(claim("acme"));

        verify(signups, never()).approve(any(), anyInt(), any(), anyBoolean());
        verifyNoInteractions(audit);
        assertThat(output.getAll()).contains("stays PROVISIONING", id.toString(), workspaceId.toString());
    }

    @ParameterizedTest
    @CsvSource({"true, 1", "false, 0"})
    void approvesTimedOutClaimWhenWorkspaceHasFirstAdmin_AC_004_7(boolean approved, int auditCalls) {
        UUID workspaceId = UUID.randomUUID();
        when(catalog.findBySiteName("acme")).thenReturn(Optional.of(workspace(workspaceId, "acme", "ACME.TEST")));
        when(workspaces.find(workspaceId))
                .thenReturn(Optional.of(new WorkspaceActionRepository.Found("acme", "Acme", UUID.randomUUID())));
        when(signups.approve(id, 1, workspaceId, false)).thenReturn(approved);

        service().reconcile(claim("acme"));

        verify(signups).approve(id, 1, workspaceId, false);
        verify(audit, times(auditCalls)).record(any());
    }

    static Stream<Arguments> invalidRejectReasons() {
        return Stream.of(
                Arguments.of(null, "MSG01", Map.of("field_name", "Reason")),
                Arguments.of("   ", "MSG01", Map.of("field_name", "Reason")),
                Arguments.of("a".repeat(501), "MSG06", Map.of("reason", "REASON_TOO_LONG")));
    }

    @ParameterizedTest
    @MethodSource("invalidRejectReasons")
    void rejectsInvalidRejectReason_AC_004_8(String reason, String code, Map<String, Object> params) {
        assertThatThrownBy(() -> service().reject(id, 0, reason, "operator@tsolve.io.vn"))
                .isInstanceOfSatisfying(FieldMessageCodeException.class, e -> {
                    assertThat(e.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(e.getCode()).isEqualTo(code);
                    assertThat(e.getParams()).isEqualTo(params);
                    assertThat(e.getField()).isEqualTo("reason");
                });
        verifyNoInteractions(signups, audit, outbox);
    }

    @Test
    void rejectsClaimAuditsAndQueuesEmail_AC_004_8() {
        var rejected = new SignupReview(
                id,
                "Acme",
                "acme",
                "acme.test",
                "alice@acme.test",
                Instant.EPOCH,
                "REJECTED",
                1,
                false,
                "operator@tsolve.io.vn",
                NOW,
                "Not eligible");
        when(signups.reject(id, 0, "Not eligible", "operator@tsolve.io.vn", NOW))
                .thenReturn(Optional.of(rejected));

        assertThat(service().reject(id, 0, "  Not eligible  ", "operator@tsolve.io.vn"))
                .isEqualTo(new SignupRejected(true));

        var audited = ArgumentCaptor.forClass(OperatorAuditRecord.class);
        verify(audit).record(audited.capture());
        assertThat(audited.getValue().action()).isEqualTo("SIGNUP_REJECTED");
        assertThat(audited.getValue().note()).isEqualTo("Not eligible");
        var queued = ArgumentCaptor.forClass(OutboundEmail.class);
        verify(outbox).queuePlatform(queued.capture());
        assertThat(queued.getValue().recipient()).isEqualTo("alice@acme.test");
        assertThat(queued.getValue().bodyText()).contains("Not eligible");
    }

    @Test
    void conflictsWhenRejectClaimIsMissing_AC_004_4() {
        when(signups.reject(id, 0, "Not eligible", "operator@tsolve.io.vn", NOW))
                .thenReturn(Optional.empty());
        when(signups.decision(id))
                .thenReturn(Optional.of(new Decision("APPROVED", "other@tsolve.io.vn", NOW, UUID.randomUUID())));

        assertThatThrownBy(() -> service().reject(id, 0, "Not eligible", "operator@tsolve.io.vn"))
                .isInstanceOfSatisfying(SignupProblem.class, p -> {
                    assertThat(p.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(p.getBody().getProperties().get("params"))
                            .isEqualTo(Map.of(
                                    "status", "APPROVED", "operator", "other@tsolve.io.vn", "at", NOW.toString()));
                });
        verifyNoInteractions(audit, outbox);
    }
}
