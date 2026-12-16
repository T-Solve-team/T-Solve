package vn.tsolve.console.repository;

import java.time.Instant;
import java.util.UUID;
import vn.tsolve.console.entity.AuditTargetType;

/** The filters of the Operator Audit list (AC-010.4); a null field does not filter. {@code to} is exclusive. */
public record OperatorAuditQuery(
        String action, String actor, AuditTargetType targetType, UUID targetId, Instant from, Instant to) {}
