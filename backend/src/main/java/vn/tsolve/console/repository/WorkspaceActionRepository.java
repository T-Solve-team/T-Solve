package vn.tsolve.console.repository;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import vn.tsolve.platform.dto.WorkspaceStatus;

public class WorkspaceActionRepository {
    private final JdbcClient jdbc;

    public WorkspaceActionRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public record Claim(String site, String company, int version) {}

    public record Conflict(String status, String actor, Instant at) {}

    /** Claim only the version the operator saw. Provisioning performs the actual status change. */
    public Optional<Claim> claim(UUID id, int version, WorkspaceStatus target) {
        return jdbc.sql("""
                UPDATE tenant_workspace SET version = version
                WHERE workspace_id = ? AND version = ? AND status <> ?
                RETURNING site_name, company_name, version
                """)
                .param(id)
                .param(version)
                .param(target.name())
                .query((rs, row) -> new Claim(rs.getString(1), rs.getString(2), rs.getInt(3)))
                .optional();
    }

    public Optional<Conflict> conflict(UUID id) {
        return jdbc.sql("""
                SELECT w.status, coalesce(a.actor, 'Unknown operator'), coalesce(a.at, w.created_at)
                FROM tenant_workspace w
                LEFT JOIN LATERAL (
                    SELECT actor, at FROM operator_audit_entry
                    WHERE target_id = w.workspace_id AND target_type = 'WORKSPACE'
                      AND action IN ('WORKSPACE_SUSPENDED','WORKSPACE_REACTIVATED','create','suspend','reactivate')
                      AND result = 'DONE'
                    ORDER BY at DESC, operator_audit_entry_id DESC LIMIT 1
                ) a ON true
                WHERE w.workspace_id = ?
                """)
                .param(id)
                .query((rs, row) -> new Conflict(
                        rs.getString(1), rs.getString(2), rs.getTimestamp(3).toInstant()))
                .optional();
    }
}
