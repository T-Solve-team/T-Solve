package vn.tsolve.common.audit;

import java.util.Map;
import java.util.UUID;

public interface AuditService {
    void record(AuditAction action, String targetType, UUID targetId);

    void record(AuditAction action, String targetType, UUID targetId, Map<String, Object> details);

    /** For a call without a T-Solve session, such as one of the Jira App: the caller names the actor (AC-002.19). */
    void recordFor(
            UUID actorId,
            String actorEmail,
            AuditAction action,
            String targetType,
            UUID targetId,
            Map<String, Object> details);
}
