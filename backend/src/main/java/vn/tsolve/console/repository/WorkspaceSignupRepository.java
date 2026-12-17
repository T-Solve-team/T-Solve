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
}
