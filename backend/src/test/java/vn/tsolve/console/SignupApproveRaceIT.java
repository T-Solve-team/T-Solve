package vn.tsolve.console;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class SignupApproveRaceIT extends SignupReviewTestSupport {
    @Test
    void oneClaimOneCreateAndOneConflict_AC_004_2_AC_004_4_E1() throws Exception {
        var start = new CyclicBarrier(2);
        when(provisioning.create(anyString(), anyString(), anyString(), anyString()))
                .thenAnswer(call -> workspace("acme", "acme.test"));
        try (var pool = Executors.newFixedThreadPool(2)) {
            var first = pool.submit(() -> {
                start.await(10, TimeUnit.SECONDS);
                return approve(id, ACTOR, 0).andReturn().getResponse().getStatus();
            });
            var second = pool.submit(() -> {
                start.await(10, TimeUnit.SECONDS);
                return approve(id, "second@tsolve.io.vn", 0)
                        .andReturn()
                        .getResponse()
                        .getStatus();
            });
            assertThat(List.of(first.get(20, TimeUnit.SECONDS), second.get(20, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(200, 409);
        }
        verify(provisioning).create("acme", "alice@acme.test", "acme.test", "Acme");
        checkAudit(id, "SIGNUP_APPROVED", "DONE", null);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void lateSuccessKeepsWorkspaceWhetherJobFoundItOrRestoredPending_AC_004_7_E2(boolean visible) throws Exception {
        when(provisioning.create(anyString(), anyString(), anyString(), anyString()))
                .thenAnswer(call -> {
                    ageClaim();
                    if (visible) workspace("acme", "acme.test");
                    job.reconcile();
                    assertThat(row(id)).containsEntry("status", visible ? "APPROVED" : "PENDING_APPROVAL");
                    return visible ? catalog.findBySiteName("acme").orElseThrow() : workspace("acme", "acme.test");
                });
        approve(id, ACTOR, 0)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.siteName").value("acme"));
        assertThat(row(id))
                .containsEntry("status", "APPROVED")
                .containsEntry("version", visible ? 2 : 3)
                .containsEntry(
                        "workspace_id",
                        catalog.findBySiteName("acme").orElseThrow().id())
                .containsEntry("failure_step", null);
        var entries = audit.list(null, null, null, id, null, null, 0, 50).getContent();
        assertThat(entries)
                .hasSize(visible ? 1 : 2)
                .filteredOn(entry -> entry.action().equals("SIGNUP_APPROVED"))
                .hasSize(1);
        verifyNoInteractions(email);
    }

    @Test
    void lateFailureDoesNotAuditTwice_AC_004_5_AC_004_7() throws Exception {
        when(provisioning.create(anyString(), anyString(), anyString(), anyString()))
                .thenAnswer(call -> {
                    ageClaim();
                    job.reconcile();
                    throw new IllegalStateException();
                });
        approve(id, ACTOR, 0)
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.params.step").value("unknown"));
        checkAudit(id, "SIGNUP_APPROVE_FAILED", "FAILED: timeout", null);
        assertThat(row(id)).containsEntry("failure_step", "timeout").containsEntry("version", 2);
    }

    private void ageClaim() {
        db.update(
                "UPDATE workspace_signup SET acted_at=? WHERE workspace_signup_id=?",
                Timestamp.from(NOW.minusSeconds(601)),
                id);
    }
}
