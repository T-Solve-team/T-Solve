package vn.tsolve.console;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.stubbing.Answer;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import vn.tsolve.platform.dto.ProvisioningReason;
import vn.tsolve.platform.dto.ProvisioningStep;
import vn.tsolve.platform.dto.WorkspaceSummary;
import vn.tsolve.platform.exception.WorkspaceCreationFailedException;
import vn.tsolve.platform.exception.WorkspaceRuleException;
import vn.tsolve.platform.service.ProvisioningProgress;

/** The record of every creation attempt and its steps (STORY-013, platform-console task 27). */
@ExtendWith(OutputCaptureExtension.class)
class AttemptRecordingIT extends SignupReviewTestSupport {
    private static final String SECOND = "second@tsolve.io.vn";

    @Test
    void recordsEachStepWithItsTimes_AC_013_3() throws Exception {
        creation(progress -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive())
                    .isFalse();
            assertThat(attempt(id))
                    .containsEntry("operator", ACTOR)
                    .containsEntry("started_at", Timestamp.from(NOW))
                    .containsEntry("result", "RUNNING")
                    .containsEntry("ended_at", null);
            UUID attempt = (UUID) attempt(id).get("attempt_id");
            assertThat(attempt.toString()).isEqualTo(progress.reference());
            for (var step : ProvisioningStep.values()) {
                Instant start = clock.instant();
                progress.started(step);
                assertThat(step(attempt, step.number()))
                        .containsEntry("result", "RUNNING")
                        .containsEntry("started_at", Timestamp.from(start))
                        .containsEntry("ended_at", null);
                tick(5);
                progress.done(step);
                assertThat(step(attempt, step.number()))
                        .containsEntry("result", "DONE")
                        .containsEntry("started_at", Timestamp.from(start))
                        .containsEntry("ended_at", Timestamp.from(start.plusSeconds(5)));
            }
            return workspace("acme", "acme.test");
        });

        approve(id, ACTOR, 0).andExpect(status().isOk());

        var attempt = attempt(id);
        assertThat(attempt)
                .containsEntry("result", "SUCCEEDED")
                .containsEntry("ended_at", Timestamp.from(NOW.plusSeconds(40)))
                .containsEntry("reason_code", null)
                .containsEntry("cleanup_needed", false);
        assertThat(steps((UUID) attempt.get("attempt_id"))).hasSize(8).allSatisfy(step -> assertThat(step)
                .containsEntry("result", "DONE"));
    }

    @Test
    void keepsEveryAttemptOfASignup_AC_013_3() throws Exception {
        creation(progress -> {
            reach(progress, 1);
            progress.failed(ProvisioningStep.DATABASE, ProvisioningReason.DATABASE_CREATE);
            throw new WorkspaceCreationFailedException(1, new IllegalStateException());
        });
        approve(id, ACTOR, 0).andExpect(status().isBadGateway());
        var first = attempt(id);
        var firstSteps = steps((UUID) first.get("attempt_id"));

        creation(progress -> {
            complete(progress);
            return workspace("acme", "acme.test");
        });
        approve(id, SECOND, 2).andExpect(status().isOk());

        var attempts = attempts(id);
        assertThat(attempts).hasSize(2).contains(first);
        assertThat(attempts).extracting(a -> a.get("attempt_id")).doesNotHaveDuplicates();
        assertThat(attempts).extracting(a -> a.get("operator")).containsExactlyInAnyOrder(ACTOR, SECOND);
        assertThat(steps((UUID) first.get("attempt_id"))).isEqualTo(firstSteps);
    }

    @ParameterizedTest
    @CsvSource({
        "provisioning_attempt, result <> 'RUNNING', false",
        "provisioning_attempt_step, step <> 2, false",
        "provisioning_attempt_step, step <> 2 OR result = 'RUNNING', false",
        "provisioning_attempt, result = 'RUNNING', false",
        "provisioning_attempt, result <> 'RUNNING', true"
    })
    void failedWriteLeavesCreationUnchanged_AC_013_4(
            String table, String check, boolean creationFails, CapturedOutput output) throws Exception {
        var reference = new AtomicReference<String>();
        creation(progress -> {
            reference.set(progress.reference());
            if (creationFails) {
                reach(progress, 3);
                progress.failed(ProvisioningStep.WORKSPACE_IDENTITY, ProvisioningReason.DATABASE_CREATE);
                throw new WorkspaceCreationFailedException(3, new IllegalStateException());
            }
            complete(progress);
            return workspace("acme", "acme.test");
        });
        db.execute("ALTER TABLE " + table + " ADD CONSTRAINT fail_write CHECK (" + check + ") NOT VALID");
        try {
            if (creationFails) {
                approve(id, ACTOR, 0)
                        .andExpect(status().isBadGateway())
                        .andExpect(jsonPath("$.params.step").value("3"));
                assertThat(row(id))
                        .containsEntry("status", "PENDING_APPROVAL")
                        .containsEntry("version", 2)
                        .containsEntry("failure_step", "3");
                checkAudit(id, "SIGNUP_APPROVE_FAILED", "FAILED: 3", null);
            } else {
                approve(id, ACTOR, 0)
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.siteName").value("acme"));
                assertThat(row(id)).containsEntry("status", "APPROVED").containsEntry("version", 2);
                checkAudit(id, "SIGNUP_APPROVED", "DONE", null);
            }
        } finally {
            db.execute("ALTER TABLE " + table + " DROP CONSTRAINT fail_write");
        }

        if (check.equals("result <> 'RUNNING'")) {
            assertThat(attempts(id)).isEmpty();
        } else {
            var attempt = attempt(id);
            assertThat(attempt).containsEntry("result", check.equals("result = 'RUNNING'") ? "RUNNING" : "SUCCEEDED");
            var steps = steps((UUID) attempt.get("attempt_id"));
            if (check.equals("step <> 2")) {
                assertThat(steps)
                        .extracting(s -> ((Number) s.get("step")).intValue())
                        .containsExactly(0, 1, 3, 4, 5, 6, 7);
                assertThat(steps).extracting(s -> s.get("result")).containsOnly("DONE");
            } else if (check.startsWith("step <> 2 OR")) {
                assertThat(steps)
                        .extracting(s -> s.get("result"))
                        .containsExactly("DONE", "DONE", "RUNNING", "DONE", "DONE", "DONE", "DONE", "DONE");
            } else {
                assertThat(steps).hasSize(8).extracting(s -> s.get("result")).containsOnly("DONE");
            }
        }
        assertThat(output.getAll().lines().filter(line -> line.contains(" WARN ") && line.contains(reference.get())))
                .isNotEmpty()
                .allSatisfy(line ->
                        assertThat(line).doesNotContain("@", "acme", "INSERT", "UPDATE", "provisioning_attempt"));
        assertThat(output.getAll()).doesNotContain("fail_write");
    }

    @ParameterizedTest
    @CsvSource({
        "1, DATABASE_CREATE, DATABASE_CREATE",
        "4, DATABASE_WRITE, DATABASE_WRITE",
        "5, KEYCLOAK_NO_ANSWER, KEYCLOAK_NO_ANSWER",
        "6, UNEXPECTED, UNEXPECTED",
        "-1, , UNEXPECTED"
    })
    void failedCreationEndsTheAttemptWithStepAndReason_AC_013_3(int failed, ProvisioningReason reported, String stored)
            throws Exception {
        creation(progress -> {
            if (failed < 0) throw new IllegalStateException();
            reach(progress, failed);
            tick(5);
            progress.failed(ProvisioningStep.values()[failed], reported);
            throw new WorkspaceCreationFailedException(failed, new IllegalStateException());
        });

        approve(id, ACTOR, 0).andExpect(status().isBadGateway());

        var attempt = attempt(id);
        assertThat(attempt)
                .containsEntry("result", "FAILED")
                .containsEntry("reason_code", stored)
                .containsEntry("refused_field", null)
                .containsEntry("refused_code", null)
                .containsEntry("refused_rule", null)
                .containsEntry("cleanup_needed", false);
        assertThat(attempt.get("ended_at")).isNotNull();
        var steps = steps((UUID) attempt.get("attempt_id"));
        assertThat(steps).hasSize(failed + 1);
        if (failed >= 0) {
            assertThat(steps.subList(0, failed)).allSatisfy(s -> assertThat(s).containsEntry("result", "DONE"));
            assertThat(steps.get(failed))
                    .containsEntry("result", "FAILED")
                    .containsEntry("ended_at", Timestamp.from(NOW.plusSeconds(5)));
        }
    }

    @Test
    void failedUndoIsRecorded_AC_013_8() throws Exception {
        creation(progress -> {
            reach(progress, 5);
            progress.failed(ProvisioningStep.SIGN_IN_SETUP, ProvisioningReason.KEYCLOAK_NO_ANSWER);
            progress.leftBehind();
            throw new WorkspaceCreationFailedException(5, new IllegalStateException());
        });

        approve(id, ACTOR, 0).andExpect(status().isBadGateway());

        var attempt = attempt(id);
        assertThat(attempt)
                .containsEntry("result", "FAILED")
                .containsEntry("reason_code", "KEYCLOAK_NO_ANSWER")
                .containsEntry("cleanup_needed", true);
        assertThat(step((UUID) attempt.get("attempt_id"), 5)).containsEntry("result", "FAILED");
    }

    @ParameterizedTest
    @CsvSource({
        "acme, email, MSG155, The email belongs to another Workspace (GBR-16)., false, MSG155",
        "grafana, siteName, , The site name is reserved., false, MSG139",
        "acme, siteName, , The site name is taken by another Workspace., true, MSG125",
        "acme, companyName, , The company name must have 1 to 200 characters after trimming., false, "
    })
    void refusedAttemptKeepsFieldAndCode_AC_004_6(
            String site, String field, String thrownCode, String sentence, boolean siteHeld, String storedCode)
            throws Exception {
        UUID signup = site.equals("acme") ? id : seed(site, "PENDING_APPROVAL", 1800);
        if (siteHeld) workspace("acme", "other.test");
        creation(progress -> {
            progress.started(ProvisioningStep.CHECKS);
            progress.failed(ProvisioningStep.CHECKS, ProvisioningReason.REFUSED);
            throw new WorkspaceRuleException(thrownCode, field, sentence);
        });

        var response = approve(signup, ACTOR, 0)
                .andExpect(status().isBadGateway())
                .andReturn()
                .getResponse()
                .getContentAsString();

        JsonNode params = mapper.readTree(response).path("params");
        var attempt = attempt(signup);
        assertThat(attempt)
                .containsEntry("result", "FAILED")
                .containsEntry("reason_code", "REFUSED")
                .containsEntry("refused_field", field)
                .containsEntry("refused_code", storedCode)
                .containsEntry("refused_rule", storedCode == null ? sentence : null);
        assertThat(attempt.get("refused_field")).isEqualTo(params.path("field").textValue());
        assertThat(attempt.get("refused_code")).isEqualTo(params.path("code").textValue());
        assertThat(attempt.get("refused_rule")).isEqualTo(params.path("rule").textValue());
    }

    @ParameterizedTest
    @CsvSource({"false, true", "true, true", "false, false", "true, false"})
    void answer502CarriesCleanupNeeded_AC_004_5(boolean lostRace, boolean leftBehind) throws Exception {
        creation(progress -> {
            int failed = lostRace ? 4 : 5;
            reach(progress, failed);
            progress.failed(
                    ProvisioningStep.values()[failed],
                    lostRace ? ProvisioningReason.REFUSED : ProvisioningReason.UNEXPECTED);
            if (leftBehind) progress.leftBehind();
            if (lostRace) throw new WorkspaceRuleException("MSG155", "email", "The email is taken.");
            throw new WorkspaceCreationFailedException(failed, new IllegalStateException());
        });

        var response = approve(id, ACTOR, 0)
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.params.step").value(lostRace ? "0" : "5"))
                .andReturn()
                .getResponse()
                .getContentAsString();

        JsonNode params = mapper.readTree(response).path("params");
        if (leftBehind) {
            assertThat(params.path("cleanupNeeded").isTextual()).isTrue();
            assertThat(params.path("cleanupNeeded").textValue()).isEqualTo("true");
        } else {
            assertThat(params.has("cleanupNeeded")).isFalse();
        }
        assertThat(step((UUID) attempt(id).get("attempt_id"), lostRace ? 4 : 5)).containsEntry("result", "FAILED");
    }

    @Test
    void timeoutCheckEndsAsSucceeded_AC_013_9() {
        workspaceWithFirstAdmin("acme", "acme.test");
        provisioningSince(id, 601);
        UUID attempt = runningAttempt(id, 7);

        job.reconcile();

        assertThat(row(id)).containsEntry("status", "APPROVED");
        assertThat(attempt(id))
                .containsEntry("attempt_id", attempt)
                .containsEntry("result", "SUCCEEDED")
                .containsEntry("reason_code", null);
        assertThat(attempt(id).get("ended_at")).isNotNull();
    }

    @Test
    void timeoutCheckEndsAsFailed_AC_013_9() {
        provisioningSince(id, 601);
        UUID earlier = UUID.randomUUID();
        db.update(
                """
                INSERT INTO provisioning_attempt
                (attempt_id, workspace_signup_id, operator, started_at, ended_at, result, reason_code, cleanup_needed)
                VALUES (?, ?, ?, ?, ?, 'FAILED', 'UNEXPECTED', false)
                """,
                earlier,
                id,
                ACTOR,
                Timestamp.from(NOW.minusSeconds(3000)),
                Timestamp.from(NOW.minusSeconds(2900)));
        UUID running = runningAttempt(id, 2);
        UUID other = seed("other", "PENDING_APPROVAL", 1800);
        provisioningSince(other, 60);
        runningAttempt(other, 2);
        var earlierBefore = attemptById(earlier);
        var otherBefore = attempt(other);
        var stepBefore = step(running, 2);

        job.reconcile();

        assertThat(row(id)).containsEntry("status", "PENDING_APPROVAL");
        assertThat(attemptById(running)).containsEntry("result", "FAILED").containsEntry("reason_code", "TIMEOUT");
        assertThat(attemptById(running).get("ended_at")).isNotNull();
        assertThat(step(running, 2)).isEqualTo(stepBefore).containsEntry("ended_at", null);
        assertThat(attemptById(earlier)).isEqualTo(earlierBefore);
        assertThat(attempt(other)).isEqualTo(otherBefore);
    }

    @Test
    void stuckSignupStaysUnfinished_AC_013_9() throws Exception {
        UUID stuck = seed("stuck", "PENDING_APPROVAL", 1800);
        workspace("stuck", "stuck.test");
        provisioningSince(stuck, 601);
        runningAttempt(stuck, 6);

        job.reconcile();
        job.reconcile();

        assertThat(row(stuck)).containsEntry("status", "PROVISIONING");
        assertThat(attempt(stuck)).containsEntry("result", "RUNNING").containsEntry("ended_at", null);

        creation(progress -> {
            complete(progress);
            return workspaceWithFirstAdmin("acme", "acme.test");
        });
        db.execute(
                "ALTER TABLE operator_audit_entry ADD CONSTRAINT fail_insert CHECK (action <> 'SIGNUP_APPROVED') NOT VALID");
        try {
            approve(id, ACTOR, 0).andExpect(status().isInternalServerError());
            assertThat(attempt(id)).containsEntry("result", "RUNNING").containsEntry("ended_at", null);
        } finally {
            db.execute("ALTER TABLE operator_audit_entry DROP CONSTRAINT fail_insert");
        }
        tick(601);

        job.reconcile();

        assertThat(row(id)).containsEntry("status", "APPROVED");
        assertThat(attempt(id)).containsEntry("result", "SUCCEEDED");
        assertThat(attempt(id).get("ended_at")).isNotNull();
    }

    @Test
    void failedInvitationStillSucceeds_AC_013_10() throws Exception {
        creation(progress -> {
            reach(progress, 7);
            progress.failed(ProvisioningStep.INVITATION_EMAIL, ProvisioningReason.UNEXPECTED);
            return workspace("acme", "acme.test");
        });

        approve(id, ACTOR, 0).andExpect(status().isOk());

        var attempt = attempt(id);
        assertThat(attempt).containsEntry("result", "SUCCEEDED").containsEntry("reason_code", null);
        assertThat(step((UUID) attempt.get("attempt_id"), 7)).containsEntry("result", "FAILED");
    }

    @ParameterizedTest
    @CsvSource({"SUCCESS, 200", "FAILURE, 502", "NEW_DECISION, 409"})
    void creationEndingAfterTheTimeout_AC_013_9(String ending, int answer) throws Exception {
        creation(progress -> {
            db.update(
                    "UPDATE workspace_signup SET acted_at=? WHERE workspace_signup_id=?",
                    Timestamp.from(NOW.minusSeconds(601)),
                    id);
            reach(progress, 1);
            job.reconcile();
            assertThat(attempt(id)).containsEntry("result", "FAILED").containsEntry("reason_code", "TIMEOUT");
            if (ending.equals("FAILURE")) {
                progress.failed(ProvisioningStep.DATABASE, ProvisioningReason.DATABASE_CREATE);
                progress.leftBehind();
                throw new WorkspaceCreationFailedException(1, new IllegalStateException());
            }
            progress.done(ProvisioningStep.DATABASE);
            if (ending.equals("NEW_DECISION")) {
                db.update("UPDATE workspace_signup SET status='REJECTED', version=4 WHERE workspace_signup_id=?", id);
            }
            return workspaceWithFirstAdmin("acme", "acme.test");
        });

        approve(id, ACTOR, 0).andExpect(status().is(answer));

        var attempt = attempt(id);
        if (ending.equals("SUCCESS")) {
            assertThat(row(id)).containsEntry("status", "APPROVED");
            assertThat(attempt).containsEntry("result", "SUCCEEDED").containsEntry("reason_code", null);
        } else {
            assertThat(attempt).containsEntry("result", "FAILED").containsEntry("reason_code", "TIMEOUT");
        }
        assertThat(attempt.get("ended_at")).isNotNull();
        assertThat(attempt).containsEntry("cleanup_needed", ending.equals("FAILURE"));
        assertThat(step((UUID) attempt.get("attempt_id"), 1))
                .containsEntry("result", ending.equals("FAILURE") ? "FAILED" : "DONE");
    }

    @Test
    void noUrlWithoutGrafana_AC_013_12() throws Exception {
        creation(progress -> {
            complete(progress);
            return workspace("acme", "acme.test");
        });
        approve(id, ACTOR, 0).andExpect(status().isOk());

        assertNoLogUrl(false);
        tick(16 * 24 * 60 * 60);
        assertNoLogUrl(true);
    }

    /** The one attempt and its eight steps carry a null log URL. */
    private void assertNoLogUrl(boolean expired) throws Exception {
        String body = mvc.perform(get(PATH + "/{id}/progress", id).with(operator(ACTOR)))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        JsonNode attempt = mapper.readTree(body).path("attempts").path(0);
        assertThat(attempt.has("logUrl")).as("logUrl is present").isTrue();
        assertThat(attempt.get("logUrl").isNull()).isTrue();
        assertThat(attempt.path("logsExpired").asText()).isEqualTo(String.valueOf(expired));
        assertThat(attempt.path("steps")).hasSize(8).allSatisfy(step -> {
            assertThat(step.has("logUrl")).as("logUrl is present").isTrue();
            assertThat(step.get("logUrl").isNull()).isTrue();
        });
    }

    /** What the mocked platform does with the receiver of one creation. */
    private interface Creation {
        WorkspaceSummary run(ProvisioningProgress progress);
    }

    private void creation(Creation creation) {
        Answer<WorkspaceSummary> answer = call -> creation.run(call.getArgument(4));
        // doAnswer: a second stubbing must not run the first answer.
        doAnswer(answer).when(provisioning).create(anyString(), anyString(), anyString(), anyString(), any());
    }

    /** Steps before {@code current} done, {@code current} started. */
    private static void reach(ProvisioningProgress progress, int current) {
        for (var step : ProvisioningStep.values()) {
            if (step.number() > current) return;
            progress.started(step);
            if (step.number() < current) progress.done(step);
        }
    }

    private static void complete(ProvisioningProgress progress) {
        reach(progress, 7);
        progress.done(ProvisioningStep.INVITATION_EMAIL);
    }

    private UUID runningAttempt(UUID signup, int step) {
        UUID attempt = UUID.randomUUID();
        db.update("""
                INSERT INTO provisioning_attempt
                (attempt_id, workspace_signup_id, operator, started_at, result, cleanup_needed)
                VALUES (?, ?, ?, ?, 'RUNNING', false)
                """, attempt, signup, ACTOR, Timestamp.from(NOW.minusSeconds(601)));
        db.update(
                "INSERT INTO provisioning_attempt_step (attempt_id, step, started_at, result) VALUES (?, ?, ?, 'RUNNING')",
                attempt,
                step,
                Timestamp.from(NOW.minusSeconds(600)));
        return attempt;
    }

    private List<Map<String, Object>> attempts(UUID signup) {
        return db.queryForList("SELECT * FROM provisioning_attempt WHERE workspace_signup_id=?", signup);
    }

    /** The only attempt of a Sign-up. */
    private Map<String, Object> attempt(UUID signup) {
        return db.queryForMap("SELECT * FROM provisioning_attempt WHERE workspace_signup_id=?", signup);
    }

    private Map<String, Object> attemptById(UUID attempt) {
        return db.queryForMap("SELECT * FROM provisioning_attempt WHERE attempt_id=?", attempt);
    }

    private List<Map<String, Object>> steps(UUID attempt) {
        return db.queryForList("SELECT * FROM provisioning_attempt_step WHERE attempt_id=? ORDER BY step", attempt);
    }

    private Map<String, Object> step(UUID attempt, int step) {
        return db.queryForMap("SELECT * FROM provisioning_attempt_step WHERE attempt_id=? AND step=?", attempt, step);
    }
}
