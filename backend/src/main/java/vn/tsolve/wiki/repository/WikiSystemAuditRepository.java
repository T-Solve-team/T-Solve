package vn.tsolve.wiki.repository;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import vn.tsolve.common.audit.AuditAction;

/**
 * Audit entries of a Confluence synchronisation, which runs with no signed-in user (AC-009.16): no actor id, the actor
 * name {@code T-Solve}. Written in the caller's transaction, as {@code AuditService} does for a user's action.
 */
@Repository
public class WikiSystemAuditRepository {
    public static final String ACTOR = "T-Solve";

    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;

    public WikiSystemAuditRepository(JdbcTemplate jdbc, ObjectMapper objectMapper) {
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
    }

    public void record(AuditAction action, String targetType, UUID targetId, Map<String, Object> details) {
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
                """, ACTOR, action.name(), targetType, targetId, json, Timestamp.from(Instant.now()));
    }
}
