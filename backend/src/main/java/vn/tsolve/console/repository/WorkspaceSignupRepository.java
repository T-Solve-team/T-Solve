package vn.tsolve.console.repository;

import java.sql.Timestamp;
import java.time.Instant;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Reads {@code workspace_signup} over the catalog's {@code registryJdbcClient}. */
public class WorkspaceSignupRepository {

    private final JdbcClient jdbc;

    public WorkspaceSignupRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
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
