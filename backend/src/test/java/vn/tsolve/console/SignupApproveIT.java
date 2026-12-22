package vn.tsolve.console;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import vn.tsolve.common.security.WithTSolveUser;
import vn.tsolve.platform.exception.WorkspaceCreationFailedException;
import vn.tsolve.platform.exception.WorkspaceRuleException;

class SignupApproveIT extends SignupReviewTestSupport {
    @Test
    void listsOpenAndHistoryBySubmissionAndPages_AC_004_1() throws Exception {
        db.update("UPDATE workspace_signup SET acted_by=?, acted_at=?", ACTOR, Timestamp.from(NOW));
        UUID busy = seed("busy", "PROVISIONING", 2400);
        provisioningSince(busy, 60);
        seed("old", "APPROVED", 1800);
        seed("new", "REJECTED", 900);
        seed("hidden", "REPLACED", 7200);
        mvc.perform(get(PATH).with(operator(ACTOR)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page.size").value(20))
                .andExpect(jsonPath("$.page.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].signupId").value(id.toString()))
                .andExpect(jsonPath("$.content[0].createdAt")
                        .value(NOW.minusSeconds(3600).toString()))
                .andExpect(jsonPath("$.content[0].mxNotGoogle").value(true))
                .andExpect(jsonPath("$.content[0].email").value("alice@acme.test"))
                .andExpect(jsonPath("$.content[0].actedBy").value(nullValue()))
                .andExpect(jsonPath("$.content[0].actedAt").value(nullValue()))
                .andExpect(jsonPath("$.content[1].actedBy").value(ACTOR))
                .andExpect(jsonPath("$.content[1].status").value("PROVISIONING"));
        mvc.perform(get(PATH)
                        .with(operator(ACTOR))
                        .param("page", "1")
                        .param("size", "1")
                        .param("view", "OPEN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page.totalPages").value(2))
                .andExpect(jsonPath("$.content[0].signupId").value(busy.toString()));
        mvc.perform(get(PATH).with(operator(ACTOR)).param("view", "HISTORY"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].siteName").value("new"))
                .andExpect(jsonPath("$.content[1].siteName").value("old"));
        assertThat(audit.list(null, null, null, id, null, null, 0, 50)).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({"view,ALL", "page,-1", "size,0", "size,51", "page,no", "size,abc"})
    void invalidFilterNamesTheField_AC_004_1(String field, String value) throws Exception {
        mvc.perform(get(PATH).with(operator(ACTOR)).param(field, value))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value(field));
    }

    @Test
    void commitsClaimThenCreatesOutsideTransactionAndAudits_AC_004_2_AC_004_3_AC_010_1_AC_003_2() throws Exception {
        when(provisioning.create("acme", "alice@acme.test", "acme.test", "Acme"))
                .thenAnswer(call -> {
                    assertThat(TransactionSynchronizationManager.isActualTransactionActive())
                            .isFalse();
                    assertThat(row(id))
                            .containsEntry("status", "PROVISIONING")
                            .containsEntry("version", 1)
                            .containsEntry("acted_by", ACTOR)
                            .containsEntry("acted_at", Timestamp.from(NOW));
                    return workspace("acme", "acme.test");
                });
        approve(id, ACTOR, 0)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.siteName").value("acme"));
        assertThat(row(id))
                .containsEntry("status", "APPROVED")
                .containsEntry("version", 2)
                .containsEntry(
                        "workspace_id",
                        catalog.findBySiteName("acme").orElseThrow().id())
                .containsEntry("failure_step", null);
        checkAudit(id, "SIGNUP_APPROVED", "DONE", null);
        verifyNoInteractions(email);
    }

    @Test
    void staleOrUnknownNeverCreatesOrAudits_AC_004_4_AC_010_3() throws Exception {
        approve(UUID.randomUUID(), ACTOR, 0)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("MSG04"));
        approve(id, ACTOR, 7)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.params.status").value("PENDING_APPROVAL"));
        db.update("UPDATE workspace_signup SET status='REPLACED'");
        approve(id, ACTOR, 0)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MSG06"))
                .andExpect(jsonPath("$.params.status").value("REPLACED"))
                .andExpect(jsonPath("$.params.operator").value("Unknown operator"))
                .andExpect(jsonPath("$.params.at").value(NOW.minusSeconds(3600).toString()));
        assertThat(audit.list(null, null, null, id, null, null, 0, 50)).isEmpty();
        verifyNoInteractions(provisioning, email);
    }

    @Test
    void failedCreateKeepsHoldAndLastActorWithoutEmail_AC_004_5_AC_003_5() throws Exception {
        when(provisioning.create(anyString(), anyString(), anyString(), anyString()))
                .thenThrow(new WorkspaceCreationFailedException(3, new IllegalStateException()));
        approve(id, ACTOR, 0)
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.code").value("MSG06"))
                .andExpect(jsonPath("$.params.step").value("3"))
                .andExpect(jsonPath("$.params.taken").doesNotExist());
        assertThat(row(id))
                .containsEntry("status", "PENDING_APPROVAL")
                .containsEntry("version", 2)
                .containsEntry("failure_step", "3")
                .containsEntry("acted_by", ACTOR)
                .containsEntry("acted_at", Timestamp.from(NOW));
        assertThat(signups.holdsSiteName("acme")).isTrue();
        assertThat(signups.holdsDomain("acme.test")).isTrue();
        checkAudit(id, "SIGNUP_APPROVE_FAILED", "FAILED: 3", null);
        verifyNoInteractions(email);
    }

    @ParameterizedTest
    @CsvSource({
        "siteName,acme,other.test,SITE_NAME",
        "googleDomain,other,ACME.test,GOOGLE_DOMAIN",
        "siteName,other,other.test,"
    })
    void reportsOnlyCatalogConfirmedCollisions_AC_004_6(String field, String site, String domain, String taken)
            throws Exception {
        workspace(site, domain);
        when(provisioning.create(anyString(), anyString(), anyString(), anyString()))
                .thenThrow(new WorkspaceRuleException(null, field, "rule"));
        var response = approve(id, ACTOR, 0)
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.params.step").value("0"));
        if (taken == null) response.andExpect(jsonPath("$.params.taken").doesNotExist());
        else response.andExpect(jsonPath("$.params.taken").value(taken));
        checkAudit(id, "SIGNUP_APPROVE_FAILED", "FAILED: 0", null);
        verifyNoInteractions(email);
    }

    @Test
    void failedSuccessAuditLeavesClaimForReconciliation_AC_004_7_AC_010_1() throws Exception {
        when(provisioning.create(anyString(), anyString(), anyString(), anyString()))
                .thenReturn(workspace("acme", "acme.test"));
        db.execute(
                "ALTER TABLE operator_audit_entry ADD CONSTRAINT fail_insert CHECK (action <> 'SIGNUP_APPROVED') NOT VALID");
        try {
            approve(id, ACTOR, 0).andExpect(status().isInternalServerError());
            assertThat(row(id)).containsEntry("status", "PROVISIONING").containsEntry("version", 1);
            assertThat(audit.list(null, null, null, id, null, null, 0, 50)).isEmpty();
        } finally {
            db.execute("ALTER TABLE operator_audit_entry DROP CONSTRAINT fail_insert");
        }
    }

    @Test
    @WithTSolveUser
    void nonOperatorOrMissingCsrfCannotDecide_AC_011_1_AC_011_5() throws Exception {
        mvc.perform(get(PATH)).andExpect(status().isForbidden());
        for (String action : List.of("approve", "reject")) {
            String path = PATH + "/" + id + "/" + action;
            String body = "{\"version\":0,\"reason\":\"duplicate\"}";
            mvc.perform(post(path).with(csrf()).contentType("application/json").content(body))
                    .andExpect(status().isForbidden());
            mvc.perform(post(path)
                            .with(operator(ACTOR))
                            .contentType("application/json")
                            .content(body))
                    .andExpect(status().isForbidden());
        }
        assertThat(row(id)).containsEntry("status", "PENDING_APPROVAL").containsEntry("version", 0);
        verifyNoInteractions(provisioning, email);
    }
}
