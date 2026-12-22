package vn.tsolve.console;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import vn.tsolve.console.dto.SignupSubmit;
import vn.tsolve.console.service.SignupService;
import vn.tsolve.identity.session.SessionTestFixtures;
import vn.tsolve.worker.dto.OutboundEmail;

class SignupRejectIT extends SignupReviewTestSupport {
    private ResultActions reject(String reason, int version) throws Exception {
        var body = mapper.createObjectNode().put("version", version);
        if (reason != null) body.put("reason", reason);
        return mvc.perform(post(PATH + "/{id}/reject", id)
                .with(operator(ACTOR))
                .with(csrf())
                .contentType("application/json")
                .content(mapper.writeValueAsBytes(body)));
    }

    @Test
    void releasesHoldAndEmailsTrimmedReasonAfterCommit_AC_005_1_AC_003_1_AC_003_3_AC_010_1() throws Exception {
        String reason = "x".repeat(499) + "\uD83D\uDE00";
        when(email.queuePlatform(any())).thenAnswer(call -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive())
                    .isFalse();
            assertThat(row(id))
                    .containsEntry("status", "REJECTED")
                    .containsEntry("version", 1)
                    .containsEntry("acted_by", ACTOR)
                    .containsEntry("acted_at", Timestamp.from(NOW))
                    .containsEntry("reject_reason", reason);
            checkAudit(id, "SIGNUP_REJECTED", "DONE", reason);
            OutboundEmail message = call.getArgument(0);
            assertThat(message.recipient()).isEqualTo("alice@acme.test");
            assertThat(message.bodyText()).contains(reason, "/signup#company=Acme&email=alice%40acme.test");
            return UUID.randomUUID();
        });
        reject("  " + reason + "  ", 0)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.emailQueued").value(true));
        verify(email).queuePlatform(any());
        assertThat(signups.holdsSiteName("acme")).isFalse();
        assertThat(signups.holdsDomain("acme.test")).isFalse();
    }

    @Test
    void canSubmitAgainWithSameSiteAndDomain_AC_005_1(@Autowired SignupService submissions) throws Exception {
        reject("duplicate", 0).andExpect(status().isOk());
        String token = UUID.randomUUID().toString();
        db.update(
                """
                INSERT INTO signup_email_code (attempt_id, email, code_hash, link_token_hash, verification_token_hash,
                    created_at, expires_at, state, verified_until, mx_not_google)
                VALUES (gen_random_uuid(), 'next@acme.test', 'c', ?, ?, ?, ?, 'VERIFIED', ?, false)
                """,
                UUID.randomUUID().toString(),
                SessionTestFixtures.sha256Hex(token),
                Timestamp.from(NOW),
                Timestamp.from(NOW.plusSeconds(600)),
                Timestamp.from(NOW.plusSeconds(600)));
        submissions.submit(token, new SignupSubmit("Next", "acme"));
        assertThat(signups.holdsSiteName("acme")).isTrue();
        assertThat(row(id)).containsEntry("status", "REJECTED");
    }

    @Test
    void queueFailureKeepsDecisionAndAudit_AC_003_4() throws Exception {
        when(email.queuePlatform(any())).thenThrow(new IllegalStateException("alice@acme.test"));
        reject("duplicate", 0)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.emailQueued").value(false));
        assertThat(row(id)).containsEntry("status", "REJECTED").containsEntry("reject_reason", "duplicate");
        checkAudit(id, "SIGNUP_REJECTED", "DONE", "duplicate");
    }

    @Test
    void validatesTrimmedCodePointsBeforeWriting_AC_005_2() throws Exception {
        for (String reason : new String[] {null, "", " \t "}) {
            reject(reason, 0)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.fieldErrors[0].field").value("reason"))
                    .andExpect(jsonPath("$.fieldErrors[0].code").value("MSG01"))
                    .andExpect(jsonPath("$.fieldErrors[0].params.field_name").value("Reason"));
        }
        reject("x".repeat(501), 0)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.params.reason").value("REASON_TOO_LONG"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("reason"))
                .andExpect(jsonPath("$.fieldErrors[0].params.reason").value("REASON_TOO_LONG"));
        assertThat(row(id)).containsEntry("version", 0).containsEntry("status", "PENDING_APPROVAL");
        assertThat(audit.list(null, null, null, id, null, null, 0, 50)).isEmpty();
        verifyNoInteractions(email);
    }

    @Test
    void mismatchReportsCurrentDecisionWithoutAuditOrMail_AC_005_3_AC_010_3() throws Exception {
        reject("late", 1).andExpect(status().isConflict());
        provisioningSince(id, 10);
        reject("late", 1)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MSG06"))
                .andExpect(jsonPath("$.params.status").value("PROVISIONING"))
                .andExpect(jsonPath("$.params.operator").value(ACTOR))
                .andExpect(jsonPath("$.params.at").value(NOW.minusSeconds(10).toString()));
        assertThat(row(id)).containsEntry("version", 1).containsEntry("status", "PROVISIONING");
        assertThat(audit.list(null, null, null, id, null, null, 0, 50)).isEmpty();
        verifyNoInteractions(email);
    }
}
