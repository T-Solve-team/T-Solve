package vn.tsolve.identity;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionOperations;
import vn.tsolve.identity.dto.JiraMappingResponse;
import vn.tsolve.identity.dto.JiraUserSnapshot;
import vn.tsolve.identity.service.JiraSyncAuditLog;
import vn.tsolve.identity.service.JiraUserReconciler;
import vn.tsolve.identity.signin.port.TenantScope;

/** The audit port is deliberately not mocked or replaced: BUG-509 was that no production class implemented it. */
@SpringBootTest(
        properties = {
            "TSOLVE_LOGIN_ORIGIN=http://127.0.0.1:9",
            "TSOLVE_ADMIN_ORIGIN=http://admin.localhost:8081",
            "TSOLVE_SIGNING_KEY=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
            "GOOGLE_CLIENT_ID=test-client-id",
            "GOOGLE_CLIENT_SECRET=test-secret",
            "PLATFORM_OPERATOR_EMAILS=ops@example.test",
            "CORS_ALLOWED_ORIGINS=http://localhost:5173",
            "DB_HOST=unused",
            "DB_PORT=0",
            "DB_NAME=unused",
            "DB_USER=unused",
            "DB_PASSWORD=unused"
        })
@Import(TwoTenantDatabases.class)
class JiraSyncAuditLogIT {
    private static final UUID ACME = TwoTenantDatabases.ACME;

    @Autowired
    private TenantScope scope;

    @Autowired
    private JiraUserReconciler reconciler;

    @Autowired
    private TransactionOperations transactions;

    @Autowired
    private JiraSyncAuditLog audit;

    @Autowired
    private JdbcTemplate jdbc;

    private final JdbcTemplate db = TwoTenantDatabases.tenantA();

    @Test
    @DisplayName("BUG-509 Jira sync records its ROLE_CHANGE audit with the real audit port")
    void recordsSyncAuditWithRealPort_BUG_509() {
        UUID account = UUID.randomUUID();
        var emptySnapshot = new JiraUserSnapshot(
                new JiraMappingResponse(List.of(), List.of(), List.of()),
                List.of(),
                List.of(),
                List.of(),
                Map.of(),
                Map.of());

        // Rolled back: an empty snapshot also deactivates the Jira accounts other classes left in this database.
        scope.runIn(
                ACME,
                () -> transactions.execute(status -> {
                    status.setRollbackOnly();
                    jdbc.update("""
                    INSERT INTO app_user(id, email, full_name, source, status, created_at)
                    VALUES (?, ?, 'Gone From Jira', 'JIRA', 'ACTIVE', now())
                    """, account, account + "@acme.example");

                    reconciler.reconcile(emptySnapshot);

                    assertThat(jdbc.queryForMap("""
                            SELECT actor_id, actor_email, action, target_type FROM audit_log_entry WHERE target_id = ?
                            """, account))
                            .containsEntry("actor_id", null)
                            .containsEntry("actor_email", JiraSyncAuditLog.ACTOR)
                            .containsEntry("action", "ROLE_CHANGE")
                            .containsEntry("target_type", "USER");
                    return null;
                }));
    }

    @Test
    @DisplayName("BUG-509 a mapping change targets the bound Workspace's Jira mapping")
    void recordsMappingChange_BUG_509() {
        String marker = UUID.randomUUID().toString();
        scope.runIn(ACME, () -> {
            transactions.executeWithoutResult(status -> audit.recordMappingChange(Map.of("before", marker)));
            return null;
        });

        assertThat(db.queryForObject("""
                        SELECT actor_email FROM audit_log_entry
                        WHERE target_type = 'JIRA_MAPPING' AND target_id = ? AND details ->> 'before' = ?
                        """, String.class, ACME, marker)).isEqualTo(JiraSyncAuditLog.ACTOR);
    }
}
