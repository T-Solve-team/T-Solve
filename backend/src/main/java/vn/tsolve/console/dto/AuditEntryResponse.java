package vn.tsolve.console.dto;

import java.time.Instant;
import java.util.UUID;

/** One Operator Audit entry as the Console lists it (AC-010.4); the actor and action exactly as recorded. */
public record AuditEntryResponse(
        UUID id,
        Instant at,
        String actor,
        String action,
        String targetType,
        UUID targetId,
        String companyName,
        String siteName,
        String signupEmailMasked,
        String reasonCode,
        String note,
        Boolean shareReason,
        String result,
        String detail) {}
