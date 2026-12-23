package vn.tsolve.console.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.BeanFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.transaction.PlatformTransactionManager;
import vn.tsolve.console.dto.SignupReview;
import vn.tsolve.console.exception.SignupProblem;
import vn.tsolve.console.repository.WorkspaceActionRepository;
import vn.tsolve.console.repository.WorkspaceSignupRepository;
import vn.tsolve.console.repository.WorkspaceSignupRepository.Decision;
import vn.tsolve.console.service.OperatorAuditService;
import vn.tsolve.platform.dto.WorkspaceSummary;
import vn.tsolve.platform.exception.WorkspaceCreationFailedException;
import vn.tsolve.platform.service.WorkspaceCatalog;
import vn.tsolve.platform.service.WorkspaceProvisioning;
import vn.tsolve.worker.service.EmailOutboxService;

/** What the approve logs when a Workspace may be left behind: ids and class names, never messages. */
@ExtendWith(OutputCaptureExtension.class)
class SignupReviewServiceImplTest {
    private final UUID id = UUID.randomUUID();
    private final WorkspaceSignupRepository signups = mock(WorkspaceSignupRepository.class);
    private final WorkspaceProvisioning provisioning = mock(WorkspaceProvisioning.class);

    @SuppressWarnings("unchecked")
    private SignupReviewServiceImpl service() {
        var clocks = (ObjectProvider<Clock>) mock(ObjectProvider.class);
        when(clocks.getIfAvailable(any())).thenReturn(Clock.systemUTC());
        var beans = mock(BeanFactory.class);
        when(beans.getBean("registryTransactionManager", PlatformTransactionManager.class))
                .thenReturn(mock(PlatformTransactionManager.class));
        when(signups.claim(any(), anyInt(), anyString(), any()))
                .thenReturn(Optional.of(new SignupReview(
                        id,
                        "Acme",
                        "acme",
                        "acme.test",
                        "alice@acme.test",
                        Instant.EPOCH,
                        "PROVISIONING",
                        1,
                        false,
                        "operator@tsolve.io.vn",
                        Instant.EPOCH,
                        null)));
        return new SignupReviewServiceImpl(
                signups,
                mock(WorkspaceCatalog.class),
                mock(WorkspaceActionRepository.class),
                provisioning,
                mock(OperatorAuditService.class),
                mock(EmailOutboxService.class),
                "https://{slug}.example.test",
                clocks,
                beans);
    }

    @Test
    void logsTheClassNamesOfAFailedUndo_AC_004_5(CapturedOutput output) {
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
}
