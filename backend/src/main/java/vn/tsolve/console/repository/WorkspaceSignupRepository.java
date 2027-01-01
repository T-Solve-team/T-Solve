package vn.tsolve.console.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.simple.JdbcClient;
import vn.tsolve.console.dto.SignupReview;

/** Sign-ups on the catalog's {@code registryJdbcClient}. */
public class WorkspaceSignupRepository {

    private final JdbcClient jdbc;

    public WorkspaceSignupRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * The mark of a Sign-up that needs action (AC-004.11, AC-004.12), null otherwise; the list, its order and the count
     * share it. The parameter is the latest approval time that counts as stuck.
     */
    private static final String NEEDS_ACTION = """
            CASE WHEN status='PROVISIONING' AND acted_at < ? THEN 'CREATION_STUCK'
                 WHEN status='PENDING_APPROVAL' AND failure_step IS NOT NULL THEN 'APPROVAL_FAILED' END""";

    /** The running step of the latest attempt, only while the Sign-up and that attempt still run (AC-013.1). */
    private static final String CURRENT_STEP = """
            CASE WHEN status='PROVISIONING' THEN (
                SELECT max(t.step) FROM (SELECT attempt_id, result FROM provisioning_attempt a
                    WHERE a.workspace_signup_id=workspace_signup.workspace_signup_id
                    ORDER BY started_at DESC LIMIT 1) latest
                JOIN provisioning_attempt_step t ON t.attempt_id=latest.attempt_id
                WHERE latest.result='RUNNING' AND t.result='RUNNING') END""";

    public long countNeedingAction(Instant stuckBefore) {
        return jdbc.sql("SELECT count(" + NEEDS_ACTION + ") FROM workspace_signup")
                .param(Timestamp.from(stuckBefore))
                .query(Long.class)
                .single();
    }

    public Page<SignupReview> list(boolean history, Instant stuckBefore, Pageable page) {
        String where = history
                ? " WHERE status IN ('APPROVED', 'REJECTED')"
                : " WHERE status IN ('PENDING_APPROVAL', 'PROVISIONING')";
        String order = history
                ? " ORDER BY submitted_at DESC, workspace_signup_id DESC"
                : " ORDER BY needs_action IS NULL, submitted_at, workspace_signup_id";
        long total = jdbc.sql("SELECT count(*) FROM workspace_signup" + where)
                .query(Long.class)
                .single();
        // A subquery, because ORDER BY cannot use a column alias inside an expression.
        var rows = jdbc.sql("SELECT * FROM (SELECT *, " + NEEDS_ACTION + " AS needs_action, " + CURRENT_STEP
                        + " AS current_step FROM workspace_signup" + where + ") s" + order + " LIMIT ? OFFSET ?")
                .params(Timestamp.from(stuckBefore), page.getPageSize(), page.getOffset())
                .query(WorkspaceSignupRepository::review)
                .list();
        return new PageImpl<>(rows, page, total);
    }

    public List<SignupReview> timedOut(Instant before) {
        return jdbc.sql("""
                SELECT *, NULL AS needs_action, NULL AS current_step FROM workspace_signup
                WHERE status='PROVISIONING' AND acted_at < ?
                ORDER BY acted_at, workspace_signup_id
                """)
                .param(Timestamp.from(before))
                .query(WorkspaceSignupRepository::review)
                .list();
    }

    public Optional<SignupReview> claim(UUID id, int version, String actor, Instant at) {
        return jdbc.sql("""
                UPDATE workspace_signup SET status='PROVISIONING', version=version+1, acted_by=?, acted_at=?
                WHERE workspace_signup_id=? AND version=? AND status='PENDING_APPROVAL'
                RETURNING *, NULL AS needs_action, NULL AS current_step
                """)
                .params(actor, Timestamp.from(at), id, version)
                .query(WorkspaceSignupRepository::review)
                .optional();
    }

    public Optional<SignupReview> reject(UUID id, int version, String reason, String actor, Instant at) {
        return jdbc.sql("""
                UPDATE workspace_signup SET status='REJECTED', version=version+1, reject_reason=?, acted_by=?, acted_at=?
                WHERE workspace_signup_id=? AND version=? AND status='PENDING_APPROVAL'
                RETURNING *, NULL AS needs_action, NULL AS current_step
                """)
                .params(reason, actor, Timestamp.from(at), id, version)
                .query(WorkspaceSignupRepository::review)
                .optional();
    }

    /** Only a returning create can supersede a timeout that restored this exact claim. */
    public boolean approve(UUID id, int version, UUID workspaceId, boolean allowRestored) {
        return jdbc.sql("""
                UPDATE workspace_signup SET status='APPROVED', version=version+1, workspace_id=?, failure_step=NULL
                WHERE workspace_signup_id=? AND ((status='PROVISIONING' AND version=?)
                    OR (? AND status='PENDING_APPROVAL' AND version=?))
                """)
                        .params(workspaceId, id, version, allowRestored, version + 1)
                        .update()
                == 1;
    }

    public boolean restore(UUID id, int version, String step) {
        return jdbc.sql("""
                UPDATE workspace_signup SET status='PENDING_APPROVAL', version=version+1, failure_step=?
                WHERE workspace_signup_id=? AND version=? AND status='PROVISIONING'
                """).params(step, id, version).update() == 1;
    }

    public Optional<SignupReview> find(UUID id) {
        return jdbc.sql("""
                SELECT *, NULL AS needs_action, NULL AS current_step FROM workspace_signup
                WHERE workspace_signup_id=?
                """).param(id).query(WorkspaceSignupRepository::review).optional();
    }

    public record Decision(String status, String actor, Instant at, UUID workspaceId) {}

    public Optional<Decision> decision(UUID id) {
        return jdbc.sql("""
                SELECT status, coalesce(acted_by,'Unknown operator'), coalesce(acted_at,submitted_at), workspace_id
                FROM workspace_signup WHERE workspace_signup_id=?
                """)
                .param(id)
                .query((rs, n) -> new Decision(
                        rs.getString(1), rs.getString(2), rs.getTimestamp(3).toInstant(), rs.getObject(4, UUID.class)))
                .optional();
    }

    private static SignupReview review(ResultSet rs, int row) throws SQLException {
        String status = rs.getString("status");
        boolean pending = "PENDING_APPROVAL".equals(status);
        Timestamp actedAt = pending ? null : rs.getTimestamp("acted_at");
        String needsAction = rs.getString("needs_action");
        int step = rs.getInt("current_step");
        Integer currentStep = rs.wasNull() ? null : step;
        return new SignupReview(
                rs.getObject("workspace_signup_id", UUID.class),
                rs.getString("company_name"),
                rs.getString("site_name"),
                rs.getString("google_domain"),
                rs.getString("email"),
                rs.getTimestamp("submitted_at").toInstant(),
                status,
                rs.getInt("version"),
                rs.getBoolean("mx_not_google"),
                pending ? null : rs.getString("acted_by"),
                actedAt == null ? null : actedAt.toInstant(),
                rs.getString("reject_reason"),
                needsAction,
                // claim and reject leave an old failure_step behind, so it shows only with its mark.
                "APPROVAL_FAILED".equals(needsAction) ? rs.getString("failure_step") : null,
                currentStep);
    }

    public long countByStatus(String status) {
        return jdbc.sql("SELECT count(*) FROM workspace_signup WHERE status = :status")
                .param("status", status)
                .query(Long.class)
                .single();
    }

    /** Serialises submits of one address (AC-002.11); released at commit. */
    public void lockEmail(String email) {
        jdbc.sql("select pg_advisory_xact_lock(hashtextextended(lower(:email),0))")
                .param("email", email)
                .query((rs, n) -> true)
                .single();
    }

    public boolean hasProvisioning(String email) {
        return jdbc.sql("""
                SELECT EXISTS (SELECT 1 FROM workspace_signup
                WHERE lower(email) = lower(:email) AND status = 'PROVISIONING')
                """).param("email", email).query(Boolean.class).single();
    }

    /** True while an open Sign-up holds the Google domain. */
    public boolean holdsDomain(String domain) {
        return jdbc.sql("""
                SELECT EXISTS (SELECT 1 FROM workspace_signup
                WHERE lower(google_domain) = lower(:domain) AND status IN ('PENDING_APPROVAL', 'PROVISIONING'))
                """).param("domain", domain).query(Boolean.class).single();
    }

    public void replacePending(String email) {
        jdbc.sql("""
                UPDATE workspace_signup SET status = 'REPLACED', version = version + 1
                WHERE lower(email) = lower(:email) AND status = 'PENDING_APPROVAL'
                """).param("email", email).update();
    }

    public void insertPending(
            String companyName,
            String siteName,
            String googleDomain,
            String email,
            boolean mxNotGoogle,
            Instant submittedAt) {
        jdbc.sql("""
                INSERT INTO workspace_signup
                (status, company_name, site_name, google_domain, email, mx_not_google, submitted_at)
                VALUES ('PENDING_APPROVAL', ?, ?, ?, ?, ?, ?)
                """)
                .params(companyName, siteName, googleDomain, email, mxNotGoogle, Timestamp.from(submittedAt))
                .update();
    }

    /** True while a Sign-up in PENDING_APPROVAL or PROVISIONING holds the name (the unique index's rule). */
    public boolean holdsSiteName(String siteName) {
        return jdbc.sql("""
                SELECT EXISTS (SELECT 1 FROM workspace_signup
                WHERE lower(site_name) = lower(:name) AND status IN ('PENDING_APPROVAL', 'PROVISIONING'))
                """).param("name", siteName).query(Boolean.class).single();
    }
}
