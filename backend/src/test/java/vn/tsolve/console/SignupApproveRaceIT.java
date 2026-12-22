package vn.tsolve.console;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import vn.tsolve.console.dto.SignupSubmit;
import vn.tsolve.console.exception.SignupProblem;
import vn.tsolve.console.service.SignupService;
import vn.tsolve.identity.session.SessionTestFixtures;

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

    /** The claim is left uncommitted until the submit waits on the row, so it lands between its two checks. */
    @Test
    void submitThatLosesToAnApproveIsToldItIsBeingCreated_AC_002_12_AC_004_2(@Autowired SignupService visitors)
            throws Exception {
        String token = UUID.randomUUID().toString();
        db.update(
                """
                INSERT INTO signup_email_code
                (attempt_id, email, code_hash, link_token_hash, verification_token_hash, created_at, expires_at, state, verified_until, mx_not_google)
                VALUES (?, 'alice@acme.test', 'c', ?, ?, ?, ?, 'VERIFIED', ?, false)
                """,
                UUID.randomUUID(),
                UUID.randomUUID().toString(),
                SessionTestFixtures.sha256Hex(token),
                Timestamp.from(NOW.minusSeconds(60)),
                Timestamp.from(NOW.plusSeconds(600)),
                Timestamp.from(NOW.plusSeconds(600)));
        try (var claim = db.getDataSource().getConnection();
                var pool = Executors.newSingleThreadExecutor()) {
            claim.setAutoCommit(false);
            assertThat(new JdbcTemplate(new SingleConnectionDataSource(claim, true))
                            .update("UPDATE workspace_signup SET status='PROVISIONING', version=version+1"))
                    .isEqualTo(1);
            var submit = pool.submit(() -> visitors.submit(token, new SignupSubmit("Acme", "acme")));
            boolean waiting = false;
            for (int i = 0; i < 200 && !waiting; i++) {
                Thread.sleep(50);
                waiting = db.queryForObject(
                        "SELECT EXISTS (SELECT 1 FROM pg_stat_activity WHERE datname=current_database() AND wait_event_type='Lock')",
                        Boolean.class);
            }
            assertThat(waiting).isTrue();
            claim.commit();
            assertThatThrownBy(() -> submit.get(20, TimeUnit.SECONDS))
                    .cause()
                    .isInstanceOfSatisfying(SignupProblem.class, problem -> assertThat(
                                    problem.getBody().getProperties().toString())
                            .contains("PROVISIONING"));
        }
    }

    private void ageClaim() {
        db.update(
                "UPDATE workspace_signup SET acted_at=? WHERE workspace_signup_id=?",
                Timestamp.from(NOW.minusSeconds(601)),
                id);
    }
}
