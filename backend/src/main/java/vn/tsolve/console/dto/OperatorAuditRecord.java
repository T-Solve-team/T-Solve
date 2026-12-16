package vn.tsolve.console.dto;

import java.util.UUID;
import vn.tsolve.console.entity.AuditTargetType;

/**
 * What a Console action records (AC-010.1): the Operator email, the target with its company and site name (a
 * Sign-up's email only masked), the reason or note, and the result. The time is set when it is recorded.
 */
public record OperatorAuditRecord(
        String operatorEmail,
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
