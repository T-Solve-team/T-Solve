package vn.tsolve.console.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import vn.tsolve.console.dto.SignupAttempt;
import vn.tsolve.console.dto.SignupAttemptStep;

/** Creation attempts and their steps on the catalog's {@code registryJdbcClient}. */
public class ProvisioningAttemptRepository {

    private final JdbcClient jdbc;

    public ProvisioningAttemptRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Every attempt of a Sign-up, newest first, each with its steps in step order. */
    public List<SignupAttempt> history(UUID signupId) {
        Map<UUID, List<SignupAttemptStep>> steps = new HashMap<>();
        jdbc.sql("""
                SELECT s.* FROM provisioning_attempt_step s
                JOIN provisioning_attempt a ON a.attempt_id=s.attempt_id
                WHERE a.workspace_signup_id=? ORDER BY s.step
                """).param(signupId).query(rs -> {
            steps.computeIfAbsent(rs.getObject("attempt_id", UUID.class), id -> new ArrayList<>())
                    .add(new SignupAttemptStep(
                            rs.getInt("step"),
                            rs.getString("result"),
                            instant(rs, "started_at"),
                            instant(rs, "ended_at"),
                            null));
        });
        return jdbc.sql("SELECT * FROM provisioning_attempt WHERE workspace_signup_id=? ORDER BY started_at DESC")
                .param(signupId)
                .query((rs, n) -> {
                    UUID id = rs.getObject("attempt_id", UUID.class);
                    String result = rs.getString("result");
                    var reached = steps.getOrDefault(id, List.of());
                    return new SignupAttempt(
                            id,
                            rs.getString("operator"),
                            instant(rs, "started_at"),
                            instant(rs, "ended_at"),
                            result,
                            "FAILED".equals(result) ? failedStep(reached) : null,
                            rs.getString("reason_code"),
                            rs.getString("refused_field"),
                            rs.getString("refused_code"),
                            rs.getString("refused_rule"),
                            rs.getBoolean("cleanup_needed"),
                            reached,
                            null,
                            false);
                })
                .list();
    }

    private static Integer failedStep(List<SignupAttemptStep> steps) {
        return steps.stream()
                .filter(step -> "FAILED".equals(step.result()))
                .map(SignupAttemptStep::step)
                .findFirst()
                .orElse(null);
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp value = rs.getTimestamp(column);
        return value == null ? null : value.toInstant();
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
