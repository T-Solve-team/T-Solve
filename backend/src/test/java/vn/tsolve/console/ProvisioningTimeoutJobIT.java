package vn.tsolve.console;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

@ExtendWith(OutputCaptureExtension.class)
class ProvisioningTimeoutJobIT extends SignupReviewTestSupport {
    @Test
    void workspaceWithoutFirstAdminStaysProvisioningAndLogsIds_AC_004_7_E19(CapturedOutput output) {
        var workspace = workspace("acme", "ACME.TEST");
        provisioningSince(id, 601);
        job.reconcile();
        assertThat(row(id))
                .containsEntry("status", "PROVISIONING")
                .containsEntry("version", 1)
                .containsEntry("workspace_id", null);
        assertThat(errorLines(output)).hasSize(1);
        job.reconcile();
        assertThat(row(id)).containsEntry("status", "PROVISIONING").containsEntry("version", 1);
        assertThat(audit.list(null, null, null, id, null, null, 0, 50)).isEmpty();
        // The email, site name, domain and company name all hold "acme"; ids are hex and cannot.
        assertThat(errorLines(output)).hasSize(2).allSatisfy(line -> assertThat(line)
                .contains(id.toString(), workspace.id().toString())
                .doesNotContainIgnoringCase("acme"));
        db.update("DELETE FROM tenant_workspace");
        job.reconcile();
        assertThat(row(id)).containsEntry("status", "PENDING_APPROVAL").containsEntry("failure_step", "timeout");
        verifyNoInteractions(provisioning, email);
    }

    @Test
    void workspaceWithFirstAdminIsApproved_AC_004_7_E2() {
        var workspace = workspaceWithFirstAdmin("acme", "ACME.TEST");
        provisioningSince(id, 601);
        job.reconcile();
        job.reconcile();
        assertThat(row(id))
                .containsEntry("status", "APPROVED")
                .containsEntry("workspace_id", workspace.id())
                .containsEntry("version", 2);
        checkAudit(id, "SIGNUP_APPROVED", "DONE", null);
        verifyNoInteractions(provisioning, email);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void missingWorkspaceOrDifferentDomainRestoresPending_AC_004_7(boolean differentDomain) {
        if (differentDomain) workspace("acme", "other.test");
        provisioningSince(id, 601);
        job.reconcile();
        assertThat(row(id))
                .containsEntry("status", "PENDING_APPROVAL")
                .containsEntry("version", 2)
                .containsEntry("failure_step", "timeout")
                .containsEntry("workspace_id", null);
        checkAudit(id, "SIGNUP_APPROVE_FAILED", "FAILED: timeout", null);
        verifyNoInteractions(provisioning, email);
    }

    @Test
    void exactTimeoutIsNotOverdue_AC_004_7() {
        provisioningSince(id, 600);
        job.reconcile();
        assertThat(row(id)).containsEntry("status", "PROVISIONING").containsEntry("version", 1);
        assertThat(audit.list(null, null, null, id, null, null, 0, 50)).isEmpty();
    }

    @Test
    void rollsBackOnlyTheRowWhoseAuditFails_AC_004_7_AC_010_1() {
        provisioningSince(id, 900);
        var next = seed("next", "PROVISIONING", 800);
        provisioningSince(next, 700);
        db.execute("ALTER TABLE operator_audit_entry ADD CONSTRAINT fail_first CHECK (site_name <> 'acme') NOT VALID");
        try {
            job.reconcile();
            assertThat(row(id)).containsEntry("status", "PROVISIONING").containsEntry("version", 1);
            assertThat(row(next)).containsEntry("status", "PENDING_APPROVAL").containsEntry("version", 2);
            checkAudit(next, "SIGNUP_APPROVE_FAILED", "FAILED: timeout", null);
        } finally {
            db.execute("ALTER TABLE operator_audit_entry DROP CONSTRAINT fail_first");
        }
    }
}
