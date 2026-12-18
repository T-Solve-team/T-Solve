package vn.tsolve.common.audit.impl;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import vn.tsolve.common.audit.AuditAction;
import vn.tsolve.common.tenant.TenantContext;
import vn.tsolve.platform.service.TenantAuditLog;

@Service
public class TenantAuditLogImpl implements TenantAuditLog {
    private final TenantContext tenant;
    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;
    private final TransactionTemplate transaction;

    public TenantAuditLogImpl(
            TenantContext tenant, JdbcTemplate jdbc, ObjectMapper objectMapper, PlatformTransactionManager manager) {
        this.tenant = tenant;
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
        this.transaction = new TransactionTemplate(manager);
        this.transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Override
    public void record(String action, String actor, Map<String, Object> detail) {
        UUID workspace = tenant.requireWorkspaceId();
        if (action == null) {
            throw new IllegalArgumentException("Audit action is required");
        }
        AuditAction auditAction = AuditAction.valueOf(action);
        if (actor == null || actor.isBlank()) {
            throw new IllegalArgumentException("Audit actor is required");
        }
        String json;
        try {
            json = detail == null ? null : objectMapper.writeValueAsString(detail);
        } catch (JsonProcessingException invalid) {
            throw new IllegalArgumentException("Audit details must be JSON serializable", invalid);
        }

        transaction.executeWithoutResult(
                status -> jdbc.update("""
                INSERT INTO audit_log_entry
                    (actor_id, actor_email, action, target_type, target_id, details, created_at)
                VALUES (NULL, ?, ?, 'WORKSPACE', ?, ?::jsonb, ?)
                """, actor, auditAction.name(), workspace, json, Timestamp.from(Instant.now())));
    }
}
