package vn.tsolve.console.entity;

import java.time.Instant;
import java.util.UUID;

/**
 * One row of {@code operator_audit_entry} (catalog database, append-only). A record, not a JPA entity: the catalog
 * is reached over JDBC, the JPA {@code EntityManager} being routed to the Workspace databases. {@code id} is null
 * until the row is stored.
 */
public record OperatorAuditEntry(
        UUID id,
        Instant at,
        String actor,
        String action,
        AuditTargetType targetType,
        UUID targetId,
        String companyName,
        String siteName,
        String signupEmailMasked,
        String reasonCode,
        String note,
        Boolean shareReason,
        String result,
        String detail) {}
