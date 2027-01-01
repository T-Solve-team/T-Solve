package vn.tsolve.console.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Creation attempts and their steps on the catalog's {@code registryJdbcClient}. */
public class ProvisioningAttemptRepository {

    private final JdbcClient jdbc;

    public ProvisioningAttemptRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void insert(UUID attemptId, UUID signupId, String operator, Instant at) {
        jdbc.sql("""
                INSERT INTO provisioning_attempt
                (attempt_id, workspace_signup_id, operator, started_at, result, cleanup_needed)
                VALUES (?, ?, ?, ?, 'RUNNING', false)
                """).params(attemptId, signupId, operator, Timestamp.from(at)).update();
    }

    public void stepStarted(UUID attemptId, int step, Instant at) {
        jdbc.sql("""
                INSERT INTO provisioning_attempt_step (attempt_id, step, started_at, result)
                VALUES (?, ?, ?, 'RUNNING')
                """).params(attemptId, step, Timestamp.from(at)).update();
    }

    public void stepEnded(UUID attemptId, int step, String result, Instant at) {
        jdbc.sql("UPDATE provisioning_attempt_step SET result=?, ended_at=? WHERE attempt_id=? AND step=?")
                .params(result, Timestamp.from(at), attemptId, step)
                .update();
    }

    public void leftBehind(UUID attemptId) {
        jdbc.sql("UPDATE provisioning_attempt SET cleanup_needed=true WHERE attempt_id=?")
                .param(attemptId)
                .update();
    }

    /** A late success also replaces the result of the timeout check. */
    public void succeeded(UUID attemptId, Instant at) {
        jdbc.sql("""
                UPDATE provisioning_attempt SET result='SUCCEEDED', reason_code=NULL, ended_at=?
                WHERE attempt_id=? AND (result='RUNNING' OR reason_code='TIMEOUT')
                """).params(Timestamp.from(at), attemptId).update();
    }

    /** Only a running attempt: one that the timeout check ended keeps its reason. */
    public void failed(
            UUID attemptId, String reason, String refusedField, String refusedCode, String refusedRule, Instant at) {
        jdbc.sql("""
                UPDATE provisioning_attempt
                SET result='FAILED', reason_code=?, refused_field=?, refused_code=?, refused_rule=?, ended_at=?
                WHERE attempt_id=? AND result='RUNNING'
                """)
                .params(reason, refusedField, refusedCode, refusedRule, Timestamp.from(at), attemptId)
                .update();
    }

    /** The latest attempt of a Sign-up, while it has not ended. */
    public Optional<UUID> running(UUID signupId) {
        return jdbc.sql("""
                SELECT attempt_id FROM (SELECT attempt_id, result FROM provisioning_attempt
                WHERE workspace_signup_id=? ORDER BY started_at DESC LIMIT 1) latest WHERE result='RUNNING'
                """).param(signupId).query(UUID.class).optional();
    }
}
