package vn.tsolve.identity.service.impl;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import vn.tsolve.identity.service.JiraSyncAuditLog;
import vn.tsolve.identity.signin.port.TenantScope;

/** Writes directly: {@code AuditServiceImpl} needs a signed-in user, which the sync worker does not have. */
@Service
@Transactional(propagation = Propagation.MANDATORY)
public class JiraSyncAuditLogImpl implements JiraSyncAuditLog {
    private final TenantScope scope;
    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;

    public JiraSyncAuditLogImpl(TenantScope scope, JdbcTemplate jdbc, ObjectMapper objectMapper) {
        this.scope = scope;
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
    }

    @Override
    public void recordRoleChange(UUID accountId, Map<String, Object> details) {
        insert("USER", accountId, details);
    }

    @Override
    public void recordMappingChange(Map<String, Object> details) {
        insert("JIRA_MAPPING", scope.currentWorkspaceId(), details);
    }

    private void insert(String targetType, UUID targetId, Map<String, Object> details) {
        String json;
        try {
            json = objectMapper.writeValueAsString(details);
        } catch (JsonProcessingException invalid) {
            throw new IllegalArgumentException("Audit details must be JSON serializable", invalid);
        }
        jdbc.update("""
                INSERT INTO audit_log_entry
                    (actor_id, actor_email, action, target_type, target_id, details, created_at)
                VALUES (NULL, ?, ?, ?, ?, ?::jsonb, ?)
                """, ACTOR, ACTION, targetType, targetId, json, Timestamp.from(Instant.now()));
    }
}
