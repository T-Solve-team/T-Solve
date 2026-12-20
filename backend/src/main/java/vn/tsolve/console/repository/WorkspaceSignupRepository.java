package vn.tsolve.console.repository;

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

    /** True while a Sign-up in PENDING_APPROVAL or PROVISIONING holds the name (the unique index's rule). */
    public boolean holdsSiteName(String siteName) {
        return jdbc.sql("""
                SELECT EXISTS (SELECT 1 FROM workspace_signup
                WHERE lower(site_name) = lower(:name) AND status IN ('PENDING_APPROVAL', 'PROVISIONING'))
                """).param("name", siteName).query(Boolean.class).single();
    }
}
